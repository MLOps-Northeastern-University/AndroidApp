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
        // Push is off until these are set (gradle.properties or -P). No google-services.json is needed.
        fun prop(name: String) = (project.findProperty(name) as String?) ?: ""
        buildConfigField("String", "FIREBASE_APP_ID", "\"${prop("careloopFirebaseAppId")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${prop("careloopFirebaseApiKey")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${prop("careloopFirebaseProjectId")}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${prop("careloopFirebaseSenderId")}\"")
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
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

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
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.work:work-testing:2.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
