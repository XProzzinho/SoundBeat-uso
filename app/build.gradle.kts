plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.geanalves.soundbeatchaves"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.geanalves.soundbeatchaves"
        minSdk = 24
        targetSdk = 34
        // o GitHub Actions passa o número do build: cada build novo é uma versão maior
        val build = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "1.$build"

        // o mesmo projeto Firebase do SoundBeat (Secrets do repositório no GitHub)
        fun cfg(nome: String) = ((project.findProperty(nome) as String?) ?: System.getenv(nome) ?: "").trim()
        buildConfigField("String", "FIREBASE_API_KEY", "\"${cfg("FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${cfg("FIREBASE_PROJECT_ID")}\"")
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        create("geanplay") {
            storeFile = file("release.jks")
            storePassword = "geanplay"
            keyAlias = "geanplay"
            keyPassword = "geanplay"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("geanplay")
        }
        debug {
            signingConfig = signingConfigs.getByName("geanplay")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    // QR Code do anúncio com o link do app
    implementation("com.google.zxing:core:3.5.3")
}
