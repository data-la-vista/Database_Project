# Backend Architecture & Database Decision Log (Phase 1)

> Structured decision log for the Phase 1 Rapid Response Dispatch backend. Team members should review each entry, fill in ownership (`Owner`), and adjust the `AI input` column to reflect final team review decisions.

---

### Decision #1 — 2026-12-06
- **Decision:** Use `SELECT ... FOR UPDATE SKIP LOCKED` with a non-locking distance cursor instead of plain `SELECT ... FOR UPDATE`.
- **Context:** Under 50–1,000 concurrent dispatch attempts, multiple transactions compete for the top `PENDING` incident and nearest `AVAILABLE` operator at the exact same instant.
- **Options considered:**
  1. *Plain `SELECT ... FOR UPDATE`:* Simple SQL, but concurrent workers block waiting on the same top incident and same nearest operator, serializing throughput and increasing lock-wait timeouts (`1205`) and deadlocks (`1213`).
  2. *`SELECT ... FOR UPDATE SKIP LOCKED` + non-locking distance cursor:* Workers skip locked incidents and locked candidate operators immediately, claiming distinct `(incident, operator)` pairs in parallel. Slightly more complex procedure code because candidate operators are fetched from a cursor and locked individually.
- **Choice and reason:** Chose **Option 2 (`SKIP LOCKED` + non-locking cursor)**. Sorting by `ST_Distance_Sphere` inside a locking `SELECT` would lock all scanned available operators; separating the read sort from targeted `FOR UPDATE SKIP LOCKED` eliminates unnecessary row locks while preserving nearest-first assignment.
- **AI input:** AI confirmed the existing cursor + `SKIP LOCKED` pattern in `sp_dispatch_next_incident()`, kept it intact, and added a defense-in-depth `NOT EXISTS` active-assignment predicate plus deterministic `created_at ASC, incident_id ASC` tie-breaking in `sql/05_fixes.sql`.
- **Owner:** TBD – team member

---

### Decision #2 — 2026-12-06
- **Decision:** Run assignment transactions at `READ COMMITTED` isolation level instead of MySQL's default `REPEATABLE READ`.
- **Context:** InnoDB's default `REPEATABLE READ` acquires gap locks and next-key locks on secondary index scans (`status = 'PENDING'`, `status = 'AVAILABLE'`), causing frequent deadlocks under concurrent inserts and assignments.
- **Options considered:**
  1. *`REPEATABLE READ` (InnoDB default):* Strong snapshot consistency, but gap locking causes concurrent `INSERT INTO incident` and `SELECT ... FOR UPDATE` transactions to collide and deadlock.
  2. *`READ COMMITTED`:* Eliminates gap locks on non-unique index scans and lets each `SELECT` see freshly committed assignments immediately; still acquires exact record locks on matched rows via `FOR UPDATE SKIP LOCKED`.
- **Choice and reason:** Chose **`READ COMMITTED`**. We do not need repeatable range reads inside a single-pair dispatch transaction; we need fresh visibility of committed assignments and minimal lock contention.
- **AI input:** AI verified `SET TRANSACTION ISOLATION LEVEL READ COMMITTED` in `sp_dispatch_next_incident()` and ensured Spring JDBC invokes the procedure with `autocommit=true` (no outer `@Transactional`) so MySQL does not reject the isolation-level change with Error `1568`.
- **Owner:** TBD – team member

---

### Decision #3 — 2026-12-06
- **Decision:** Use MySQL 8 `ST_Distance_Sphere` on `POINT SRID 4326` columns instead of a manual Haversine SQL expression on `DOUBLE` latitude/longitude columns.
- **Context:** Nearest-operator selection requires accurate great-circle distance in meters across Alexandria's ~2 km × 2 km area (and larger test cities) with spatial indexing support.
- **Options considered:**
  1. *`ST_Distance_Sphere(POINT SRID 4326)` (MySQL built-in):* Native C++ implementation in MySQL 8, supports `SPATIAL INDEX` (R-tree) for future bounding-box pre-filtering, matches existing schema columns. Requires careful `POINT(latitude longitude)` axis ordering for `SRID 4326`.
  2. *Manual Haversine SQL formula on `(lat, lng)` `DOUBLE` columns:* Familiar trig formula, no axis-order ambiguity, but cannot leverage MySQL R-tree spatial indexes and requires schema changes away from existing `POINT` columns.
