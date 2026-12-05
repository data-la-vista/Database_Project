#!/usr/bin/env python3
"""
Rapid Response Dispatch System - Phase 1 HTTP Concurrency Proof

What it proves:
  1. Resets & seeds an isolated high-contention fixture in MySQL:
       - 1 seeded ADMIN + 1 CITIZEN
       - O on-duty AVAILABLE operators (default: 20) clustered near Alexandria hotspot
       - I pending incidents (default: 120), including 5 aged Sev-1 incidents that must
         outrank brand-new Sev-5 incidents under priority aging
  2. Authenticates via POST /api/auth/login to get real JWTs
  3. Fires N simultaneous HTTP assignment attempts (default: 100 >= 50) synchronized
     with a threading.Barrier so all requests hit the Spring Boot API at the exact same moment:
       - mode=assign_run : all N threads hit POST /api/admin/assign/run
       - mode=mixed      : 80% hit POST /api/admin/assign/run + 20% report new incidents via POST /api/incidents
       - mode=incidents  : all N threads report incidents simultaneously via POST /api/incidents
  4. Runs every verification query from sql/concurrency_check.sql against MySQL and
     asserts ZERO double-assignments and 100% state consistency.

Usage:
  python tests/concurrency/concurrency_proof.py ^
      --base-url http://localhost:8080 ^
      --db-user root --db-password YOUR_PWD ^
      --threads 100 --operators 20 --incidents 120 ^
      --output tests/concurrency/results.txt
"""

import argparse
import os
import shutil
import subprocess
import sys
import threading
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path

try:
    import requests
except ImportError:
    sys.exit("Missing 'requests'. Install via: pip install requests")

try:
    import pymysql
    MYSQL_DRIVER = "pymysql"
except ImportError:
    try:
        import mysql.connector
        MYSQL_DRIVER = "mysql-connector"
    except ImportError:
        MYSQL_DRIVER = "cli"


ADMIN_EMAIL = "zaid.brown.1@dispatch.cascadia.gov"
ADMIN_PASSWORD = "Admin@1234"
CITIZEN_EMAIL = "concurrency.citizen@alexu.edu.eg"
CITIZEN_PASSWORD = "Admin@1234"
# Verified BCrypt hash of "Admin@1234" (synced with sql/05_fixes.sql)
BCRYPT_HASH_ADMIN_1234 = "$2a$10$tNnQQc5C4rDu/9/.WDKP8ubTsxwWb7IU9Qn3R05R/Y8L8rFuRAROG"


def find_mysql_cli(explicit_bin: str | None) -> str:
    if explicit_bin and Path(explicit_bin).exists():
        return explicit_bin
    on_path = shutil.which("mysql")
    if on_path:
        return on_path
    win_default = r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
    if Path(win_default).exists():
        return win_default
    sys.exit("Could not find MySQL CLI or Python MySQL driver (pymysql/mysql-connector-python).")


def execute_sql_script(args, sql_text: str) -> None:
    if MYSQL_DRIVER == "pymysql":
        conn = pymysql.connect(
            host=args.db_host, port=args.db_port, user=args.db_user,
            password=args.db_password, database=args.db_name,
            autocommit=True,
        )
        try:
            with conn.cursor() as cur:
                for stmt in split_statements(sql_text):
                    cur.execute(stmt)
        finally:
            conn.close()
        return

    if MYSQL_DRIVER == "mysql-connector":
        conn = mysql.connector.connect(
            host=args.db_host, port=args.db_port, user=args.db_user,
            password=args.db_password, database=args.db_name,
            autocommit=True,
        )
        try:
            cur = conn.cursor()
            for stmt in split_statements(sql_text):
                cur.execute(stmt)
            cur.close()
        finally:
            conn.close()
        return

    mysql_bin = find_mysql_cli(args.mysql_bin)
    cmd = [
        mysql_bin,
        f"--host={args.db_host}",
        f"--port={args.db_port}",
        f"--user={args.db_user}",
        args.db_name,
    ]
    env = os.environ.copy()
    if args.db_password:
        env["MYSQL_PWD"] = args.db_password
    proc = subprocess.run(cmd, input=sql_text, text=True, capture_output=True, env=env)
    if proc.returncode != 0:
        raise RuntimeError(f"MySQL CLI failed:\n{proc.stderr}")


