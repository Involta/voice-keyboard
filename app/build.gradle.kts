import java.util.zip.ZipFile
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}


// Ключ подписи — вне репозитория: путь и пароли из local.properties или переменных окружения
// (INVOLTA_KEYSTORE, INVOLTA_KEYSTORE_PASSWORD, INVOLTA_KEY_ALIAS, INVOLTA_KEY_PASSWORD).
// Без них — стандартный отладочный ключ Android SDK.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
fun signingValue(prop: String, env: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: localProps.getProperty(prop)?.takeIf { it.isNotBlank() }
val keystorePath = signingValue("involta.keystore", "INVOLTA_KEYSTORE")

// ---- GigaAM v4 RNNT model (streaming, 640 ms) ----
// Files and sha256 are listed in gigaam-models.lock. They are not in git: build.sh downloads them
// from the GitHub release (ASSETS_URL) into .cache/assets/gigaam. Directory: env VOICELAB_GIGAAM_DIR,
// voicelab.gigaamDir in local.properties, otherwise .cache/assets/gigaam. In the APK: assets/gigaam/.
val modelLock = rootProject.file("gigaam-models.lock")
val modelAssets = layout.buildDirectory.dir("generated/gigaamAssets")
/**
 * Модели и словари (gigaam/, sage/, dict/) в APK не кладутся: их скачивает мастер (шаг «Загрузка
 * модели и словарей», assets/setup/files.txt) из релиза GitHub — с 305. Положить в APK (для отладки
 * без сети) — -Pvoicelab.bundleModels=true; тогда нужны каталоги моделей и словарей, как раньше.
 */
val bundleModels = (findProperty("voicelab.bundleModels") ?: System.getenv("VOICELAB_BUNDLE_MODELS"))?.toString() == "true"
val modelDir = signingValue("voicelab.gigaamDir", "VOICELAB_GIGAAM_DIR") ?: rootProject.file(".cache/assets/gigaam").path
val modelFilesInApk = listOf(
    "v4_rnnt_640ms_stream_step.int8.onnx", "v4_rnnt_640ms_stream_frontend.onnx",
    "v4_rnnt_640ms_e2e_decoder.onnx", "v4_rnnt_640ms_e2e_joint.onnx",
    "tokens.e2e.txt", "bpe.vocab",
)

fun sha256Of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 20)
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

val copyModel by tasks.registering {
    description = "Puts the GigaAM model into assets (sha256 from gigaam-models.lock)"
    inputs.file(modelLock)
    inputs.property("modelDir", modelDir)
    outputs.dir(modelAssets)
    doLast {
        val expected = modelLock.readLines().map { it.trim().split(Regex("\\s+")) }
            .filter { it.size == 3 && it[0].matches(Regex("[0-9a-f]{64}")) }
            .associate { it[2] to it[0] }
        val out = modelAssets.get().dir("gigaam").asFile
        out.deleteRecursively()
        out.mkdirs()
        for (name in modelFilesInApk) {
            val sha = expected[name] ?: throw GradleException("gigaam: $name is not in $modelLock")
            val file = File(modelDir, name)
            if (!file.isFile) throw GradleException("No model file $file: run build.sh, or set voicelab.gigaamDir in local.properties or VOICELAB_GIGAAM_DIR")
            val actual = sha256Of(file)
            if (actual != sha) throw GradleException("Model $file: sha256 $actual, expected $sha")
            file.copyTo(File(out, name))
        }
    }
}
if (bundleModels) tasks.named("preBuild") { dependsOn(copyModel) }

// ---- Словарь подсказок (AOSP binary dict v2, Leipzig Corpora Collection, CC BY 4.0) ----
// В git не кладётся. Каталог словарей: env VOICELAB_DICT_DIR, voicelab.dictDir в local.properties,
// иначе .cache/assets/dictionaries (build.sh). Файл и sha256 — в dictionaries.lock; в APK — assets/dict/.
val dictLock = rootProject.file("dictionaries.lock")
val dictAssets = layout.buildDirectory.dir("generated/dictAssets")
val dictDir = signingValue("voicelab.dictDir", "VOICELAB_DICT_DIR") ?: rootProject.file(".cache/assets/dictionaries").path
/** Файлы словаря форм, которые читает приложение. */
val morphFiles = listOf("words.dawg", "paradigms.array", "suffixes.json", "gramtab-opencorpora-int.json", "meta.json")

