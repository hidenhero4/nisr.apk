plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val startUrl: String = (project.findProperty("startUrl") as String?)
    ?: System.getenv("NISR_START_URL")
    ?: "https://nisr.duckdns.org/app/home"

val appVersionName: String = (project.findProperty("versionName") as String?)
    ?: System.getenv("NISR_VERSION_NAME")
    ?: "2.0.0"

val appVersionCode: Int = ((project.findProperty("versionCode") as String?)
    ?: System.getenv("NISR_VERSION_CODE")
    ?: "20").toIntOrNull() ?: 20

android {
    namespace = "com.nisr.pos"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.nisr.pos"
        minSdk = 24
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName

        val escapedUrl = startUrl.replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "START_URL", "\"$escapedUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    val ksPath = (project.findProperty("KEYSTORE_FILE") as String?) ?: System.getenv("KEYSTORE_FILE")
    val ksPass = (project.findProperty("KEYSTORE_PASSWORD") as String?) ?: System.getenv("KEYSTORE_PASSWORD")
    val ksAlias = (project.findProperty("KEY_ALIAS") as String?) ?: System.getenv("KEY_ALIAS")
    val ksKeyPass = (project.findProperty("KEY_PASSWORD") as String?) ?: System.getenv("KEY_PASSWORD")
    val hasReleaseSigning = !ksPath.isNullOrBlank() && file(ksPath).exists() &&
        !ksPass.isNullOrBlank() && !ksAlias.isNullOrBlank() && !ksKeyPass.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.webkit:webkit:1.11.0")
}
