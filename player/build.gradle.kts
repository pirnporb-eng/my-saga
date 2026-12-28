import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Same key as the phone app, from the gitignored keystore.properties.
val releaseKeys = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use { load(it) } }
}

android {
    namespace = "app.mysaga.player"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.mysaga.player"
        minSdk = 17 // Android 4.2.2, the version on the Saga's player
        targetSdk = 17
        versionCode = 4
        versionName = "0.4.0"
    }

    signingConfigs {
        if (releaseKeys != null) create("release") {
            storeFile = file(releaseKeys.getProperty("storeFile"))
            storePassword = releaseKeys.getProperty("storePassword")
            keyAlias = releaseKeys.getProperty("keyAlias")
            keyPassword = releaseKeys.getProperty("keyPassword")
        }
    }

    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions { jvmTarget = "1.8" }

    // Installed by cable, never through the Play Store, which is what this check is about.
    lint { disable += "ExpiredTargetSdkVersion" }
}

dependencies {
    implementation(project(":looks"))
    testImplementation("junit:junit:4.13.2")
}