val copyDictionary by tasks.registering {
    description = "Кладёт словарь подсказок в assets (sha256 по dictionaries.lock)"
    inputs.file(dictLock)
    outputs.dir(dictAssets)
    doLast {
        val entries = dictLock.readLines().map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 3 && it[0].matches(Regex("[0-9a-f]{64}")) }.map { it.take(3) }
        val out = dictAssets.get().dir("dict").asFile
        out.deleteRecursively()
        out.mkdirs()
        for ((sha, source, name) in entries) {
            val file = File(dictDir, source)
            if (!file.isFile) throw GradleException("Нет словаря $file — укажите voicelab.dictDir в local.properties или VOICELAB_DICT_DIR")
            val actual = sha256Of(file)
            if (actual != sha) throw GradleException("Словарь $file: sha256 $actual, ожидался $sha")
            if (file.name.endsWith(".whl")) {
                // Словарь форм pymorphy: только файлы данных, без кода пакета.
                val dir = File(out, name).apply { mkdirs() }
                ZipFile(file).use { zip ->
                    for (part in morphFiles) {
                        val entry = zip.getEntry("pymorphy3_dicts_ru/data/$part") ?: throw GradleException("В $file нет $part")
                        zip.getInputStream(entry).use { input -> File(dir, part).outputStream().use { input.copyTo(it) } }
                    }
                }
            } else file.copyTo(File(out, name))
        }
    }
}
if (bundleModels) tasks.named("preBuild") { dependsOn(copyDictionary) }

// ---- Fonts (SIL OFL 1.1): Involta Volki for the whole app and keys, Inter Regular for the signs Volki lacks ----
// Volki is not in git: tools/fetch-volki.sh (build.sh calls it) downloads Regular, Medium, SemiBold, Bold
// from github.com/Involta/volki at the current main commit into .cache/assets/volki and checks them
// against SHA256SUMS of that commit. Directory: env VOICELAB_VOLKI_DIR, voicelab.volkiDir in
// local.properties, otherwise .cache/assets/volki. Here every file is checked against that SHA256SUMS again.
// Inter Regular (the fallback for signs Volki lacks) is the original file of the Inter 4.1 release, kept in
// the repository (tools/font/Inter-Regular.ttf); its sha256 is in fonts.lock. In the APK: assets/fonts/.
val fontLock = rootProject.file("fonts.lock")
val fontAssets = layout.buildDirectory.dir("generated/fontAssets")
val volkiDir = signingValue("voicelab.volkiDir", "VOICELAB_VOLKI_DIR") ?: rootProject.file(".cache/assets/volki").path
val volkiFiles = listOf("InvoltaVolki-Regular.ttf", "InvoltaVolki-Medium.ttf", "InvoltaVolki-SemiBold.ttf", "InvoltaVolki-Bold.ttf")

val copyFonts by tasks.registering {
    description = "Puts Volki (checked by its SHA256SUMS) and Inter (fonts.lock) into assets"
    inputs.file(fontLock)
    inputs.property("volkiDir", volkiDir)
    inputs.files(fileTree(volkiDir))
    outputs.dir(fontAssets)
    doLast {
        val out = fontAssets.get().dir("fonts").asFile
        out.deleteRecursively()
        out.mkdirs()
        val sums = File(volkiDir, "SHA256SUMS")
        if (!sums.isFile) throw GradleException("No Volki fonts in $volkiDir: run tools/fetch-volki.sh, or set voicelab.volkiDir in local.properties or VOICELAB_VOLKI_DIR")
        val volkiSha = sums.readLines().map { it.trim().split(Regex("\\s+")) }.filter { it.size == 2 }.associate { it[1] to it[0] }
        for (name in volkiFiles) {
            val sha = volkiSha["ttf/$name"] ?: throw GradleException("ttf/$name is not in $sums")
            val file = File(volkiDir, "ttf/$name")
            if (!file.isFile) throw GradleException("No font $file: run tools/fetch-volki.sh")
            val actual = sha256Of(file)
            if (actual != sha) throw GradleException("Font $file: sha256 $actual, SHA256SUMS of Volki says $sha")
            file.copyTo(File(out, name))
        }
        val commit = File(volkiDir, "COMMIT").takeIf { it.isFile }?.readText()?.trim() ?: "unknown"
        logger.lifecycle("Volki fonts: commit $commit ($volkiDir)")
        val entries = fontLock.readLines().map { it.trim().split(Regex("\\s+")) }
            .filter { it.size == 3 && it[0].matches(Regex("[0-9a-f]{64}")) }
        for ((sha, source, name) in entries) {
            val file = rootProject.file(source)
            val actual = sha256Of(file)
            if (actual != sha) throw GradleException("Font $file: sha256 $actual, expected $sha (fonts.lock)")
            file.copyTo(File(out, name))
        }
    }
}
tasks.named("preBuild") { dependsOn(copyFonts) }

