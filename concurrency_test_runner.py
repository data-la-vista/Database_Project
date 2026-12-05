#!/usr/bin/env python3
"""
Rapid Dispatch System - Concurrent Dispatch Stress Test Runner
Fires N simultaneous threads (synchronized via threading.Barrier) calling
sp_dispatch_next_incident(), then verifies zero double-assignments and state consistency.

Usage:
    # 1. Load isolated fixture first (optional if running against your own state):
    mysql -u root -p < concurrency_test_setup.sql

    # 2. Run 80 concurrent workers against 60 operators & 80 incidents:
    python3 concurrency_test_runner.py --host 127.0.0.1 --user root --password YOUR_PWD --threads 80
"""

import argparse
import sys
import time
import threading
from concurrent.futures import ThreadPoolExecutor, as_completed

try:
    import pymysql

    DRIVER = "pymysql"
except ImportError:
    try:
        import mysql.connector

        DRIVER = "mysql-connector"
    except ImportError:
        sys.exit(
            "Install a MySQL driver first: pip install pymysql  (or mysql-connector-python)"
        )


def connect(args):
    # autocommit=True ensures post-ROLLBACK log inserts inside sp_dispatch_next_incident persist
    if DRIVER == "pymysql":
        return pymysql.connect(
            host=args.host,
            port=args.port,
            user=args.user,
            password=args.password,
            database=args.database,
            autocommit=True,
        )
    return mysql.connector.connect(
        host=args.host,
        port=args.port,
        user=args.user,
        password=args.password,
        database=args.database,
        autocommit=True,
    )


def worker(worker_id, barrier, args):
    conn = connect(args)
    try:
        cur = conn.cursor()
        # Hold all threads here so every worker hits MySQL at the exact same instant
        barrier.wait()
        t0 = time.perf_counter()
        cur.callproc("sp_dispatch_next_incident")
        elapsed_ms = (time.perf_counter() - t0) * 1000.0
        cur.close()
        return {"worker": worker_id, "ok": True, "ms": elapsed_ms, "error": None}
    except Exception as exc:
        return {"worker": worker_id, "ok": False, "ms": 0.0, "error": str(exc)}
    finally:
        conn.close()


def verify(args):
    conn = connect(args)
    cur = conn.cursor()

    queries = {
        "duplicate_incidents": """
            SELECT COUNT(*) FROM (
                SELECT incident_id FROM incident_assignment
                GROUP BY incident_id HAVING COUNT(*) > 1
            ) t
        """,
        "duplicate_active_ops": """
            SELECT COUNT(*) FROM (
                SELECT operator_id FROM incident_assignment
                WHERE active_operator_id IS NOT NULL
                GROUP BY operator_id HAVING COUNT(*) > 1
            ) t
        """,
        "busy_operators": "SELECT COUNT(*) FROM operator WHERE status = 'BUSY'",
        "assigned_incidents": "SELECT COUNT(*) FROM incident WHERE status = 'ASSIGNED'",
        "active_assignments": "SELECT COUNT(*) FROM incident_assignment WHERE active_operator_id IS NOT NULL",
        "available_operators": "SELECT COUNT(*) FROM operator WHERE status = 'AVAILABLE'",
        "pending_incidents": "SELECT COUNT(*) FROM incident WHERE status = 'PENDING'",
        "success_logs": "SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'SUCCESS'",
        "no_op_fail_logs": "SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'FAILED' AND failure_reason = 'NO_AVAILABLE_OPERATOR'",
        "other_fail_logs": "SELECT COUNT(*) FROM incident_assignment_log WHERE status = 'FAILED' AND failure_reason <> 'NO_AVAILABLE_OPERATOR'",
        "aged_sev1_assigned": "SELECT COUNT(*) FROM incident WHERE incident_id BETWEEN 1 AND 5 AND status = 'ASSIGNED'",
    }

    metrics = {}
    for key, sql in queries.items():
        cur.execute(sql)
        metrics[key] = cur.fetchone()[0]

    cur.close()
    conn.close()
    return metrics


def main():
    parser = argparse.ArgumentParser(
        description="Concurrent stress test for sp_dispatch_next_incident"
    )
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=3306)
    parser.add_argument("--user", default="root")
    parser.add_argument("--password", required=True)
    parser.add_argument("--database", default="Rapid_Dispatch_System")
    parser.add_argument(
        "--threads",
        type=int,
        default=80,
        help="Simultaneous dispatch workers (default: 80)",
    )
    args = parser.parse_args()

    print(
        f"Driver: {DRIVER} | Launching {args.threads} synchronized workers against {args.database}..."
    )
    barrier = threading.Barrier(args.threads)
    t_start = time.perf_counter()

    results = []
    with ThreadPoolExecutor(max_workers=args.threads) as pool:
        futures = [pool.submit(worker, i, barrier, args) for i in range(args.threads)]
        for fut in as_completed(futures):
            results.append(fut.result())

    total_ms = (time.perf_counter() - t_start) * 1000.0
    errors = [r for r in results if not r["ok"]]
    latencies = sorted(r["ms"] for r in results if r["ok"])
    p50 = latencies[len(latencies) // 2] if latencies else 0.0
    p95 = latencies[int(len(latencies) * 0.95)] if latencies else 0.0

    m = verify(args)

    print("\n--- Execution Summary ---")
    print(f"Wall time       : {total_ms:.1f} ms")
    print(f"Workers OK/Err  : {len(latencies)} / {len(errors)}")
    print(f"Latency p50/p95 : {p50:.1f} ms / {p95:.1f} ms")
    if errors:
        print("Sample error    :", errors[0]["error"])

    print("\n--- Integrity Verification ---")
    for k, v in m.items():
        print(f"{k:24s}: {v}")

    passed = (
        len(errors) == 0
        and m["duplicate_incidents"] == 0
        and m["duplicate_active_ops"] == 0
        and m["busy_operators"]
        == m["assigned_incidents"]
        == m["active_assignments"]
        == m["success_logs"]
        and m["other_fail_logs"] == 0
    )

    print(
        "\nRESULT:",
        (
            "PASS - Zero double-assignments & full state consistency."
            if passed
            else "FAIL - Integrity check failed!"
        ),
    )
    sys.exit(0 if passed else 1)


if __name__ == "__main__":
    main()
