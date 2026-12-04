plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Bug-report ingest key: CI supplies it from the BUG_REPORT_KEY GitHub
// Actions secret; local builds may pass -PbugReportKey=... It is a
// write-only key for the report endpoint only — never commit a value here.
val bugReportKey: String =
    System.getenv("BUG_REPORT_KEY") ?: (project.findProperty("bugReportKey") as String? ?: "")
val bugReportKeyLiteral: String =
    "\"" + bugReportKey.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "app.avatarposer"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.avatarposer"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "0.2.0"
        buildConfigField("String", "BUG_REPORT_KEY", bugReportKeyLiteral)
    }

    buildFeatures {
        buildConfig = true
    }

    // Only use the shared debug keystore when it is actually present in
    // the checkout; otherwise fall back to the built-in debug signing.
    // (An unconditional debugConfig pointing at a missing debug.keystore
    // is what broke the Actions build on 2026-12-04.)
    val debugKeystore = file("${rootDir}/debug.keystore")
    if (debugKeystore.exists()) {
        signingConfigs {
            create("debugConfig") {
                storeFile = debugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug {
            if (debugKeystore.exists()) {
                signingConfig = signingConfigs.getByName("debugConfig")
            }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// No library dependencies: the shell is a plain Activity + WebView, and the
// poser itself is the bundled three.js page in src/main/assets/poser.html.