// ---- Нейросеть исправления ошибок SAGE (ai-forever, MIT), ONNX int8 ----
// В git не кладётся. Каталог моделей: env VOICELAB_MODELS_DIR, voicelab.modelsDir в local.properties,
// иначе .cache/assets/models (build.sh). Файлы и sha256 — в sage-model.lock; в APK — assets/sage/.
val sageLock = rootProject.file("sage-model.lock")
val sageAssets = layout.buildDirectory.dir("generated/sageAssets")
val modelsDir = signingValue("voicelab.modelsDir", "VOICELAB_MODELS_DIR") ?: rootProject.file(".cache/assets/models").path
/**
 * Нейросеть SAGE в сборке (BuildConfig.SAGE): true — модель в APK, исправление показывается
 * подсказкой ✦ и ставится только по нажатию. false — модель не кладётся, клавиатура её не грузит
 * и не запускает. Выключить — false здесь или -Pvoicelab.sage=false.
 */
val sageEnabled = (findProperty("voicelab.sage") ?: System.getenv("VOICELAB_SAGE"))?.toString()?.toBoolean() ?: true

val copySageModel by tasks.registering {
    description = "Кладёт модель SAGE в assets (sha256 по sage-model.lock)"
    inputs.file(sageLock)
    // Каталог и наличие файлов — тоже входы: сборка без модели не должна «залипнуть» для сборки с ней.
    inputs.property("modelsDir", modelsDir)
    inputs.property("sageEnabled", sageEnabled)
    inputs.property("modelPresent", provider {
        sageLock.readLines().map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 3 && it[0].matches(Regex("[0-9a-f]{64}")) }
            .all { File(modelsDir, it[1]).isFile }
    })
    outputs.dir(sageAssets)
    doLast {
        // 4-я колонка (имя файла в релизе) сборке APK не нужна.
        val entries = sageLock.readLines().map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 3 && it[0].matches(Regex("[0-9a-f]{64}")) }
        val out = sageAssets.get().dir("sage").asFile
        out.deleteRecursively()
        out.mkdirs()
        if (!sageEnabled) {
            logger.lifecycle("SAGE выключена (voicelab.sage) — APK без модели нейросети")
            return@doLast
        }
        // Нет модели (например, на сборочном сервере) — APK собирается без нейросети: SageFixer.load()
        // вернёт false, исправлений ✦ не будет. Неверный sha256 — по-прежнему ошибка.
        val missing = entries.map { File(modelsDir, it[1]) }.filterNot { it.isFile }
        if (missing.isNotEmpty()) {
            logger.warn("SAGE: нет файлов модели (${missing.joinToString()}) — APK без нейросети. Каталог: voicelab.modelsDir в local.properties или VOICELAB_MODELS_DIR")
            return@doLast
        }
        for ((sha, source, name) in entries) {
            val file = File(modelsDir, source)
            val actual = sha256Of(file)
            if (actual != sha) throw GradleException("Модель $file: sha256 $actual, ожидался $sha")
            file.copyTo(File(out, name))
        }
    }
}
if (bundleModels) tasks.named("preBuild") { dependsOn(copySageModel) }

// ONNX Runtime (Microsoft, MIT) — один на всё приложение: исходники Microsoft, собранные нами
// без телеметрии (tools/build-ort.sh, флаг --no_telemetry), AAR — зависимостью из каталога сборки; его libonnxruntime.so и libonnxruntime4j_jni.so попадают в APK как есть (arm64-v8a, x86_64).
// Им пользуются и SAGE (Java API ai.onnxruntime), и голосовой ввод: libsherpa-onnx-jni.so (gigaam-stream)
// собран на заголовках и libonnxruntime.so из этого же AAR (tools/build-sherpa.sh) и своего рантайма не несёт.
val ortVersion = "1.32.0-notelemetry"

