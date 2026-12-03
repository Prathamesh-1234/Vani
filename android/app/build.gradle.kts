import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlin.plugin.compose")
}

val withSherpa = providers.gradleProperty("withSherpa").map(String::toBoolean).getOrElse(false)
val sherpaRuntime = rootProject.file("vendor/sherpa-onnx-2.0.3.aar")

val withSherpaModel = providers.gradleProperty("withSherpaModel").map(String::toBoolean).getOrElse(false)
val modelDir = rootProject.file("vendor/windows-asr/sherpa-onnx-streaming-zipformer-en-2023-06-26")
val modelFiles = mapOf(
    "encoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx" to "5022b2eca5b19d1bc104fcf33e26bc32604b7df553cd2e1f62e31dc7b05e9c87",
    "decoder-epoch-99-avg-1-chunk-16-left-128.onnx" to "85914f840b71110487ece7a30ebd0bd4b8fb5c2623215bba3aa5ab4c138fc591",
    "joiner-epoch-99-avg-1-chunk-16-left-128.int8.onnx" to "abd5e30f3f16fc510605c6029dba33f10e4386bd75c5bdc30cf94076864db10d",
    "tokens.txt" to "49e3c2646595fd907228b3c6787069658f67b17377c60aeb8619c4551b2316fb",
)
val labAssets = layout.buildDirectory.dir("generated/sherpaLabAssets")

if (withSherpaModel) {
    check(withSherpa) { "-PwithSherpaModel=true requires -PwithSherpa=true." }
    val stageModel = tasks.register<Sync>("stageSherpaLabModel") {
        inputs.properties(modelFiles)
        from(modelDir) {
            include(modelFiles.keys.toList())
            into("zipformer")
        }
        into(labAssets)
        doFirst {
            modelFiles.forEach { (name, expected) ->
                val file = modelDir.resolve(name)
                check(file.isFile) { "Run evaluation/device-benchmarks/zipformer-smoke.ps1 to provision $name." }
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(65_536)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                check(actual == expected) { "Model checksum mismatch for $name." }
            }
        }
    }
    tasks.matching { it.name == "mergeDebugAssets" }.configureEach { dependsOn(stageModel) }
}

android {
    if (withSherpa) {
        check(sherpaRuntime.isFile) { "Run android/setup-sherpa.ps1 before building with -PwithSherpa=true." }
        sourceSets.getByName("debug").kotlin.srcDir("src/sherpa/kotlin")
    }
    if (withSherpaModel) {
        sourceSets.getByName("debug").apply {
            kotlin.srcDir("src/sherpaLab/kotlin")
            manifest.srcFile("src/sherpaLab/AndroidManifest.xml")
            assets.srcDir(labAssets.get().asFile)
        }
    }

    buildTypes.getByName("debug") {
        buildConfigField("boolean", "SHERPA_LAB", withSherpaModel.toString())
    }
    buildTypes.getByName("release") {
        buildConfigField("boolean", "SHERPA_LAB", "false")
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
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

ksp {
    arg("room.schemaLocation", project.file("schemas").path)
}

dependencies {
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.1")
    ksp("androidx.room:room-compiler:2.8.4")
    if (withSherpa) debugImplementation(files(sherpaRuntime))
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.08.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // Espresso 3.6.x uses a removed InputManager API on Android 16.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
