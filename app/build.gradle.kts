plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val enableSpatialBom = (findProperty("pico.enableSpatialBom")?.toString()?.toBoolean() == true)
val picoBomVersion = findProperty("pico.spatial.bom.version")?.toString() ?: "6.3.4"

android {
    namespace = "com.niqhter.aetherxr"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.niqhter.aetherxr"
        minSdk = 29
        targetSdk = 35
        versionCode = 110
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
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

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    if (enableSpatialBom) {
        implementation(platform("com.pico.spatial:bom:$picoBomVersion"))
        compileOnly("com.pico.spatial.core:core")
        compileOnly("com.pico.spatial.ui:ui")
    }

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
