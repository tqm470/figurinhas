import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing: signing/signing.properties locally, or SIGNING_* env vars in CI.
// Falls back to the debug key when neither is present.
val signingProps = Properties().apply {
    val f = rootProject.file("signing/signing.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? = System.getenv(env) ?: signingProps.getProperty(key)
val keystorePath = System.getenv("SIGNING_KEYSTORE")
    ?: signingProps.getProperty("storeFile")?.let { rootProject.file("signing/$it").path }
val hasReleaseKey = keystorePath != null && file(keystorePath).isFile

android {
    namespace = "io.github.tqm470.daily"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.tqm470.daily"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = signingValue("storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Framework-only app: no AndroidX, no Kotlin, no libraries. Keeps the APK tiny and startup instant.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
