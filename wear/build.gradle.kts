plugins {
    id("com.android.application")
}

android {
    namespace = "com.careloop.patient.wear"
    compileSdk = 37

    defaultConfig {
        // The phone app's id: the Data Layer only joins apps with the same package and signing key.
        applicationId = "com.careloop.patient"
        // Wear OS 5 and later (the health foreground service type is API 34).
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    // The same release key as the phone app (see app/build.gradle.kts). Debug builds share the debug key.
    val keystore = project.findProperty("careloopKeystoreFile") as String?
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = project.findProperty("careloopKeystorePassword") as String?
                keyAlias = project.findProperty("careloopKeyAlias") as String?
                keyPassword = project.findProperty("careloopKeyPassword") as String?
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
    }
}

dependencies {
    // ChunkBuilder, AccelChunk, and WatchConfig: the watch cuts chunks exactly as the phone's tests expect.
    implementation(project(":core"))
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
}
