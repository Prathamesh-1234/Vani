plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val withSherpa = providers.gradleProperty("withSherpa").map(String::toBoolean).getOrElse(false)
val sherpaRuntime = rootProject.file("vendor/sherpa-onnx-2.0.3.aar")

android {
    if (withSherpa) {
        check(sherpaRuntime.isFile) { "Run android/setup-sherpa.ps1 before building with -PwithSherpa=true." }
        sourceSets.getByName("debug").kotlin.srcDir("src/sherpa/kotlin")
    }
    namespace = "com.vani.assistant"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.vani.assistant"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    if (withSherpa) debugImplementation(files(sherpaRuntime))
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    testImplementation("junit:junit:4.13.2")
}
