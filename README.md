# Rapid Response Dispatch System — Part A (Phase 1)

Alexandria University — Faculty of Engineering — Database Systems Project.

This repository contains the **MySQL 8 database layer** (schema, triggers, stored procedure, seed data, and concurrency checks) and the **Phase 1 Spring Boot (raw JDBC + HikariCP) REST backend**.

> **Zero ORM:** Uses `spring-boot-starter-jdbc` (`JdbcTemplate`, `NamedParameterJdbcTemplate`, `CallableStatement`, HikariCP) exclusively. There is **no JPA, Hibernate ORM, or Spring Data** anywhere in the project.

---

## 1. Prerequisites
- **Java 21+** (compiled with `--release 21`, tested on JDK 21+ / Gradle 9.8.0 wrapper included)
- **MySQL 8.0+** (InnoDB, spatial functions `ST_PointFromText` / `ST_Distance_Sphere` with `SRID 4326`)
- **Python 3.10+** with `requests` (`pip install requests`) for the HTTP concurrency proof (`pymysql` is optional — the script falls back to the `mysql` CLI automatically)
- **Postman** (optional, for importing the provided collection)

---

## 2. Database Setup (Run SQL Files in Exact Order)

Execute the SQL scripts against MySQL 8 in this exact order:

```powershell
$MYSQL = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
$env:MYSQL_PWD = "YOUR_MYSQL_PASSWORD"

Get-Content Rapid_Dispatch_System_creation_schema.sql -Raw | & $MYSQL -u root
Get-Content "DB_Triggers_&_Procedures\Integrity_Validation_Triggers.sql" -Raw | & $MYSQL -u root
Get-Content rapid_dispatch_seed-v2.sql -Raw | & $MYSQL -u root
Get-Content sql\05_fixes.sql -Raw | & $MYSQL -u root
```

> **Note on `DB_Triggers_&_Procedures/Dispatch_Next_Incident_Procedure.sql`:** The original procedure file contains `---` / `----` comments (missing a space after `--`), which MySQL Workbench strips automatically but `mysql` CLI rejects with `ERROR 1064`. `sql/05_fixes.sql` recreates `sp_dispatch_next_incident()` cleanly with valid MySQL comment syntax and return values without modifying any original SQL file.

### Seeded Accounts Ready After `sql/05_fixes.sql`
| Role | Email | Password |
|---|---|---|
| `ADMIN` (ids 1–20) | `zaid.brown.1@dispatch.cascadia.gov` | `Admin@1234` |
| `OPERATOR` (id 21) | `lily.morgan.21@ops.cascadia.gov` | `Admin@1234` |
| `CITIZEN` (id 1021) | `ananya.young.1021@gmail.com` | `Admin@1234` |

*(You can also register new `CITIZEN` and `OPERATOR` accounts via `POST /api/auth/signup`; `ADMIN` registration via signup is always rejected with HTTP `403`.)*

---

## 3. Configuration & Environment Variables

Database and pool settings live in `src/main/resources/application.yml`; priority weights, aging rate, max assignment batch size, deadlock retry policy, and JWT settings live in **`src/main/resources/dispatch-config.yml`**.

| Environment Variable | Default | Description |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/Rapid_Dispatch_System?...` | MySQL JDBC URL |
| `DB_USER` | `root` | MySQL username |
| `DB_PASSWORD` | *(empty)* | MySQL password |
| `DB_POOL_SIZE` | `50` | HikariCP maximum pool size |
| `SERVER_PORT` | `8080` | HTTP server port |
| `JWT_SECRET` | *(dev default in `dispatch-config.yml`)* | HS256 signing secret (min 32 bytes) |
| `JWT_EXPIRATION_MS` | `86400000` (24h) | JWT expiration in milliseconds |
| `DISPATCH_MAX_BATCH_SIZE` | `50` | Max assignments drained per trigger call |

---

## 4. Build & Run the Server

### Run tests & build JAR
```powershell
.\gradlew.bat --no-daemon build
```

### Start the Spring Boot server (PowerShell)
```powershell
$env:DB_USER="root"
$env:DB_PASSWORD="YOUR_MYSQL_PASSWORD"
$env:DB_POOL_SIZE="50"
.\gradlew.bat --no-daemon bootRun
```
Or run the built fat JAR:
```powershell
java -jar build\libs\database_project-1.0.0.jar
```

### Swagger / OpenAPI Docs
Once the server is running:
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`