- **Choice and reason:** Chose **`ST_Distance_Sphere` on `POINT SRID 4326`**. It aligns with the existing schema and spatial indexes, runs natively inside MySQL, and prepares us for bounding-box spatial optimization in Phase 2 load tests.
- **AI input:** AI kept `ST_Distance_Sphere`, enforced MySQL 8 SRID 4326 `POINT(latitude longitude)` formatting in a single tested helper (`IncidentRepository.toWktPoint`), and used `ST_Latitude()`/`ST_Longitude()` when reading coordinates back in JDBC.
- **Owner:** TBD – team member

---

### Decision #4 — 2026-12-06
- **Decision:** Use Spring `JdbcTemplate` / `NamedParameterJdbcTemplate` + `CallableStatement` over HikariCP instead of plain `java.sql` boilerplate or JPA/Hibernate.
- **Context:** Project hard rules forbid JPA, Hibernate, Spring Data, and ORM-generated schemas, while requiring clean maintainable Java 17+ backend code with parameterized queries.
- **Options considered:**
  1. *Spring `JdbcTemplate` / `NamedParameterJdbcTemplate` + `CallableStatement` (`spring-boot-starter-jdbc`):* 100% raw handwritten SQL, automatic connection/statement/ResultSet closing, clean named parameters (`:lat`, `:status`), Spring `DataAccessException` translation, built-in HikariCP integration, zero ORM.
  2. *Raw `java.sql.Connection` / `PreparedStatement` everywhere:* Maximum explicitness, but verbose boilerplate (`try-with-resources`, positional `?` indices, manual transaction wiring) prone to index-mismatch bugs.
  3. *JPA / Hibernate:* Violates project rules and hides SQL/locking semantics.
- **Choice and reason:** Chose **Spring JDBC (`NamedParameterJdbcTemplate` + `CallableStatement`)**. It guarantees 100% handwritten parameterized SQL while eliminating resource-leak boilerplate and integrating cleanly with HikariCP.
- **AI input:** AI scaffolded `build.gradle.kts` with `spring-boot-starter-jdbc` only (verified zero JPA/Hibernate artifacts in dependency tree) and used `CallableStatement` inside `ConnectionCallback` specifically for `{CALL sp_dispatch_next_incident()}`.
- **Owner:** TBD – team member

---

### Decision #5 — 2026-12-06
- **Decision:** Use stateless HS256 JWT Bearer authentication with BCrypt password hashing instead of stateful HTTP sessions.
- **Context:** The backend serves a mobile app (Phase 2), an admin web dashboard, Postman/Swagger clients, and 500–1,000 concurrent load-test operator clients across multiple machines.
- **Options considered:**
  1. *Stateless JWT (`Authorization: Bearer <token>`):* Zero DB lookup per request for auth, works cleanly with mobile apps, WebSockets, Postman scripts, and multi-machine load tests. Harder to revoke individual tokens before expiry without a denylist.
  2. *Server-side HTTP sessions (cookie + DB/Redis store):* Easy server-side logout/revocation, but adds extra DB reads/writes on every 2–3s GPS location ping and complicates mobile/WebSocket clients.
- **Choice and reason:** Chose **Stateless JWT + BCrypt**. Avoiding a session lookup on every high-frequency `/api/operators/location` request directly protects MySQL throughput during Phase 2 load testing.
- **AI input:** AI implemented `JwtService`, `JwtAuthenticationFilter`, and role rules in `SecurityConfig`, explicitly blocking `ADMIN` registration on `/api/auth/signup` and seeding a known BCrypt hash (`Admin@1234`) in `sql/05_fixes.sql` for seeded admin login.
- **Owner:** TBD – team member

