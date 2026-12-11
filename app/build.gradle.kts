plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNr = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "de.momanufaktur.modisplaycolor"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.momanufaktur.modisplaycolor"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNr
        versionName = "1.0.$buildNr"
    }

    // Fester Schlüssel im Repo, damit Updates über alte Versionen installiert werden können.
    // Für den Play Store später einen eigenen Upload-Schlüssel (GitHub Secret) verwenden.
    signingConfigs {
        create("mofilter") {
            storeFile = rootProject.file("signing/mofilter.jks")
            storePassword = "mofilter"
            keyAlias = "mofilter"
            keyPassword = "mofilter"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("mofilter")
        }
        debug {
            signingConfig = signingConfigs.getByName("mofilter")
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
