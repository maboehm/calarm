plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Signing comes from the environment (CI secrets) or the gitignored keystore/ folder.
val keystoreFile = rootProject.file(System.getenv("CALARM_KEYSTORE") ?: "keystore/calarm.jks")
val keystorePassword: String? = System.getenv("CALARM_KEYSTORE_PASSWORD")
    ?: rootProject.file("keystore/password.txt").takeIf { it.exists() }?.readText()?.trim()

android {
    namespace = "de.maboehm.calarm"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "de.maboehm.calarm"
        minSdk = 34
        targetSdk = 36
        versionCode = (System.getenv("CALARM_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("CALARM_VERSION_NAME") ?: "0.1.0"
    }

    signingConfigs {
        if (keystoreFile.exists() && keystorePassword != null) {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = "calarm"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
