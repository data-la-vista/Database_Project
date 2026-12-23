# Alexandria Dispatch: Mobile App (`mobile_app/`)

Android app written in Kotlin, for citizens and operators. Maps use `osmdroid` (OpenStreetMap).

## 1. Prerequisites

- Java 21+
- MySQL 8.0+
- Android SDK (installed with Android Studio)
- An Android phone or emulator

## 2. Database setup (first time only)

Run from the **project root**, in this order. The seed file empties the tables, so running it again resets all data.

```bash
mysql -u root -p < Rapid_Dispatch_System_creation_schema.sql
mysql -u root -p < "DB_Triggers_&_Procedures/Integrity_Validation_Triggers.sql"
mysql -u root -p < rapid_dispatch_seed-v2.sql
mysql -u root -p < sql/05_fixes.sql    # must be last
```

## 3. Run the server

From the **project root**, in its own terminal:

```bash
export DB_URL='jdbc:mysql://localhost:3306/Rapid_Dispatch_System?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Africa/Cairo'
DB_USER=root DB_PASSWORD='YOUR_MYSQL_PASSWORD' sh gradlew bootRun
```

Wait for `Started DispatchApplication` and leave the terminal open.
Swagger UI: http://localhost:8080/swagger-ui.html

## 4. Run the app (macOS)

In a second terminal:

```bash
cd mobile_app
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$PATH:$ANDROID_HOME/platform-tools"
adb devices    # your device must show as "device"
```

### Real phone

1. Enable **Developer options** (tap Build number 7 times), then turn on **USB debugging**.
2. Connect with a USB data cable and accept **Allow USB debugging**.
3. On Xiaomi/POCO, also enable **Install via USB**.
4. Put the phone and laptop on the **same Wi-Fi**.

```bash
IP=$(ipconfig getifaddr en0); echo $IP
sh gradlew installDebug -PAPI_BASE_URL=http://$IP:8080 -PWS_URL=ws://$IP:8080/ws
adb shell am start -n com.example.dispatch_mobile/.MainActivity
```

You can unplug after installing. If the laptop's IP changes, run these again.

### Emulator

Start one from Android Studio's Device Manager, then:

```bash
sh gradlew installDebug
adb shell am start -n com.example.dispatch_mobile/.MainActivity
```

### Share an APK (no cable)

```bash
sh gradlew assembleDebug -PAPI_BASE_URL=http://$IP:8080 -PWS_URL=ws://$IP:8080/ws
```

The file is `app/build/outputs/apk/debug/app-debug.apk`. It only works with the server at that IP.

## 5. Test accounts

Password for all: `Admin@1234`

| Role | Email |
|---|---|
| Citizen | `ananya.young.1021@gmail.com` |
| Operator | `lily.morgan.21@ops.cascadia.gov` |

Admin accounts can't use the mobile app.

## 6. Build options

| Flag | Purpose |
|---|---|
| `-PAPI_BASE_URL` | REST API address |
| `-PWS_URL` | WebSocket address |
| `-PUSE_STANDARD_OSM=true` | Standard map tiles instead of dark ones |

Unit tests: `sh gradlew testDebugUnitTest`

## 7. Live updates

The app uses the WebSocket at `/ws` (**LIVE** badge). If it disconnects, the tracker polls every 4 seconds (**SYNC** badge).

## 8. Troubleshooting

| Problem | Fix |
|---|---|
| `No connected devices` | Check `adb devices`; try `adb kill-server`, another cable or File transfer mode |
| `INSTALL_FAILED_USER_RESTRICTED` | Enable **Install via USB** and accept the phone prompt |
| App can't reach the server | Open `http://<laptop-IP>:8080/swagger-ui.html` in the phone's browser |
| Wi-Fi blocks the connection | Run `adb reverse tcp:8080 tcp:8080` and build with `localhost` instead of the IP |
| Port 8080 is busy | Start the server with `SERVER_PORT=8081` and use 8081 in the app URLs |
 