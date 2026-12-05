# Backend Design Notes — Part A: Rapid Response Dispatch System (Phase 1)

> Draft backend section for the 2–3 page Phase 1 Design Notes deliverable (Alexandria University — Database Systems).

---

## 1. Architecture & Why Raw JDBC (No ORM)

The Phase 1 backend is a stateless **Java 21 + Spring Boot 3.5** REST API using **Spring JDBC (`JdbcTemplate`, `NamedParameterJdbcTemplate`, `CallableStatement`) + HikariCP** directly against **MySQL 8 (InnoDB)**. No JPA, Hibernate, or Spring Data dependencies exist anywhere in the project.

**Why JDBC instead of an ORM:**
1. **Explicit SQL and Locking Control:** Emergency dispatch depends on exact MySQL 8 primitives — `FOR UPDATE SKIP LOCKED`, `SET TRANSACTION ISOLATION LEVEL READ COMMITTED`, `ST_PointFromText(..., 4326)`, `ST_Distance_Sphere(...)`, `INSERT ... ON DUPLICATE KEY UPDATE`, and `CALL sp_dispatch_next_incident()`. ORMs obscure query plans, generate unpredictable `SELECT`s, and fight database-managed triggers and stored procedures.
2. **Zero Hidden Overhead on High-Frequency Writes:** Operators send GPS updates every 2–3 seconds (up to 500–1,000 concurrent operators in Phase 2). With raw JDBC, `POST /api/operators/location` executes a **single parameterized UPSERT** with zero entity hydration, zero dirty-checking, and zero extra reads.
3. **Predictable Connection Pooling:** HikariCP (`DB_POOL_SIZE`, default `50`) gives deterministic concurrency bounds and keeps `autocommit=true` on pooled connections so `sp_dispatch_next_incident()` owns its transaction boundaries cleanly.
4. **Phase 2 Real-Time Readiness:** `AssignmentService` and `OperatorService` emit post-commit events to an `AssignmentListener` interface (currently implemented by `LoggingAssignmentListener`). Phase 2 can register a WebSocket broadcaster bean without modifying SQL or transactional dispatch code.

---

## 2. Priority Formula & Aging Justification

Every pending incident has an effective priority that grows continuously while waiting so low-severity incidents are never starved during surges:

$$\text{effective\_priority}(t) = w[\text{severity}] + \text{minutes\_waiting}(t) \times r$$

**Configured defaults** (centralized in `src/main/resources/dispatch-config.yml`):
- **Severity weights $w[s]$:** `1 → 10`, `2 → 20`, `3 → 30`, `4 → 40`, `5 → 50`
- **Aging rate $r$:** `15.0` priority points per minute of waiting

### Why these parameters work
- A brand-new **Severity 5** incident starts at **50** points, while a **Severity 1** incident starts at **10** points (maximum gap = **40** points).
- At **15 points/minute**, a Severity 1 incident overtakes a brand-new Severity 5 incident after $40 / 15 = 2.67\text{ minutes}$ (160 seconds), and overtakes a Severity 3 incident after $20 / 15 = 1.33\text{ minutes}$.
- Under the Phase 2 Baseline/Stress load tests (5-minute incident storm creating a sustained backlog), this guarantees that **critical Severity 4–5 incidents are dispatched first immediately**, while **Severity 1–2 incidents visibly age into dispatch well within the 5-minute window** instead of starving indefinitely.

### Index-Backed Equivalence (`virtual_created_at` — Option A)
Computing `ORDER BY w[severity] + minutes_waiting * r DESC` at query time prevents MySQL from using an index on `PENDING` incidents, forcing a full scan and `filesort` on every dispatch attempt. Instead, we exploit an exact algebraic equivalence:

$$\text{effective\_priority}(t) = \frac{r}{60} \cdot \left(t - \underbrace{\left(\text{created\_at} - \frac{w[\text{severity}]}{r} \cdot 60\text{ sec}\right)}_{\text{virtual\_created\_at}}\right)$$

Because $r > 0$ and the current timestamp $t$ is identical for every row evaluated in a query, **maximizing $\text{effective\_priority}(t)$ is mathematically identical to minimizing `virtual_created_at`**.
- The `before_incident_insert` trigger computes `virtual_created_at` on insert.
- `sp_dispatch_next_incident()` selects `WHERE status = 'PENDING' ORDER BY virtual_created_at ASC, created_at ASC, incident_id ASC LIMIT 1 FOR UPDATE SKIP LOCKED`, turning dynamic priority aging into an **$O(\log N)$ B-tree index scan** on `(status, virtual_created_at ASC)`.
- API read queries (`GET /api/incidents/{id}`, `GET /api/admin/incidents`, etc.) still compute live `effective_priority` in SQL directly from `created_at` and `NOW()` using the weights and aging rate from `dispatch-config.yml`, so callers always see the exact live score.

---

## 3. How Double Assignment Is Prevented (Defense in Depth)

Concurrency correctness is enforced at **four layers**, with the database acting as the ultimate source of truth:

### Layer 1: Database Uniqueness Constraints (Hard Invariant)
In `incident_assignment`, two nullable columns carry `UNIQUE` indexes:
- `active_operator_id BIGINT UNIQUE KEY`
- `active_incident_id BIGINT UNIQUE KEY`

When an assignment is created, both columns are populated with `(operator_id, incident_id)`. When the incident is resolved, the `after_incident_resolved_update` trigger sets both columns to `NULL`. Because MySQL `UNIQUE` indexes permit multiple `NULL` values while forbidding duplicate non-`NULL` values:
- Historical resolved assignments are preserved without conflict.
- **No operator can ever hold two active incidents**, and **no incident can ever receive two active operators** — even if application code is bypassed completely (proven by `sql/constraint_violation_demo.sql`, which produces MySQL Error `1062`).

