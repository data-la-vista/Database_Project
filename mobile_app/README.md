# Alexandria Dispatch — Mobile App (`mobile_app/`)

Unified Flutter app (**Citizen + Operator**) built for Phase 2 of the **Smart Emergency Dispatch Optimization System**, implementing **Penpot `Prototype` → Direction C (Matte Obsidian)** with `flutter_map` (OpenStreetMap / CartoDB Dark Matter tiles).

> **Note:** Student 3's **Core Setup + Shared API/WS Client + Auth/Role Routing + Citizen Mobile Screens** are implemented here. Student 4 builds the Operator screens directly inside `lib/screens/operator/` using the shared services below.

---

## 1. Quick Start

> Android-only app. Run `flutter create --platforms=android .` inside `mobile_app/` once if Android Gradle scaffolding (`android/build.gradle`, `android/app/build.gradle`, etc.) hasn't been generated yet. Make sure `android/app/src/main/AndroidManifest.xml` keeps the included `INTERNET`, location, and cleartext LAN HTTP permissions.

```bash
cd mobile_app
flutter pub get
```

### Run against your backend (switch LAN IP without editing code)

```bash
# Android Emulator (localhost -> 10.0.2.2)
flutter run

# Real Phone on same Wi-Fi (replace with your laptop's LAN IP)
flutter run \
  --dart-define=API_BASE_URL=http://192.168.1.42:8080 \
  --dart-define=WS_URL=ws://192.168.1.42:8080/ws

# Optional: switch from CartoDB Dark Matter tiles to standard OSM tiles
flutter run --dart-define=USE_STANDARD_OSM=true
```

### Test Accounts (from `README.md` / `sql/05_fixes.sql`)
| Role | Email | Password |
|---|---|---|
| `CITIZEN` | `ananya.young.1021@gmail.com` | `Admin@1234` |
| `OPERATOR` | `lily.morgan.21@ops.cascadia.gov` | `Admin@1234` |

*(Admin accounts are web-only — mobile login shows a clear web-only notice.)*

---

## 2. Folder Structure

```text
mobile_app/lib/
├── config/app_config.dart          # API/WS URLs, dart-define flags, Alexandria center, tile URL
├── theme/obsidian_theme.dart       # Exact Penpot Direction C colors, spacing, radii & typography
├── utils/formatters.dart           # Coords, MM:SS timers, codes (#1042, OP-21), initials
├── models/
│   ├── auth_models.dart            # UserRole, UserSummary, AuthSession, Login/Signup payloads
│   ├── incident_models.dart        # IncidentStatus, IncidentRecord, AssignedOperatorSummary
│   ├── operator_models.dart        # Ready-to-use DTOs for Student 4
│   └── ws_event.dart               # Parsed WS events (wrapped & flat JSON)
├── services/
│   ├── token_storage.dart          # flutter_secure_storage JWT + role persistence
│   ├── api_client.dart             # Single Dio client (Bearer JWT + global 401 redirect)
│   ├── ws_client.dart              # Single WebSocket client (auto-reconnect + onEvent stream)
│   ├── auth_service.dart           # Login/Signup/Restore/Logout + sessionNotifier
│   ├── incident_service.dart       # POST /api/incidents, GET /mine, GET /{id}
│   ├── operator_service.dart       # Ready-to-use endpoints for Student 4
│   ├── location_service.dart       # Runtime GPS permission + denied/retry handling
│   └── app_services.dart           # Shared service container
├── widgets/
│   ├── obsidian_widgets.dart       # Primary/Emergency/Secondary buttons, SeverityPicker, Stepper, Toast
│   └── map_markers.dart            # Thermal Incident dots, Cool Operator chevrons, cased route layer
├── screens/
│   ├── auth/auth_screen.dart       # Penpot 07: Auth / Mobile / Login & Signup
│   ├── citizen/
│   │   ├── report_emergency_screen.dart   # Penpot 07: Report / Emergency
│   │   ├── live_tracker_screen.dart       # Penpot 07: Tracker / Live Mission (WS + REST polling fallback)
│   │   └── my_reports_screen.dart         # Penpot 07: History / My Reports
│   └── operator/
│       └── operator_placeholder_screen.dart # Handoff entry screen for Student 4
└── main.dart                       # Role-based router (CITIZEN / OPERATOR / ADMIN notice)
```

---

## 3. WebSocket Contract (for Student 1 & Student 4)

- **URL:** `ws://<HOST>:<PORT>/ws?token=<JWT>` (configurable via `--dart-define=WS_URL=...`)
- **Supported Event Names:** `incident_assigned`, `incident_updated`, `operator_location`, `assignment_cleared`
- **Accepted Shapes:** Either wrapped (`{"type": "...", "data": {...}}`) or flat (`{"type": "...", "incidentId": 1042, ...}`).
- **Fallback:** While WS is disconnected, `LiveTrackerScreen` automatically polls `GET /api/incidents/{id}` every 4 seconds (`SYNC` amber indicator vs `LIVE` sage indicator).

---

## 4. Handoff Notes for Student 4

Replace `OperatorPlaceholderScreen` in `lib/main.dart` with your Penpot **page 05 (`05 — Operator Mobile`)** screens:
- `Operator / Standby / On Duty`
- `Operator / Incident / En Route`
- `Operator / Incident / On Scene`
- `Operator / Incident / Chain-Dispatch Handoff`

Everything you need is already injected via `AppServices`:
- `services.operatorService` (`goOnDuty`, `goOffDuty`, `updateLocation`, `getMyAssignment`, `markArrived`, `markResolved`)
- `services.wsClient.onEvent`
- `services.locationService`
- `lib/widgets/map_markers.dart` (`IncidentPinMarker`, `OperatorChevronMarker`, `buildCasedRouteLayer`)
