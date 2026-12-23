# Rapid Response Dispatch System

Alexandria University, Faculty of Engineering, Database Systems Project.

Citizens report emergencies from a mobile app. The server assigns the best available operator automatically, and the database guarantees that no operator or incident is ever double-assigned.

| Part | Folder | Stack |
|---|---|---|
| Database | root `*.sql`, `sql/`, `DB_Triggers_&_Procedures/` | MySQL 8 (schema, triggers, stored procedure, seed) |
| Backend | `src/` | Spring Boot 3, raw JDBC + HikariCP (no ORM), JWT |
| Mobile app | `mobile_app/` | Flutter, `flutter_map` (OpenStreetMap) |

## 1. Prerequisites

- Java 21+ (Gradle wrapper included)
- MySQL 8.0+
- Python 3.10+ with `requests` (only for the concurrency proof)
- Flutter SDK + Android SDK (for the mobile app); an Android phone with USB debugging, or an emulator

## 2. Database setup

Run the four files in this order. They create the database, so no manual `CREATE DATABASE` is needed. The seed file empties the tables first, so re-running it resets all data.

```bash
mysql -u root -p < Rapid_Dispatch_System_creation_schema.sql
mysql -u root -p < "DB_Triggers_&_Procedures/Integrity_Validation_Triggers.sql"
mysql -u root -p < rapid_dispatch_seed-v2.sql
mysql -u root -p < sql/05_fixes.sql
```

`sql/05_fixes.sql` must run last: it re-creates `sp_dispatch_next_incident()` with valid comment syntax (the original file fails in the `mysql` CLI with `ERROR 1064`).

Run these as separate commands in the normal terminal, not inside the `mysql>` prompt. If you want to run SQL by hand: `mysql -u root -p Rapid_Dispatch_System`.

**Seeded accounts** (all use the password `Admin@1234`):

| Role | Email |
|---|---|
| ADMIN | `zaid.brown.1@dispatch.cascadia.gov` |
| OPERATOR | `lily.morgan.21@ops.cascadia.gov` |
| CITIZEN | `ananya.young.1021@gmail.com` |

You can also register new citizens and operators with `POST /api/auth/signup`. Admin signup is rejected with `403`.

> Seed locations: the 1000 operators are placed in a ~2 km x 2 km area of Alexandria (lat 31.1911 to 31.2091, lon 29.9082 to 29.9292). The seeded incidents are still in the original Cascadia area, so for realistic dispatches report new incidents from the app or move the seeded ones into the same area.

## 3. Run the server

```bash
export DB_URL='jdbc:mysql://localhost:3306/Rapid_Dispatch_System?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Africa/Cairo'
DB_USER=root DB_PASSWORD='YOUR_MYSQL_PASSWORD' sh gradlew bootRun
```

Wait for `Started DispatchApplication`. Leave this terminal open.

- Use `sh gradlew ...` instead of `./gradlew ...`: the script can lose its execute permission when the project is zipped or copied (`zsh: permission denied: ./gradlew`). Alternatively run `chmod +x gradlew` once and then `./gradlew` works.
- `DB_URL` sets the database address and the time zone (`serverTimezone=Africa/Cairo`). Change it if your MySQL is elsewhere or uses another time zone.
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- If port 8080 is busy, add `SERVER_PORT=8081` before the command.
- Run tests: `sh gradlew test`

| Environment variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/Rapid_Dispatch_System?...` | JDBC URL (database address and time zone) |
| `DB_PASSWORD` | empty | MySQL password |
| `DB_USER` | `root` | MySQL user |
| `SERVER_PORT` | `8080` | HTTP port |
| `JWT_SECRET` | dev default | Token signing secret (change outside local development) |
| `DB_POOL_SIZE` | `50` | Connection pool size |

Priority weights, aging rate and retry settings are in `src/main/resources/dispatch-config.yml`.

<details>
<summary>Windows (PowerShell) equivalents</summary>

```powershell
$MYSQL = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
$env:MYSQL_PWD = "YOUR_MYSQL_PASSWORD"
Get-Content Rapid_Dispatch_System_creation_schema.sql -Raw | & $MYSQL -u root
Get-Content "DB_Triggers_&_Procedures\Integrity_Validation_Triggers.sql" -Raw | & $MYSQL -u root
Get-Content rapid_dispatch_seed-v2.sql -Raw | & $MYSQL -u root
Get-Content sql\05_fixes.sql -Raw | & $MYSQL -u root

$env:DB_PASSWORD = "YOUR_MYSQL_PASSWORD"
.\gradlew.bat bootRun
```
</details>

## 4. Run the mobile app (Flutter)

The phone and the laptop running the server must be on the same Wi-Fi network.

```bash
cd mobile_app
flutter pub get
flutter devices                       # find your device id

IP=$(ipconfig getifaddr en0)          # macOS Wi-Fi (Linux: hostname -I)
echo $IP                              # must print an address like 192.168.1.23

flutter run -d <device-id> \
  --dart-define=API_BASE_URL=http://$IP:8080 \
  --dart-define=WS_URL=ws://$IP:8080/ws