def query_sql_rows(args, sql_query: str) -> list[tuple]:
    if MYSQL_DRIVER == "pymysql":
        conn = pymysql.connect(
            host=args.db_host, port=args.db_port, user=args.db_user,
            password=args.db_password, database=args.db_name,
            autocommit=True,
        )
        try:
            with conn.cursor() as cur:
                cur.execute(sql_query)
                return list(cur.fetchall())
        finally:
            conn.close()

    if MYSQL_DRIVER == "mysql-connector":
        conn = mysql.connector.connect(
            host=args.db_host, port=args.db_port, user=args.db_user,
            password=args.db_password, database=args.db_name,
            autocommit=True,
        )
        try:
            cur = conn.cursor()
            cur.execute(sql_query)
            rows = list(cur.fetchall())
            cur.close()
            return rows
        finally:
            conn.close()

    mysql_bin = find_mysql_cli(args.mysql_bin)
    cmd = [
        mysql_bin,
        f"--host={args.db_host}",
        f"--port={args.db_port}",
        f"--user={args.db_user}",
        "--batch",
        "--skip-column-names",
        args.db_name,
        "-e",
        sql_query,
    ]
    env = os.environ.copy()
    if args.db_password:
        env["MYSQL_PWD"] = args.db_password
    proc = subprocess.run(cmd, text=True, capture_output=True, env=env)
    if proc.returncode != 0:
        raise RuntimeError(f"MySQL CLI query failed:\n{proc.stderr}")
    rows = []
    for line in proc.stdout.splitlines():
        if line.strip():
            rows.append(tuple(line.split("\t")))
    return rows


def split_statements(sql_text: str) -> list[str]:
    stmts = []
    buf = []
    for line in sql_text.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("--"):
            continue
        buf.append(line)
        if stripped.endswith(";"):
            stmts.append("\n".join(buf).rstrip(";").strip())
            buf = []
    if buf:
        stmts.append("\n".join(buf).strip())
    return [s for s in stmts if s]


