plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("androidx.baselineprofile")
}

android {
    namespace = "com.renderham.pocketchord"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.renderham.pocketchord"
        minSdk = 26
        targetSdk = 35
        versionCode = 30
        versionName = "0.6.21"
    }

    signingConfigs {
        if (System.getenv("POCKETCHORD_KEYSTORE") != null) {
            create("release") {
                storeFile = file(System.getenv("POCKETCHORD_KEYSTORE")!!)
                storePassword = System.getenv("POCKETCHORD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("POCKETCHORD_KEY_ALIAS")
                keyPassword = System.getenv("POCKETCHORD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    // Gear icon for the settings button (icons-core is the small platform set).
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    // S0 measurement: JankStats frame metrics (docs/stability-plan.md).
    implementation("androidx.metrics:metrics-performance:1.0.0")
    // S3c: install Baseline Profiles recorded by :baselineprofile (F18).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    baselineProfile(project(":baselineprofile"))
    testImplementation("junit:junit:4.13.2")
}
