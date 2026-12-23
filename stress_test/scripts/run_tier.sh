#!/usr/bin/env bash
set -euo pipefail

TIER="${1:?Usage: $0 <SMOKE|BASELINE|STRESS|SPIKE>}"
TIER="$(echo "$TIER" | tr '[:lower:]' '[:upper:]')"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
STRESS_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJECT_DIR="$(cd "$STRESS_DIR/.." && pwd)"

HOST="${HOST:-http://localhost:8080}"
DB_USER="${DB_USER:-mysql_user}"
DB_PASSWORD="${DB_PASSWORD:-password}"
DB_NAME="${DB_NAME:-Rapid_Dispatch_System}"
SKIP_DB_RESET="${SKIP_DB_RESET:-0}"
OP_SPAWN_RATE="${OP_SPAWN_RATE:-25}"
CITIZEN_SPAWN_RATE="${CITIZEN_SPAWN_RATE:-25}"

# Locate MySQL CLI (Linux/macOS PATH or Windows default MySQL 8.0 install)
if command -v mysql >/dev/null 2>&1; then
    MYSQL_BIN="mysql"
elif [[ -x "/c/Program Files/MySQL/MySQL Server 8.0/bin/mysql.exe" ]]; then
    MYSQL_BIN="/c/Program Files/MySQL/MySQL Server 8.0/bin/mysql.exe"
else
    echo "[ERROR] mysql CLI not found in PATH."
    exit 1
fi

# Locate Python & Locust in venv (Linux/macOS bin/ or Windows Scripts/) or PATH
if [[ -x "$PROJECT_DIR/../.venv/bin/locust" ]]; then
    VENV_BIN="$PROJECT_DIR/../.venv/bin"
elif [[ -x "$PROJECT_DIR/.venv/bin/locust" ]]; then
    VENV_BIN="$PROJECT_DIR/.venv/bin"
elif [[ -x "$PROJECT_DIR/../.venv/Scripts/locust.exe" ]]; then
    VENV_BIN="$PROJECT_DIR/../.venv/Scripts"
elif [[ -x "$PROJECT_DIR/.venv/Scripts/locust.exe" ]]; then
    VENV_BIN="$PROJECT_DIR/.venv/Scripts"
elif command -v locust >/dev/null 2>&1; then
    VENV_BIN="$(dirname "$(command -v locust)")"
else
    echo "[ERROR] locust not found in .venv or PATH. Install with: pip install locust"
    exit 1
fi
LOCUST_BIN="$VENV_BIN/locust"

if [[ -x "$VENV_BIN/python" ]]; then
    PYTHON_BIN="$VENV_BIN/python"
elif [[ -x "$VENV_BIN/python.exe" ]]; then
    PYTHON_BIN="$VENV_BIN/python.exe"
elif [[ -x "$(dirname "$VENV_BIN")/python.exe" ]]; then
    PYTHON_BIN="$(dirname "$VENV_BIN")/python.exe"
elif command -v python3 >/dev/null 2>&1; then
    PYTHON_BIN="$(command -v python3)"
else
    PYTHON_BIN="$(command -v python)"
fi

# Convert STRESS_DIR to Windows path for native Windows python.exe when running in Git Bash
if command -v cygpath >/dev/null 2>&1; then
    STRESS_DIR_PY="$(cygpath -m "$STRESS_DIR")"
else
    STRESS_DIR_PY="$STRESS_DIR"
fi

# Read tier & seeded admin parameters from single source of truth (stress_test/config.py)
read -r SIM_OPS CITIZEN_USERS OP_START OP_END ADMIN_EMAIL ADMIN_PASSWORD ADMIN_HASH < <(
    TIER="$TIER" "$PYTHON_BIN" -c '
import sys
sys.path.insert(0, "'"$STRESS_DIR_PY"'")
import config
t = config.ACTIVE_TIER
print(
    t["SIMULATED_OPERATORS"],
    t["CITIZEN_USERS"],
    config.OP_START,
    config.OP_END,
    config.ADMIN_EMAIL,
    config.ADMIN_PASSWORD,
    config.ADMIN_PASSWORD_BCRYPT,
)
' | tr -d '\r'
)
LOCAL_OPS=$((OP_END - OP_START + 1))

TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
OUT_DIR="$STRESS_DIR/results/${TIER,,}_${TIMESTAMP}"
mkdir -p "$OUT_DIR"

OPS_PID=""
cleanup() {
    if [[ -n "$OPS_PID" ]] && kill -0 "$OPS_PID" 2>/dev/null; then
        echo "[run_tier] Stopping operator Locust (PID $OPS_PID)..."
        kill -TERM "$OPS_PID" 2>/dev/null || true
        wait "$OPS_PID" 2>/dev/null || true
    fi
}
trap cleanup EXIT INT TERM

echo "================================================================"
echo " Tier:          $TIER"
echo " Host:          $HOST"
echo " Admin Web Map: $HOST/admin/index.html"
echo " Admin Login:   $ADMIN_EMAIL / $ADMIN_PASSWORD"
echo " Operators:     $LOCAL_OPS (range $OP_START..$OP_END, spawn $OP_SPAWN_RATE/s)"
echo " Citizens:      $CITIZEN_USERS (spawn $CITIZEN_SPAWN_RATE/s)"
echo " Output dir:    $OUT_DIR"
echo "================================================================"

# 1. Verify Spring Boot is reachable
HTTP_CODE="$(curl -s -o /dev/null -w "%{http_code}" "$HOST/v3/api-docs" || true)"
if [[ "$HTTP_CODE" != "200" ]]; then
    echo "[ERROR] Spring Boot is not reachable at $HOST (HTTP $HTTP_CODE)."
    echo "Start it first with: ./gradlew --no-daemon bootRun"
    exit 1
fi

# 2. Reset & initialize clean MySQL schema + stats views + seeded Admin (unless SKIP_DB_RESET=1)
if [[ "$SKIP_DB_RESET" != "1" ]]; then
    echo "[1/5] Resetting clean MySQL database ($DB_NAME)..."
    "$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" < "$PROJECT_DIR/Rapid_Dispatch_System_creation_schema.sql"
    "$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" < "$PROJECT_DIR/DB_Triggers_&_Procedures/Integrity_Validation_Triggers.sql"
    "$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" < "$PROJECT_DIR/sql/05_fixes.sql"
    "$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" < "$PROJECT_DIR/sql/06_analytics_views.sql"

    echo "      Seeding ADMIN user ($ADMIN_EMAIL) for Admin Live Web Map..."
    "$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -e "
        INSERT INTO user (role, full_name, email, password)
        VALUES ('ADMIN', 'Zaid Brown', '$ADMIN_EMAIL', '$ADMIN_HASH')
        ON DUPLICATE KEY UPDATE password = VALUES(password);
    "
else
    echo "[1/5] Skipping DB reset (SKIP_DB_RESET=1)."
fi

# 3. Start Operator Locust in background
echo "[2/5] Starting $LOCAL_OPS operators (WebSockets + GPS)..."
HOST="$HOST" TIER="$TIER" OP_START="$OP_START" OP_END="$OP_END" \
    "$LOCUST_BIN" -f "$STRESS_DIR/operator_load.py" \
    --headless -u "$LOCAL_OPS" -r "$OP_SPAWN_RATE" \
    --csv="$OUT_DIR/operators" \
    --html="$OUT_DIR/operators_report.html" \
    > "$OUT_DIR/operators.log" 2>&1 &
OPS_PID=$!