def build_seed_sql(num_operators: int, num_incidents: int) -> str:
    lines = [
        "SET FOREIGN_KEY_CHECKS = 0;",
        "TRUNCATE TABLE incident_assignment_log;",
        "TRUNCATE TABLE incident_assignment;",
        "TRUNCATE TABLE incident;",
        "TRUNCATE TABLE operator_location;",
        "TRUNCATE TABLE operator;",
        "TRUNCATE TABLE citizen;",
        "TRUNCATE TABLE user;",
        "SET FOREIGN_KEY_CHECKS = 1;",
        "START TRANSACTION;",
        f"INSERT INTO user (id, role, full_name, email, password) VALUES "
        f"(1, 'ADMIN', 'Zaid Brown', '{ADMIN_EMAIL}', '{BCRYPT_HASH_ADMIN_1234}'), "
        f"(2, 'CITIZEN', 'Concurrency Citizen', '{CITIZEN_EMAIL}', '{BCRYPT_HASH_ADMIN_1234}');",
        "INSERT INTO citizen (citizen_id, phone_number) VALUES (2, '+201000000001');",
    ]

    # Operators clustered within ~300m of Alexandria downtown (31.2001, 29.9187)
    op_user_vals = []
    op_vals = []
    op_loc_vals = []
    for i in range(num_operators):
        op_id = 101 + i
        lat = 31.200000 + (i % 10) * 0.00015
        lon = 29.918500 + (i // 10) * 0.00015
        op_user_vals.append(
            f"({op_id}, 'OPERATOR', 'Unit {op_id}', 'unit.{op_id}@ops.alexu.edu.eg', '{BCRYPT_HASH_ADMIN_1234}')"
        )
        op_vals.append(f"({op_id}, 'AVAILABLE')")
        op_loc_vals.append(
            f"({op_id}, ST_PointFromText('POINT({lat:.6f} {lon:.6f})', 4326), NOW())"
        )

    lines.append("INSERT INTO user (id, role, full_name, email, password) VALUES " + ",\n".join(op_user_vals) + ";")
    lines.append("INSERT INTO operator (operator_id, status) VALUES " + ",\n".join(op_vals) + ";")
    lines.append("INSERT INTO operator_location (operator_id, location, recorded_at) VALUES " + ",\n".join(op_loc_vals) + ";")

    # Incidents: 1..5 are aged Sev-1 (wait 600s -> effective priority 160),
    #            6..10 are fresh Sev-5 (wait 5s -> effective priority 51.25),
    #            11..N are mixed Sev 1..5
    inc_vals = []
    for idx in range(1, num_incidents + 1):
        lat = 31.200050 + (idx % 12) * 0.00012
        lon = 29.918550 + (idx // 12) * 0.00012
        if idx <= 5:
            sev = 1
            age_sec = 600 - idx * 5
            desc = f"Aged Sev-1 incident #{idx}"
        elif idx <= 10:
            sev = 5
            age_sec = 5
            desc = f"Fresh Sev-5 incident #{idx}"
        else:
            sev = (idx % 5) + 1
            age_sec = 30 + idx
            desc = f"Concurrency incident #{idx}"
        inc_vals.append(
            f"({idx}, ST_PointFromText('POINT({lat:.6f} {lon:.6f})', 4326), '{desc}', {sev}, 'PENDING', 2, DATE_SUB(NOW(), INTERVAL {age_sec} SECOND))"
        )

    lines.append(
        "INSERT INTO incident (incident_id, location, description, severity, status, citizen_id, created_at) VALUES "
        + ",\n".join(inc_vals)
        + ";"
    )
    lines.append("COMMIT;")
    return "\n".join(lines)


def login(base_url: str, email: str, password: str) -> str:
    resp = requests.post(
        f"{base_url}/api/auth/login",
        json={"email": email, "password": password},
        timeout=10,
    )
    if resp.status_code != 200:
        raise RuntimeError(f"Login failed for {email}: HTTP {resp.status_code} {resp.text}")
    return resp.json()["token"]


def worker(worker_id: int, barrier: threading.Barrier, base_url: str, admin_token: str,
           citizen_token: str, mode: str) -> dict:
    session = requests.Session()
    use_incident_endpoint = (mode == "incidents") or (mode == "mixed" and worker_id % 5 == 0)

    barrier.wait()
    t0 = time.perf_counter()
    try:
        if use_incident_endpoint:
            lat = 31.200200 + (worker_id % 10) * 0.0001
            lon = 29.918600 + (worker_id // 10) * 0.0001
            resp = session.post(
                f"{base_url}/api/incidents",
                headers={"Authorization": f"Bearer {citizen_token}"},
                json={
                    "latitude": lat,
                    "longitude": lon,
                    "severity": (worker_id % 5) + 1,
                    "description": f"Live concurrent report from thread #{worker_id}",
                },
                timeout=30,
            )
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            return {
                "worker": worker_id,
                "endpoint": "POST /api/incidents",
                "status_code": resp.status_code,
                "ms": elapsed_ms,
                "assigned": resp.status_code == 201 and resp.json().get("status") == "ASSIGNED",
                "error": None if resp.status_code in (200, 201) else resp.text[:200],
            }
        else:
            resp = session.post(
                f"{base_url}/api/admin/assign/run",
                headers={"Authorization": f"Bearer {admin_token}"},
                timeout=30,
            )
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            body = resp.json() if resp.headers.get("content-type", "").startswith("application/json") else {}
            return {
                "worker": worker_id,
                "endpoint": "POST /api/admin/assign/run",
                "status_code": resp.status_code,
                "ms": elapsed_ms,
                "assigned": bool(body.get("assigned", False)),
                "dispatch_status": body.get("dispatchStatus"),
                "error": None if resp.status_code == 200 else resp.text[:200],
            }
    except Exception as exc:
        return {
            "worker": worker_id,
            "endpoint": "ERROR",
            "status_code": 0,
            "ms": (time.perf_counter() - t0) * 1000.0,
            "assigned": False,
            "error": str(exc),
        }
    finally:
        session.close()


def run_verification_checks(args) -> tuple[dict[str, int], dict[str, int], list[tuple]]:
    checks = {
        "check1_operators_gt1_active_assignment": """
            SELECT operator_id, COUNT(*) AS active_count
              FROM incident_assignment
             WHERE active_operator_id IS NOT NULL
             GROUP BY operator_id
            HAVING COUNT(*) > 1
        """,
        "check2_incidents_gt1_active_assignment": """
            SELECT incident_id, COUNT(*) AS active_count
              FROM incident_assignment
             WHERE active_incident_id IS NOT NULL
             GROUP BY incident_id
            HAVING COUNT(*) > 1
        """,
        "check3_incidents_gt1_total_assignment": """
            SELECT incident_id, COUNT(*) AS total_assignments
              FROM incident_assignment
             GROUP BY incident_id
            HAVING COUNT(*) > 1
        """,
        "check4_assigned_incidents_without_active_row": """
            SELECT i.incident_id, i.status
              FROM incident i
              LEFT JOIN incident_assignment ia ON ia.active_incident_id = i.incident_id
             WHERE i.status IN ('ASSIGNED', 'ARRIVED')
               AND ia.assignment_id IS NULL
        """,
        "check5_active_assignments_inconsistent_status": """
            SELECT ia.assignment_id, ia.operator_id, o.status, ia.incident_id, i.status
              FROM incident_assignment ia
              JOIN operator o ON o.operator_id = ia.operator_id
              JOIN incident i ON i.incident_id = ia.incident_id
             WHERE (ia.active_operator_id IS NOT NULL OR ia.active_incident_id IS NOT NULL)
               AND (o.status <> 'BUSY' OR i.status NOT IN ('ASSIGNED', 'ARRIVED'))
        """,
    }

    violation_counts = {}
    for name, sql in checks.items():
        rows = query_sql_rows(args, sql)
        violation_counts[name] = len(rows)

    summary_rows = query_sql_rows(
        args,
        """
        SELECT
            (SELECT COUNT(*) FROM operator WHERE status = 'BUSY'),
            (SELECT COUNT(*) FROM operator WHERE status = 'AVAILABLE'),
            (SELECT COUNT(*) FROM incident WHERE status = 'ASSIGNED'),
            (SELECT COUNT(*) FROM incident WHERE status = 'PENDING'),
            (SELECT COUNT(*) FROM incident_assignment WHERE active_operator_id IS NOT NULL),
            (SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'SUCCESS'),
            (SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'FAILED'),
            (SELECT COUNT(*) FROM incident WHERE incident_id BETWEEN 1 AND 5 AND status = 'ASSIGNED')
        """,
    )
    vals = [int(x) for x in summary_rows[0]]
    summary = {
        "busy_operators": vals[0],
        "available_operators": vals[1],
        "assigned_incidents": vals[2],
        "pending_incidents": vals[3],
        "active_assignments": vals[4],
        "success_logs": vals[5],
        "failed_logs": vals[6],
        "aged_sev1_assigned_of_5": vals[7],
    }

    top_aging = query_sql_rows(
        args,
        """
        SELECT incident_id, severity, status, created_at, virtual_created_at
          FROM incident
         WHERE incident_id BETWEEN 1 AND 10
         ORDER BY virtual_created_at ASC, incident_id ASC
        """,
    )
    return violation_counts, summary, top_aging


def main():
    parser = argparse.ArgumentParser(description="Phase 1 HTTP Concurrency Proof for Rapid Dispatch API")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--threads", type=int, default=100, help="Concurrent HTTP workers (default: 100)")
    parser.add_argument("--operators", type=int, default=20, help="Seeded AVAILABLE operators (default: 20)")
    parser.add_argument("--incidents", type=int, default=120, help="Seeded PENDING incidents (default: 120)")
    parser.add_argument("--mode", choices=["assign_run", "mixed", "incidents"], default="mixed")
    parser.add_argument("--db-host", default="127.0.0.1")
    parser.add_argument("--db-port", type=int, default=3306)
    parser.add_argument("--db-user", default="root")
    parser.add_argument("--db-password", default=os.environ.get("DB_PASSWORD", ""))
    parser.add_argument("--db-name", default="Rapid_Dispatch_System")
    parser.add_argument("--mysql-bin", default=None)
    parser.add_argument("--output", default=None, help="Optional file path to save full results")
    args = parser.parse_args()

    out_lines: list[str] = []

    def emit(line: str = ""):
        print(line)
        out_lines.append(line)

    emit("=" * 76)
    emit("RAPID RESPONSE DISPATCH SYSTEM - PHASE 1 CONCURRENCY PROOF")
    emit("=" * 76)
    emit(f"Timestamp      : {datetime.now(timezone.utc).isoformat()}")
    emit(f"Server URL     : {args.base_url}")
    emit(f"DB Interface   : {MYSQL_DRIVER} ({args.db_host}:{args.db_port}/{args.db_name})")
    emit(f"Configuration  : threads={args.threads}, operators={args.operators}, incidents={args.incidents}, mode={args.mode}")
    emit("")

    emit("[1/4] Resetting & seeding concurrency fixture in MySQL...")
    execute_sql_script(args, build_seed_sql(args.operators, args.incidents))
    emit(f"      Seeded {args.operators} AVAILABLE operators and {args.incidents} PENDING incidents.")

    emit("[2/4] Authenticating via POST /api/auth/login...")
    admin_token = login(args.base_url, ADMIN_EMAIL, ADMIN_PASSWORD)
    citizen_token = login(args.base_url, CITIZEN_EMAIL, CITIZEN_PASSWORD)
    emit("      Obtained valid ADMIN and CITIZEN JWT tokens.")

    emit(f"[3/4] Firing {args.threads} simultaneous HTTP requests via threading.Barrier...")
    barrier = threading.Barrier(args.threads)
    t_wall_start = time.perf_counter()
    results = []
    with ThreadPoolExecutor(max_workers=args.threads) as pool:
        futures = [
            pool.submit(worker, i, barrier, args.base_url, admin_token, citizen_token, args.mode)
            for i in range(args.threads)
        ]
        for fut in as_completed(futures):
            results.append(fut.result())
    wall_ms = (time.perf_counter() - t_wall_start) * 1000.0

    status_counts = Counter(r["status_code"] for r in results)
    endpoint_counts = Counter(r["endpoint"] for r in results)
    errors = [r for r in results if r["error"] is not None]
    latencies = sorted(r["ms"] for r in results)
    avg_ms = sum(latencies) / len(latencies)
    p50_ms = latencies[len(latencies) // 2]
    p95_ms = latencies[min(len(latencies) - 1, int(len(latencies) * 0.95))]

    emit("")
    emit("--- HTTP Execution Summary ---")
    emit(f"Wall Time          : {wall_ms:.1f} ms")
    emit(f"Endpoints Hit      : {dict(endpoint_counts)}")
    emit(f"HTTP Status Codes  : {dict(status_counts)}")
    emit(f"Latency avg/p50/p95: {avg_ms:.1f} ms / {p50_ms:.1f} ms / {p95_ms:.1f} ms")
    emit(f"Request Errors     : {len(errors)}")
    if errors:
        emit(f"Sample Error       : {errors[0]}")

    emit("")
    emit("[4/4] Running sql/concurrency_check.sql verification queries...")
    violations, summary, top_aging = run_verification_checks(args)

    emit("")
    emit("--- Zero Double-Assignment Verification (ALL MUST BE 0 ROWS) ---")
    for check_name, count in violations.items():
        emit(f"  {check_name:48s}: {count} rows")

    emit("")
    emit("--- Post-Test Database State Summary ---")
    for k, v in summary.items():
        emit(f"  {k:32s}: {v}")

    emit("")
    emit("--- Priority Aging Proof (Incidents 1..5 aged Sev-1 vs 6..10 fresh Sev-5) ---")
    for row in top_aging:
        emit(f"  incident_id={row[0]} | sev={row[1]} | status={row[2]} | created={row[3]} | virtual={row[4]}")

    all_zero_violations = all(c == 0 for c in violations.values())
    counts_consistent = (
        summary["busy_operators"]
        == summary["assigned_incidents"]
        == summary["active_assignments"]
        == summary["success_logs"]
        == args.operators
    )
    aging_verified = summary["aged_sev1_assigned_of_5"] == 5
    passed = all_zero_violations and counts_consistent and aging_verified and len(errors) == 0

    emit("")
    emit("=" * 76)
    emit(f"OVERALL RESULT: {'PASS - Zero double assignments & full state consistency!' if passed else 'FAIL'}")
    emit("=" * 76)

    if args.output:
        out_path = Path(args.output)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text("\n".join(out_lines) + "\n", encoding="utf-8")
        print(f"\nSaved output to {out_path}")

    sys.exit(0 if passed else 1)


if __name__ == "__main__":
    main()
