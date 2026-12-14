plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Numero di build assegnato da GitHub Actions (1 in locale).
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "it.stebar.fisiocircuito"
    compileSdk = 36

    defaultConfig {
        applicationId = "it.stebar.fisiocircuito"
        minSdk = 34
        targetSdk = 36
        versionCode = buildNumber
        versionName = "2.1.$buildNumber"
        // Il Motorola G35 è a 64 bit: niente librerie per gli altri processori (app più leggera).
        ndk { abiFilters += "arm64-v8a" }
    }

    // Chiave di firma tenuta nel repository (scelta di Stefano: app personale, niente segreti da gestire).
    signingConfigs {
        create("release") {
            storeFile = rootProject.file("firma/fisiocircuito.p12")
            storePassword = rootProject.file("firma/password.txt").readText().trim()
            keyAlias = "fisiocircuito"
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Riconoscimento vocale senza internet (comandi a voce).
    implementation("com.alphacephei:vosk-android:0.3.75")
}
