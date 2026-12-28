import java.util.Properties

// gigaam-stream: streaming GigaAM-v4 RNNT e2e recognition (sherpa-onnx built from
// third_party/sherpa-onnx, see tools/build-sherpa.sh). The model is not part of the library:
// it is passed as a directory path. Formerly a separate repository (gigaam-stream-android) that
// was published to a Maven registry; now a module of this project.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// Output of tools/build-sherpa.sh: jniLibs/arm64-v8a/libsherpa-onnx-jni.so and kotlin-api/*.kt.
// ONNX Runtime is not in it: libonnxruntime.so comes from our AAR without telemetry (dependency below).
// Directory: -Pgigaam.sherpaDir, env GIGAAM_SHERPA_DIR, gigaam.sherpaDir in local.properties,
// otherwise <repo>/.cache/sherpa-onnx.
val sherpaDir: String = (findProperty("gigaam.sherpaDir") as String?)
    ?: System.getenv("GIGAAM_SHERPA_DIR")?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty("gigaam.sherpaDir")
    ?: rootProject.file(".cache/sherpa-onnx").path

// The sherpa-onnx Kotlin API is copied into build/ (incremental Kotlin compilation does not like
// sources on another drive). The whole API is copied: the JNI library may use any of its classes.
val sherpaKotlinDir = layout.buildDirectory.dir("generated/sherpaKotlin")
val copySherpaKotlin by tasks.registering(Sync::class) {
    from("$sherpaDir/kotlin-api")
    into(sherpaKotlinDir)
    doFirst {
        // arm64-v8a (телефон) или x86_64 (эмулятор с голосом, -Pvoicelab.emuVoice=true).
        if (listOf("arm64-v8a", "x86_64").none { file("$sherpaDir/jniLibs/$it/libsherpa-onnx-jni.so").exists() }) {
            throw GradleException("No sherpa-onnx build in $sherpaDir: run tools/build-sherpa.sh (build.sh does it)")
        }
    }
}

android {
    namespace = "ru.voicelab.gigaam.stream"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        ndk {
            // sherpa-onnx is built for arm64-v8a (phones); x86_64 only for the emulator build with voice.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    sourceSets["main"].jniLibs.srcDir("$sherpaDir/jniLibs")
    sourceSets["main"].java.srcDir(sherpaKotlinDir)

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

tasks.named("preBuild") { dependsOn(copySherpaKotlin) }

dependencies {
    // libsherpa-onnx-jni.so is linked against libonnxruntime.so of this AAR (tools/build-sherpa.sh);
    // the app uses the same one for SAGE, so the APK has a single ONNX Runtime.
    implementation("com.involta.onnxruntime:onnxruntime-android:1.32.0-notelemetry")
}