```

- **Android emulator:** run `flutter run` with no flags. The defaults point to `10.0.2.2:8080`, which is the host machine as seen from the emulator.
- **Chrome (web):** handy for quick UI checks without a phone. The server and Chrome run on the same laptop, so use `localhost`:
  ```bash
  flutter run -d chrome \
    --web-browser-flag "--disable-web-security" \
    --dart-define=API_BASE_URL=http://localhost:8080 \
    --dart-define=WS_URL=ws://localhost:8080/ws
  ```
  `--disable-web-security` turns off Chrome's cross-origin (CORS) check for this one development window, because the backend does not send CORS headers. Use it only for local development and never browse other sites in that window. `WS_URL` is set too, because its default (`10.0.2.2`) only works in the Android emulator.
- **The server address is fixed at build time.** If the laptop's IP changes, run the command again with the new `$IP`.
- **Hot reload:** press `r` in the terminal. Press `R` to restart and `q` to quit. The app stays installed on the phone after you unplug it.
- **Release build (smoother, no debug banner):**
  ```bash
  flutter build apk --release \
    --dart-define=API_BASE_URL=http://$IP:8080 \
    --dart-define=WS_URL=ws://$IP:8080/ws
  flutter install -d <device-id>
  ```

| `--dart-define` | Default | Purpose |
|---|---|---|
| `API_BASE_URL` | `http://10.0.2.2:8080` | REST API address |
| `WS_URL` | `ws://10.0.2.2:8080/ws` | WebSocket address (token added automatically) |
| `USE_MOCK_WS` | `false` | Skip the WebSocket and use REST polling only |
| `USE_STANDARD_OSM` | `false` | Use standard OpenStreetMap tiles instead of the dark theme |

Live updates use the WebSocket at `/ws` once the backend WebSocket layer is merged. Until then, the citizen tracker falls back to REST polling every 4 seconds. The badge on the tracker shows **LIVE** (WebSocket) or **SYNC** (polling).

**Troubleshooting**
- `INSTALL_FAILED_USER_RESTRICTED` on Xiaomi/POCO phones: enable **Install via USB** in Developer options and accept the prompt on the phone.
- The app can't reach the server: check that `echo $IP` was not empty, the server is running, and `http://$IP:8080/swagger-ui.html` opens in the phone's browser.

## 5. REST API

All endpoints except auth need `Authorization: Bearer <JWT>` from `POST /api/auth/login`.

| Role | Endpoint | Purpose |
|---|---|---|
| Public | `POST /api/auth/signup`, `POST /api/auth/login` | Register citizen/operator, log in |
| Citizen | `POST /api/incidents` | Report an incident (`latitude`, `longitude`, `severity` 1-5, `description`) |
| Citizen | `GET /api/incidents/mine`, `GET /api/incidents/{id}` | List own incidents, view status and assigned operator |
| Operator | `POST /api/operators/duty/on`, `/duty/off` | Go on or off duty |
| Operator | `POST /api/operators/location` | GPS update (every 2-3 s) |
| Operator | `GET /api/operators/me/assignment` | Current mission |
| Operator | `POST /api/assignments/{id}/arrive`, `/resolve` | Mark arrived, then resolved |
| Admin | `GET /api/admin/incidents`, `/operators`, `/stats` | Live overview and statistics |
| Admin | `POST /api/admin/assign/run` | Trigger one assignment (`?drain=true` for a batch) |

Import `postman/dispatch.postman_collection.json` and `postman/dispatch.postman_environment.json` into Postman and run the folders in order.

## 6. How double assignment is prevented

1. `incident_assignment` has `UNIQUE` columns `active_operator_id` and `active_incident_id`. They are set while a mission is active and set to `NULL` when it is resolved, so MySQL rejects a second active assignment for the same operator or incident.
2. `sp_dispatch_next_incident()` runs in a transaction and picks rows with `FOR UPDATE SKIP LOCKED`, so concurrent workers take different rows.
3. Triggers enforce the incident lifecycle (`PENDING → ASSIGNED → ARRIVED → RESOLVED`) and operator rules.
4. Priority: each incident gets `virtual_created_at = created_at − severity × 40 s`. Dispatch always takes the oldest virtual time, so higher severity goes first, and waiting incidents age upward.

**Prove it** (server and MySQL running):
```bash
python3 tests/concurrency/concurrency_proof.py \
  --base-url http://localhost:8080 \
  --db-user root --db-password YOUR_MYSQL_PASSWORD \
  --threads 100 --operators 20 --incidents 120 \
  --mode mixed --output tests/concurrency/results.txt
```
The report ends with PASS when there are zero double assignments. For the constraint demo: `mysql -u root -p --force < sql/constraint_violation_demo.sql`.

## 7. Documentation

- `docs/design-notes-backend.md`: backend design notes
- `docs/decision-log-backend.md`: decision log
- `tests/concurrency/README.md` and `results.txt`: concurrency proof guide and results
- `mobile_app/README.md`: mobile app notes