# Wait until all operators in this run are AVAILABLE in MySQL
echo "[3/5] Waiting for $LOCAL_OPS operators to authenticate & go ON DUTY..."
READY=0
for _ in $(seq 1 300); do
    if ! kill -0 "$OPS_PID" 2>/dev/null; then
        echo "[ERROR] Operator Locust exited early. Check $OUT_DIR/operators.log"
        tail -n 30 "$OUT_DIR/operators.log"
        exit 1
    fi
    READY="$("$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" -N -s "$DB_NAME" \
        -e "SELECT COUNT(*) FROM operator WHERE status = 'AVAILABLE';" 2>/dev/null || echo 0)"
    if [[ "$READY" -ge "$LOCAL_OPS" ]]; then
        echo "      All $READY/$LOCAL_OPS operators are AVAILABLE!"
        break
    fi
    sleep 1
done
if [[ "$READY" -lt "$LOCAL_OPS" ]]; then
    echo "[ERROR] Timed out waiting for operators ($READY/$LOCAL_OPS ready)."
    exit 1
fi

# 4. Run Citizen Locust until all incidents are created AND resolved
echo "[4/5] Running $CITIZEN_USERS citizens for tier $TIER..."
HOST="$HOST" TIER="$TIER" \
    "$LOCUST_BIN" -f "$STRESS_DIR/citizen_load.py" \
    --headless -u "$CITIZEN_USERS" -r "$CITIZEN_SPAWN_RATE" \
    --csv="$OUT_DIR/citizens" \
    --html="$OUT_DIR/citizens_report.html" \
    2>&1 | tee "$OUT_DIR/citizens.log"

# Stop operators cleanly (SIGUSR1 on Linux/macOS, fallback to SIGINT/SIGTERM on Windows)
echo "[5/5] Shutting down operators & extracting MySQL verification reports..."
if ! kill -USR1 "$OPS_PID" 2>/dev/null; then
    kill -INT "$OPS_PID" 2>/dev/null || kill -TERM "$OPS_PID" 2>/dev/null || true
fi
wait "$OPS_PID" 2>/dev/null || true
OPS_PID=""

# Export zero-double-assignment verification + timing summary CSV + SQL views snapshot
"$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" -t < "$PROJECT_DIR/sql/concurrency_check.sql" \
    > "$OUT_DIR/concurrency_check.txt"

"$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -t -e "
    SELECT * FROM v_response_time_stats;
    SELECT * FROM v_fleet_utilization;
    SELECT * FROM v_incidents_per_hour LIMIT 10;
" > "$OUT_DIR/stats_views_summary.txt" 2>/dev/null || true

"$MYSQL_BIN" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -B -e "
SELECT
  '$TIER' AS tier,
  COUNT(*) AS total_incidents,
  SUM(status = 'RESOLVED') AS resolved_incidents,
  TIMESTAMPDIFF(SECOND, MIN(i.created_at), MAX(i.created_at)) AS creation_span_sec,
  TIMESTAMPDIFF(SECOND, MIN(i.created_at), MAX(ia.resolved_at)) AS total_drain_sec,
  ROUND(AVG(TIMESTAMPDIFF(SECOND, i.created_at, ia.assigned_at)), 2) AS avg_wait_sec,
  ROUND(AVG(TIMESTAMPDIFF(SECOND, ia.assigned_at, ia.arrived_at)), 2) AS avg_drive_sec,
  ROUND(AVG(TIMESTAMPDIFF(SECOND, i.created_at, ia.arrived_at)), 2) AS avg_response_sec,
  ROUND(AVG(TIMESTAMPDIFF(SECOND, i.created_at, ia.resolved_at)), 2) AS avg_resolve_sec
FROM incident i
LEFT JOIN incident_assignment ia ON ia.incident_id = i.incident_id;
" | tr '\t' ',' > "$OUT_DIR/db_summary.csv"

echo ""
echo "=== DB Concurrency Check ==="
cat "$OUT_DIR/concurrency_check.txt"
echo ""
echo "=== DB Timing Summary ($OUT_DIR/db_summary.csv) ==="
cat "$OUT_DIR/db_summary.csv"
echo ""
echo "=== Extracted CSV & Report Files ==="
ls -lh "$OUT_DIR"