---

### Decision #6 — 2026-12-06
- **Decision:** Compute effective priority via index-backed `virtual_created_at` (Option A) for dispatch ordering, while projecting live `effective_priority` in SQL from `created_at` on API read endpoints.
- **Context:** Priority must grow continuously with wait time (`severity_weight[severity] + minutes_waiting * aging_rate`), never go stale, and remain fast under thousands of queued incidents.
- **Options considered:**
  1. *Index-backed `virtual_created_at` (`created_at - (weight / aging_rate) * 60s`) + live SQL projection on reads (Option A):* Mathematically identical ranking to live `effective_priority` (linear aging shifts all rows equally as time advances), enables an $O(\log N)$ index scan on `(status, virtual_created_at ASC)` with zero filesort. Changing weights/aging rate requires keeping `dispatch-config.yml` and `before_incident_insert` aligned.
  2. *Dynamic `ORDER BY CASE severity ... + TIMESTAMPDIFF(...) * rate DESC` on every dispatch (Option B):* Reads weights dynamically per call, but prevents index ordering and forces a full scan + filesort over all `PENDING` rows on every dispatch.
  3. *Stored static `priority` column updated by cron job:* Goes stale between cron ticks and creates heavy write contention on `incident`.
- **Choice and reason:** Chose **Option A** (confirmed by team). It never goes stale because `virtual_created_at` mathematically encodes continuous linear aging while preserving $O(\log N)$ indexed dispatch selection.
- **AI input:** AI presented Options A and B during Step 0 discovery; the team selected Option A, and AI aligned `dispatch-config.yml` (`weights: 10/20/30/40/50`, `aging-rate: 15.0/min`) with the `before_incident_insert` trigger and added live SQL `effective_priority` computation to read queries.
- **Owner:** TBD – team member

---

### Decision #7 — 2026-12-06
- **Decision:** Enforce single-active-assignment uniqueness via nullable `UNIQUE(active_operator_id)` and `UNIQUE(active_incident_id)` columns cleared to `NULL` on resolution.
- **Context:** MySQL 8 does not support PostgreSQL-style partial unique indexes (`CREATE UNIQUE INDEX ... WHERE resolved_at IS NULL`), yet the database itself must make double active assignments impossible while keeping resolved assignment history.
- **Options considered:**
  1. *Nullable `active_operator_id UNIQUE` and `active_incident_id UNIQUE` columns (cleared to `NULL` on `RESOLVED` by trigger):* Works natively in MySQL 8 (multiple `NULL`s are permitted in a `UNIQUE` key, duplicate non-`NULL`s throw Error `1062`), doubles as an $O(1)$ lookup index for active missions.
  2. *Separate `active_assignments` table + `assignment_history` archive table:* Also enforces uniqueness cleanly, but requires moving rows across tables on resolve and complicates reporting joins.
  3. *Application-only locking (`synchronized` / Redis lock):* Fails project hard rules and breaks under direct SQL access or multiple backend instances.
- **Choice and reason:** Chose **Option 1 (nullable `UNIQUE` active columns)**. It enforces the invariant strictly inside InnoDB with a single table and zero row migration on resolve.
- **AI input:** AI verified the existing schema already implements this pattern properly, kept it untouched, and wrote `sql/constraint_violation_demo.sql` to prove MySQL directly raises Error `1062` on duplicate active inserts.
- **Owner:** TBD – team member

---

