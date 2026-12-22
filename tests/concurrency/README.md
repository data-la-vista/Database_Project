# Concurrency Proof (Phase 1)

This folder contains the Phase 1 concurrency proof showing **zero double assignments** under 50+ simultaneous HTTP dispatch attempts (default: **100** synchronized threads via `threading.Barrier`).

## Prerequisites
1. MySQL 8 is running with all SQL scripts loaded in order:
   1. `Rapid_Dispatch_System_creation_schema.sql`
   2. `DB_Triggers_&_Procedures/Integrity_Validation_Triggers.sql`
   3. `DB_Triggers_&_Procedures/Dispatch_Next_Incident_Procedure.sql`
   4. `rapid_dispatch_seed-v2.sql`
   5. `sql/05_fixes.sql`
2. Spring Boot server is running on `http://localhost:8080`.
3. Python 3 with `requests` (`pip install requests`). `pymysql` is optional — if absent, the script uses the local `mysql` CLI automatically.

## 1. Run the HTTP Concurrency Proof (100 simultaneous requests)

```powershell
python tests/concurrency/concurrency_proof.py `
  --base-url http://localhost:8080 `
  --db-user root `
  --db-password YOUR_MYSQL_PASSWORD `
  --threads 100 `
  --operators 20 `
  --incidents 120 `
  --mode mixed `
  --output tests/concurrency/results.txt
```

Supported `--mode` values:
- `mixed` *(default)*: 80 threads fire `POST /api/admin/assign/run` + 20 threads fire `POST /api/incidents` at the exact same instant.
- `assign_run`: all 100 threads fire `POST /api/admin/assign/run` simultaneously.
- `incidents`: all 100 threads report incidents simultaneously via `POST /api/incidents`.

## 2. Run the Verification SQL Manually

```powershell
mysql -u root -p < sql/concurrency_check.sql
```

All five integrity checks in `sql/concurrency_check.sql` must return **0 rows**.

## 3. Prove Database-Level Constraint Enforcement Directly

To demonstrate that MySQL itself blocks duplicate active assignments and illegal status transitions even if application code is bypassed:

```powershell
mysql -u root -p --force < sql/constraint_violation_demo.sql
```

Expected errors:
- **TEST A**: `ERROR 1062 (23000): Duplicate entry '900002' for key 'incident_assignment.active_operator_id'`
- **TEST B**: `ERROR 1062 (23000): Duplicate entry '900001' for key 'incident_assignment.active_incident_id'`
- **TEST C**: `ERROR 1644 (45000): Condition failed: Operator trying to abandon the incident assignment`
- **TEST D**: `ERROR 1644 (45000): UPDATE failed: status update violating lifecycle`