---

## 5. REST API Overview

| Role | Method & Path | Description |
|---|---|---|
| Public | `POST /api/auth/signup` | Register `CITIZEN` or `OPERATOR` (`ADMIN` forbidden → `403`) |
| Public | `POST /api/auth/login` | Authenticate any role → returns Bearer JWT (`userId`, `role`) |
| `CITIZEN` | `POST /api/incidents` | Report incident (`latitude`, `longitude`, `severity` 1–5, `description`) & trigger dispatch |
| `CITIZEN` / `ADMIN` | `GET /api/incidents/{id}` | View incident status & assigned operator (owner or admin only) |
| `CITIZEN` | `GET /api/incidents/mine` | List incidents reported by logged-in citizen |
| `OPERATOR` | `POST /api/operators/duty/on` | Go on duty (`AVAILABLE`), optional initial `{latitude, longitude}`, trigger dispatch |
| `OPERATOR` | `POST /api/operators/duty/off` | Go off duty (`OFF_DUTY`); blocked by DB trigger (`409`) if on an active mission |
| `OPERATOR` | `POST /api/operators/location` | High-frequency GPS update (single cheap parameterized UPSERT, zero extra reads) |
| `OPERATOR` | `GET /api/operators/me/assignment` | Fetch current active assignment & incident details |
| `OPERATOR` | `POST /api/assignments/{id}/arrive` | Transition active mission `ASSIGNED → ARRIVED` |
| `OPERATOR` | `POST /api/assignments/{id}/resolve` | Transition `ARRIVED → RESOLVED`, free operator via trigger, dispatch next waiting incident |
| `ADMIN` | `GET /api/admin/incidents` | All incidents with live `effectivePriority` and assignment state |
| `ADMIN` | `GET /api/admin/operators` | All operators with status, last GPS coordinates, and active mission |
| `ADMIN` | `GET /api/admin/stats` | Phase 1 summary stats (counts by status + average wait times) |
| `ADMIN` | `POST /api/admin/assign/run` | Trigger a single atomic assignment (`?drain=true` for guarded batch) |

---

## 6. Importing the Postman Collection

1. Open Postman → **Import** both files from `postman/`:
   - `postman/dispatch.postman_collection.json`
   - `postman/dispatch.postman_environment.json`
2. Select the **`Rapid Dispatch Local`** environment in the top-right dropdown.
3. Run requests in folder order (`1. Auth` → `2. Operator` → `3. Citizen` → `4. Admin`). Test scripts automatically capture `adminToken`, `citizenToken`, `operatorToken`, `incidentId`, and `assignmentId`.

---

## 7. Running the Concurrency Proof & DB Constraint Demo

### HTTP Concurrency Proof (100 Simultaneous Threads via Barrier)
With MySQL and the Spring Boot server running:
```powershell
python tests\concurrency\concurrency_proof.py `
  --base-url http://localhost:8080 `
  --db-user root `
  --db-password YOUR_MYSQL_PASSWORD `
  --threads 100 `
  --operators 20 `
  --incidents 120 `
  --mode mixed `
  --output tests\concurrency\results.txt
```
See `tests/concurrency/README.md` for all options, and `sql/concurrency_check.sql` for the standalone zero-double-assignment SQL verification queries.

### Direct Database Constraint Enforcement Demo
Proves MySQL itself blocks duplicate active assignments (`ERROR 1062`) and illegal status transitions (`ERROR 1644`) even outside Java:
```powershell
mysql -u root -p --force < sql\constraint_violation_demo.sql
```

---

## 8. Documentation
- **Backend Design Notes (draft for 2–3 page Phase 1 report):** `docs/design-notes-backend.md`
- **Backend Decision Log (10 entries):** `docs/decision-log-backend.md`
- **Concurrency Proof Guide & Results:** `tests/concurrency/README.md`, `tests/concurrency/results.txt`