### Decision #8 — 2026-12-06
- **Decision:** Retry MySQL deadlocks (`1213`) and lock-wait timeouts (`1205`) in `AssignmentService` with bounded exponential backoff + random jitter (`maxAttempts = 5`, `20 ms – 150 ms`).
- **Context:** Even with `READ COMMITTED` and `SKIP LOCKED`, extreme bursts of simultaneous writes (50–1,000 threads) can still trigger occasional InnoDB lock contention or deadlocks on secondary indexes.
- **Options considered:**
  1. *Bounded exponential backoff with random jitter:* Automatically recovers from transient contention without thundering-herd retry collisions, while failing fast if the database is genuinely overloaded.
  2. *No retry (fail immediately with HTTP 409/500):* Leaks transient database lock errors to citizens/operators and leaves matchable incidents unassigned under spikes.
  3. *Unbounded retry loop with fixed delay:* Risks thread exhaustion and synchronized retry storms during stress tests.
- **Choice and reason:** Chose **Option 1 (bounded jittered exponential backoff)** configured in `dispatch-config.yml`.
- **AI input:** AI implemented the retry loop in `AssignmentService.assignNext()` inspecting the root `SQLException` error code (`1213`/`1205`) and added a unit test verifying retry recovery and post-commit `AssignmentListener` delivery.
- **Owner:** TBD – team member

---

### Decision #9 — 2026-12-06
- **Decision:** Keep the dispatch transaction inside MySQL's `sp_dispatch_next_incident()` stored procedure and invoke it via `CallableStatement` instead of duplicating the logic in Java.
- **Context:** The repository already contained a tested stored procedure with `READ COMMITTED`, `FOR UPDATE SKIP LOCKED`, and failure audit logging, but it returned no result set to callers.
- **Options considered:**
  1. *Reuse `sp_dispatch_next_incident()` via `CallableStatement` and add a lightweight return `SELECT` in `sql/05_fixes.sql`:* Single source of truth for both SQL concurrency tools and the Java API, single network round-trip per assignment attempt, zero duplicated locking logic.
  2. *Reimplement the entire transaction in Java `TransactionTemplate`:* Easier to step through in a Java debugger, but duplicates logic, incurs multiple DB round-trips while holding row locks (increasing lock duration under load), and drifts from the existing SQL scripts.
- **Choice and reason:** Chose **Option 1 (reuse & return result row via `sql/05_fixes.sql`)**. Holding InnoDB row locks inside a single DB round-trip minimizes lock duration during high-concurrency bursts.
- **AI input:** AI caught two subtle integration requirements: (1) capturing `LAST_INSERT_ID()` *before* inserting into `incident_assignment_log` so `assignment_id` isn't overwritten by `log_id`, and (2) calling the procedure outside Spring `@Transactional` so `SET TRANSACTION ISOLATION LEVEL` succeeds cleanly.
- **Owner:** TBD – team member

---

### Decision #10 — 2026-12-06
- **Decision:** Handle `POST /api/operators/location` with a single parameterized `INSERT ... ON DUPLICATE KEY UPDATE` and zero extra reads.
- **Context:** Operators transmit GPS coordinates every 2–3 seconds (200–400 writes/sec in Stress/Spike tests). Newly signed-up operators do not yet have a row in `operator_location`.
- **Options considered:**
  1. *Single `INSERT INTO operator_location ... ON DUPLICATE KEY UPDATE`:* Handles both first-time insert and subsequent updates atomically in one primary-key round-trip with zero extra `SELECT` queries.
  2. *`SELECT` to check existence, then `INSERT` or `UPDATE`:* Doubles database round-trips under peak load and introduces a race condition on first ping.
  3. *`UPDATE` only (pre-seeding a dummy `(0, 0)` point on signup):* Pollutes spatial data with fake `(0, 0)` Gulf-of-Guinea coordinates that distort distance queries if an operator goes on duty before sending real GPS.
- **Choice and reason:** Chose **Option 1 (single UPSERT)**. One cheap statement per ping, no fake coordinates, and safe on first location report.
- **AI input:** AI proposed the single UPSERT pattern in `OperatorRepository.upsertLocation` and kept `/api/operators/location` decoupled from assignment triggers so GPS pings never contend on dispatch locks.
- **Owner:** TBD – team member
