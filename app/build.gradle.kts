plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.fixtok.tv"
    compileSdk = 34

    defaultConfig {
        // Distinct id so this build installs next to the original FixTok.
        applicationId = "com.fixtok.tv7"
        minSdk = 21
        targetSdk = 34
        versionCode = 8
        versionName = "7.1"
    }

    // Android TV boxes that run this app are 32-bit ARM only, so only that
    // ABI is packaged (and abiFilters must stay unset while splits are on).
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Debug key keeps sideloaded TV builds installable; there is no
            // signing key in CI and no secret material in this app.
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // No suffix: keep debug/release under the same applicationId
            // so WebView cookie/session storage stays consistent between
            // builds during development.
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/AL2.0",
            "META-INF/LGPL2.1",
            "META-INF/*.kotlin_module",
        )
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.webkit:webkit:1.10.0")

    testImplementation("junit:junit:4.13.2")
}
