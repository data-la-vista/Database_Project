plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Override at build/run time without editing source files:
//   sh gradlew installDebug -PAPI_BASE_URL=http://192.168.1.42:8080 \
//                           -PWS_URL=ws://192.168.1.42:8080/ws \
//                           -PUSE_MOCK_WS=false \
//                           -PUSE_STANDARD_OSM=true
fun prop(name: String, default: String): String =
    (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: default

fun String.asBuildConfigString(): String =
    "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val apiBaseUrl = prop("API_BASE_URL", "http://10.0.2.2:8080")
val wsUrlOverride = prop("WS_URL", "")
val useMockWs = prop("USE_MOCK_WS", "false").toBoolean()
val useStandardOsm = prop("USE_STANDARD_OSM", "true").toBoolean()

android {
    namespace = "com.example.dispatch_mobile"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.dispatch_mobile"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("String", "API_BASE_URL", apiBaseUrl.asBuildConfigString())
        buildConfigField("String", "WS_URL", wsUrlOverride.asBuildConfigString())
        buildConfigField("boolean", "USE_MOCK_WS", useMockWs.toString())
        buildConfigField("boolean", "USE_STANDARD_OSM", useStandardOsm.toString())
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Debug keys for local release testing, matching the original setup.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.01.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Networking & WebSockets (REST + WS + OSRM street routing)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Free OpenStreetMap rendering (osmdroid)
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    // Debugging
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Unit tests
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250107")
}
