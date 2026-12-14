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
        versionName = "2.0.$buildNumber"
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
