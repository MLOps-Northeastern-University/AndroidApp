import java.util.Properties

plugins {
    id("com.android.application")
}

android {
    namespace = "com.careloop.patient"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.careloop.patient"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "com.careloop.patient.CareLoopTestRunner"
        val apiMode = (project.findProperty("careloopApiMode") as String?) ?: "fake"
        val apiBaseUrl = (project.findProperty("careloopApiBaseUrl") as String?) ?: "https://api.careloop.invalid"
        buildConfigField("String", "API_MODE", "\"$apiMode\"")
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        // The demo patient replay (debug and staging tools): the public folder with manifest.json and the day files.
        // The phone tools screen can change it, for a laptop folder served over http.
        val replayBaseUrl = (project.findProperty("careloopReplayBaseUrl") as String?)
            ?: "https://storage.googleapis.com/mednova-demo-replays/v1/"
        buildConfigField("String", "REPLAY_BASE_URL", "\"$replayBaseUrl\"")
        // Push is off until these are set (-P, gradle.properties, or the git-ignored local.properties, where a
        // laptop keeps its Firebase client settings). No google-services.json is needed in the build.
        val laptopProps = Properties().apply {
            val f = rootProject.file("local.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        fun prop(name: String) = (project.findProperty(name) as String?) ?: laptopProps.getProperty(name) ?: ""
        buildConfigField("String", "FIREBASE_APP_ID", "\"${prop("careloopFirebaseAppId")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${prop("careloopFirebaseApiKey")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${prop("careloopFirebaseProjectId")}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${prop("careloopFirebaseSenderId")}\"")
        // Dev sign-in for a local Backend with DEV_AUTH on: debug builds only (below), never release or staging.
        buildConfigField("boolean", "DEV_AUTH", "false")
        // Real phones are arm64; x86_64 is for desktop emulators. LiteRT ships native code for each ABI.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        javaCompileOptions { annotationProcessorOptions { arguments += mapOf("room.schemaLocation" to "$projectDir/schemas") } }
    }

    // Release signing comes from Gradle properties, never from the repo: -PcareloopKeystoreFile=... or, on CI,
    // ORG_GRADLE_PROJECT_careloopKeystorePassword and friends. Without them the release APK is unsigned.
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
        debug {
            // -PcareloopDevAuth=true: with the http API mode and no Firebase config, sign in as "dev-<uuid>"
            val devAuth = (project.findProperty("careloopDevAuth") as String?) == "true"
            buildConfigField("boolean", "DEV_AUTH", "$devAuth")
        }
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
        // A release build against the staging Backend (Cloud Run), for testers: the real API over HTTPS, no demo
        // tools, signed with the debug key so it installs without the release key. Same package, so it pairs with
        // the watch app and keeps Health Connect access; uninstall it before installing a release build.
        create("staging") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            val stagingUrl = (project.findProperty("careloopStagingUrl") as String?)?.takeIf { it.isNotBlank() }
                ?: "https://staging.careloop.invalid"
            buildConfigField("String", "API_MODE", "\"http\"")
            buildConfigField("String", "API_BASE_URL", "\"$stagingUrl\"")
        }
    }

    // Staging uses the release stubs of the demo tools and the main (HTTPS only) network config.
    sourceSets.getByName("staging").java.srcDir("src/release/java")

    // The phone's own movement recorder and its screens (src/phone) are in debug and staging builds only. A release
    // build gets the stub (src/nophone): no sensor service, no foreground-service permission, no screens.
    sourceSets.getByName("debug").java.srcDir("src/phone/java")
    sourceSets.getByName("staging").java.srcDir("src/phone/java")
    sourceSets.getByName("release").java.srcDir("src/nophone/java")
    // The COPS replay data for "Stream 2 hours of COPS data" (src/phone/assets) ships in the same two builds.
    sourceSets.getByName("debug").assets.srcDir("src/phone/assets")
    sourceSets.getByName("staging").assets.srcDir("src/phone/assets")
    // The demo mode's screens and cards (the live demo patient replay) are in the same two builds.
    sourceSets.getByName("debug").res.srcDir("src/phone/res")
    sourceSets.getByName("staging").res.srcDir("src/phone/res")
    // Unit tests of the phone tools (the replay format, clock and download) run with the debug unit tests.
    sourceSets.getByName("testDebug").java.srcDir("src/testPhone/java")

    buildFeatures {
        viewBinding = true
        buildConfig = true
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
    implementation(project(":core"))
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.fragment:fragment:1.9.1")
    implementation("androidx.core:core:1.19.1")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.navigation:navigation-fragment:2.10.2")
    implementation("androidx.navigation:navigation-ui:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.11.0")
    implementation("androidx.lifecycle:lifecycle-livedata:2.11.0")
    implementation("androidx.room:room-runtime:2.8.5")
    annotationProcessor("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    // The on-device model: LiteRT's CompiledModel runs the .tflite file the API assigns.
    implementation("com.google.ai.edge.litert:litert:2.3.0")
    implementation(platform("com.google.firebase:firebase-bom:35.0.0"))
    implementation("com.google.firebase:firebase-messaging")
    // The Backend checks a Firebase ID token on every call; the app signs in anonymously before enroll.
    implementation("com.google.firebase:firebase-auth")
    // Wrist movement chunks from the paired Wear OS watch (the :wear module), over the Wearable Data Layer.
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    testImplementation("junit:junit:4.13.2")
    // The real org.json for the JVM unit tests (the platform ships it on the phone, as core does).
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.work:work-testing:2.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
