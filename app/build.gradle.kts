plugins {
    id("com.android.application")
}

android {
    namespace = "com.careloop.patient"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.careloop.patient"
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        val apiMode = (project.findProperty("careloopApiMode") as String?) ?: "fake"
        val apiBaseUrl = (project.findProperty("careloopApiBaseUrl") as String?) ?: "https://api.careloop.invalid"
        buildConfigField("String", "API_MODE", "\"$apiMode\"")
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        javaCompileOptions { annotationProcessorOptions { arguments += mapOf("room.schemaLocation" to "$projectDir/schemas") } }
    }

    buildTypes {
        release { isMinifyEnabled = false }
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
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.core:core:1.13.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.navigation:navigation-fragment:2.7.7")
    implementation("androidx.navigation:navigation-ui:2.7.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
    implementation("androidx.lifecycle:lifecycle-livedata:2.8.7")
    implementation("androidx.room:room-runtime:2.6.1")
    annotationProcessor("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime:2.9.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    testImplementation("junit:junit:4.13.2")
}