/**
 * Сборка для x86_64-эмулятора (-Pvoicelab.emu=true или VOICELAB_EMU=true): библиотеки x86_64,
 * подпись debug. Голосовой движок (sherpa-onnx) есть только под arm64 — в этой сборке он не
 * запускается, клавиатура и нейросеть работают. Обычная сборка не меняется.
 */
val emuBuild = (findProperty("voicelab.emu") ?: System.getenv("VOICELAB_EMU"))?.toString() == "true"
/**
 * Сборка для эмулятора с голосом: -Pvoicelab.emu=true -Pvoicelab.emuVoice=true и sherpa-onnx под x86_64
 * в gigaam.sherpaDir (jniLibs/x86_64/libsherpa-onnx-jni.so). Только для отладки на эмуляторе.
 */
val emuVoice = emuBuild && (findProperty("voicelab.emuVoice") ?: System.getenv("VOICELAB_EMU_VOICE"))?.toString() == "true"

android {
    namespace = "com.involta.voice"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.involta.voice"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("VERSION_CODE") ?: "100").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "1.2"
        // Движок gigaam-stream (sherpa-onnx) собран только под arm64-v8a; эмулятор — x86_64 без голоса.
        ndk { abiFilters += if (emuBuild) "x86_64" else "arm64-v8a" }
        buildConfigField("boolean", "VOICE_ENGINE", (!emuBuild || emuVoice).toString())
        buildConfigField("boolean", "SAGE", sageEnabled.toString())
    }

    // Шрифты — всегда в APK; модели и словари — только с voicelab.bundleModels (иначе их скачивает мастер).
    if (bundleModels) {
        sourceSets["main"].assets.srcDir(modelAssets)
        sourceSets["main"].assets.srcDir(dictAssets)
        sourceSets["main"].assets.srcDir(sageAssets)
    }
    sourceSets["main"].assets.srcDir(fontAssets)

    androidResources {
        // Модель копируется из assets через openFd — файлы должны лежать несжатыми.
        noCompress += listOf("onnx", "vocab", "txt", "dict", "dawg")
        // Только английский (по умолчанию) и русский — и для ресурсов библиотек (сборка 294).
        localeFilters += listOf("en", "ru")
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
    }

    signingConfigs {
        if (keystorePath != null) create("involta") {
            storeFile = file(keystorePath)
            storePassword = signingValue("involta.keystore.password", "INVOLTA_KEYSTORE_PASSWORD") ?: "android"
            keyAlias = signingValue("involta.key.alias", "INVOLTA_KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = signingValue("involta.key.password", "INVOLTA_KEY_PASSWORD") ?: "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (emuBuild) signingConfigs.getByName("debug")
                else signingConfigs.findByName("involta") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":keymodel"))
    implementation(project(":voicelab-variants"))
    // Streaming GigaAM v4 RNNT e2e with hotwords (sherpa-onnx from third_party): Russian voice input.
    implementation(project(":gigaam-stream"))
    // ONNX Runtime (MIT): SAGE и голосовой ввод (sherpa-onnx), один libonnxruntime.so в APK.
    implementation("com.involta.onnxruntime:onnxruntime-android:$ortVersion")
    // Inline-подсказки автозаполнения (стиль плашек и версии UI, issue #10).
    implementation("androidx.autofill:autofill:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2025.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
}

// Интернет — только загрузчику: собранный манифест (вместе с манифестами библиотек) не содержит
// компонентов ONNX Runtime (телеметрия), и сеть разрешена одному процессу :download.
androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val merged = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        val check = tasks.register("check${name}Network") {
            description = "Проверяет, что в манифесте нет телеметрии ONNX Runtime и сеть есть только у загрузчика"
            inputs.file(merged)
            doLast {
                val text = merged.get().asFile.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
                if ("ai.onnxruntime" in text) throw GradleException("Манифест: компонент ONNX Runtime (телеметрия?): нужна наша сборка без телеметрии, tools/build-ort.sh")
                val allowed = Regex("<process\\s[^>]*android:process=\"([^\"]*)\"[^>]*>\\s*<allow-permission\\s+android:name=\"android.permission.INTERNET\"").findAll(text).map { it.groupValues[1] }.toList()
                if (Regex("<allow-permission").findAll(text).count() != 1 || allowed != listOf(":download") || "<deny-permission" !in text)
                    throw GradleException("Манифест: интернет должен быть разрешён только процессу :download, а разрешён: $allowed")
            }
        }
        tasks.configureEach { if (this.name == "assemble$name" || this.name == "package$name") dependsOn(check) }
    }
}
