pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // ONNX Runtime без телеметрии — собран нами из исходников Microsoft (tools/build-ort.sh, вызывает build.sh).
        // Каталог: -Pvoicelab.ortDir, VOICELAB_ORT_DIR, иначе .cache/onnxruntime.
        val ortDir = providers.gradleProperty("voicelab.ortDir").orNull
            ?: System.getenv("VOICELAB_ORT_DIR")?.takeIf { it.isNotBlank() }
            ?: rootDir.resolve(".cache/onnxruntime").path
        exclusiveContent {
            forRepository { maven { url = file(ortDir).resolve("m2").toURI() } }
            filter { includeGroup("com.involta.onnxruntime") }
        }
    }
}

rootProject.name = "involta-voice"
include(":app", ":keymodel", ":voicelab-variants", ":gigaam-stream")
