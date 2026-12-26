plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.marcosbox.boxmisura"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.marcosbox.boxmisura"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.2.1"
    }

    // Firma della release: chiave nei segreti di GitHub (vedi .github/workflows/release.yml).
    signingConfigs {
        create("release") {
            val ks = System.getenv("ANDROID_KEYSTORE_FILE")
            if (!ks.isNullOrBlank()) {
                storeFile = file(ks)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    // «play» è la versione per il Google Play Store, senza il link per le donazioni.
    flavorDimensions += "negozio"
    productFlavors {
        create("github") { dimension = "negozio"; isDefault = true; buildConfigField("boolean", "DONATE", "true") }
        create("play") { dimension = "negozio"; buildConfigField("boolean", "DONATE", "false") }
    }
    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            vcsInfo.include = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("ANDROID_KEYSTORE_FILE").isNullOrBlank()) signingConfigs.getByName("debug") else signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // Nessuna libreria: l'interfaccia usa le viste di Android.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