### Layer 2: Row-Level Locking with `FOR UPDATE SKIP LOCKED`
Inside `sp_dispatch_next_incident()`:
1. **Top Incident Lock:** `SELECT incident_id, location ... FROM incident WHERE status = 'PENDING' ORDER BY virtual_created_at ASC, created_at ASC, incident_id ASC LIMIT 1 FOR UPDATE SKIP LOCKED` acquires an exclusive InnoDB row lock on the highest-priority unlocked pending incident. Concurrent workers immediately skip locked incidents instead of queuing behind them.
2. **Nearest Operator Lock (Non-Locking Sort + Targeted Lock):** A `FOR UPDATE` directly on a `JOIN ... ORDER BY ST_Distance_Sphere(...)` query would lock every scanned `AVAILABLE` operator row during sorting, causing severe lock contention and deadlocks. Instead, `sp_dispatch_next_incident()` opens a non-locking cursor sorted by `ST_Distance_Sphere(v_incident_location, ol.location) ASC, o.operator_id ASC` and locks candidates one at a time via:
   ```sql
   SELECT operator_id INTO v_operator_id
     FROM operator
    WHERE operator_id = v_cand_id AND status = 'AVAILABLE'
      FOR UPDATE SKIP LOCKED;
   ```
   If the nearest operator was just locked by a concurrent worker, InnoDB immediately skips it and claims the next nearest unlocked operator.
3. **Atomic Commit:** Within the same transaction, the procedure inserts into `incident_assignment`, updates `operator.status = 'BUSY'`, updates `incident.status = 'ASSIGNED'`, writes a `SUCCESS` audit log, and commits.

### Layer 3: Transaction Isolation (`READ COMMITTED`)
`sp_dispatch_next_incident()` explicitly sets `SET TRANSACTION ISOLATION LEVEL READ COMMITTED` before `START TRANSACTION`:
- Under InnoDB's default `REPEATABLE READ`, secondary-index range scans acquire **gap locks / next-key locks** that cause phantom deadlocks among concurrent workers scanning `status = 'PENDING'` and `status = 'AVAILABLE'`.
- `READ COMMITTED` disables gap locking on non-unique index scans and guarantees each worker's `SELECT` sees freshly committed assignments from sibling transactions immediately.

### Layer 4: Triggers & Application Deadlock Retry
- **Triggers:** `guard_on_incident_assigenment` verifies `operator.status = 'AVAILABLE'` and `incident.status = 'PENDING'` before insert; `illegal_status_update_for_operator` prevents a `BUSY` operator from abandoning an active assignment (`OFF_DUTY`/`AVAILABLE`); `consistent_incident_lifecycle` enforces the strict state machine `PENDING → ASSIGNED → ARRIVED → RESOLVED`.
- **Retry Policy:** If extreme contention still produces a transient MySQL deadlock (`1213`) or lock wait timeout (`1205`), `sp_dispatch_next_incident()` rolls back, logs the failure, and `RESIGNAL`s. `AssignmentService.assignNext()` catches `1213`/`1205` and retries up to `max-attempts` (default 5) with jittered exponential backoff (`20 ms` → `150 ms`).

---

## 4. Schema & Index Choices

| Table | Index | Purpose |
|---|---|---|
| `incident` | `(status, virtual_created_at ASC)` | Primary dispatch queue scan: finds highest-priority `PENDING` incident in $O(\log N)$ without filesort. |
| `incident` | `SPATIAL INDEX (location)` | Spatial indexing on WGS 84 (`SRID 4326`) coordinates for future bounding-box pre-filtering and map viewport queries. |
| `incident` | `idx_incident_citizen_created (citizen_id, created_at DESC)` *(in `sql/05_fixes.sql`)* | Fast citizen history lookup (`GET /api/incidents/mine`) without filesort. |
| `operator` | `INDEX (status)` | Fast filtering of `AVAILABLE` operators during dispatch and admin counts. |
| `operator_location` | `PRIMARY KEY (operator_id)` + `SPATIAL INDEX (location)` | $O(1)$ primary-key UPSERT for high-frequency `POST /api/operators/location` writes + spatial indexing for nearest-unit queries. |
| `incident_assignment` | `UNIQUE (active_operator_id)`, `UNIQUE (active_incident_id)` | Enforces 1:1 active assignment invariant and gives $O(1)$ lookup for `GET /api/operators/me/assignment`. |
| `incident_assignment` | `INDEX (operator_id)` + FK index on `incident_id` | Fast historical joins for incident status tracking and Phase 2 utilization/response-time views. |
| `user` | `UNIQUE (email)` | Fast login lookup and prevents duplicate account registration. |

---

## 5. Trigger Points & Batch Guard

Assignment runs automatically on all three supply/demand state changes:
1. **New incident reported** (`POST /api/incidents`)
2. **Operator goes on duty** (`POST /api/operators/duty/on`)
3. **Operator resolves an active assignment** (`POST /api/assignments/{id}/resolve`, after `after_incident_resolved_update` frees the operator)

Each trigger invokes `AssignmentService.assignUntilExhausted()`, which loops `assignNext()` until MySQL reports `NO_PENDING_INCIDENT` or `NO_AVAILABLE_OPERATOR`, guarded by `dispatch.assignment.max-batch-size` (default `50`) so no single HTTP request can spin indefinitely under sustained load. `POST /api/admin/assign/run` exposes a single atomic attempt directly (or `?drain=true` for a guarded batch) for testing and concurrency verification.
