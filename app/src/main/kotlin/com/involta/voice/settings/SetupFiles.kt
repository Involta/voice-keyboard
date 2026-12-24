package com.involta.voice.settings

import android.content.Context
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import com.involta.voice.setup.SetupDownloader
import com.involta.voice.setup.SetupManifest
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Файлы моделей и словарей для мастера: что уже есть (в APK или загружено в files/setup) и
 * загрузка недостающего по assets/setup/files.txt. Одна на процесс: загрузка переживает
 * поворот экрана. При создании — один раз в фоне [prepare]: метки файлам, скачанным до них (305),
 * и перенос копии модели GigaAM из сборок с моделью в APK.
 */
class SetupFiles private constructor(private val context: Context) {
    enum class Status { IDLE, RUNNING, PAUSED, FAILED, DONE }

    val manifest: SetupManifest = runCatching {
        SetupManifest.parse(context.assets.open("setup/files.txt").bufferedReader().use { it.readText() })
    }.getOrElse { SetupManifest(emptyList()) }

    private val downloader = SetupDownloader(ModelFiles.dir(context))
    private val lists = HashMap<String, Set<String>>()

    val status = mutableStateOf(Status.IDLE)
    /** Байт скачано из недостающих [total] (вместе с незаконченными частями). */
    val done = mutableLongStateOf(0L)
    /** Сколько не хватает (байт): после обновления — только недостающее, а не все файлы. */
    private val missing = mutableLongStateOf(manifest.totalBytes)
    val total: Long get() = missing.longValue
    val error = mutableStateOf<String?>(null)
    /** [prepare] закончен: до этого [ready] не знает, каких файлов не хватает. */
    val prepared = mutableStateOf(false)
    private val main = Handler(Looper.getMainLooper())
    private val onPrepared = mutableListOf<() -> Unit>()

    private val cancel = AtomicBoolean()

    private fun list(dir: String): Set<String> =
        lists.getOrPut(dir) { runCatching { context.assets.list(dir)?.toSet() }.getOrNull().orEmpty() }

    /** Файл (или каталог) лежит в APK. */
    private fun inApk(e: SetupManifest.Entry): Boolean {
        val path = e.asset.trimEnd('/')
        return if (e.isDir) list(path).isNotEmpty()
            else path.substringAfterLast('/') in list(path.substringBeforeLast('/', ""))
    }

    fun present(e: SetupManifest.Entry): Boolean = inApk(e) || downloader.present(e)

    /** Шаг загрузки выполнен: всё, что можно скачать, уже есть (до [prepare] — неизвестно, считается выполненным). */
    fun ready(): Boolean = !prepared.value || manifest.ready(::present)

    /** Файл, загруженный мастером и проверенный (метка sha256; прежняя версия — тоже), — или null. */
    fun downloaded(path: String): File? {
        val e = manifest.entries.firstOrNull { e ->
            if (e.isDir) path.startsWith(e.asset) else path == e.asset
        } ?: return null
        if (!downloader.usable(e)) return null
        return File(ModelFiles.dir(context), path).takeIf { it.isFile }
    }

    private val prepareLock = Any()
    @Volatile private var prepareDone = false

    /**
     * Один раз: файлы без меток (скачанные в 305) — проверка sha256 и метка или удаление; копия
     * модели GigaAM из сборок с моделью в APK (noBackupFilesDir) — совпавшие файлы переносятся в
     * files/setup/gigaam, остальные удаляются. Долго (sha256 ~250 МБ) — только не на главном потоке.
     */
    fun prepareBlocking() {
        if (prepareDone) return
        // До разблокировки после перезагрузки files/ недоступен — проверить позже.
        if (context.getSystemService(android.os.UserManager::class.java)?.isUserUnlocked == false) return
        synchronized(prepareLock) {
            if (prepareDone) return
            try {
                downloader.adoptUnmarked(manifest.entries)
                val old = File(context.noBackupFilesDir, com.involta.voice.dictation.RuEngineConfig.LOCAL_DIR)
                if (old.exists()) {
                    downloader.migrate(old, com.involta.voice.dictation.RuEngineConfig.ASSET_DIR, manifest.entries)
                    android.util.Log.i("VoiceKbdSetup", "old GigaAM copy moved to files/setup")
                }
            } catch (x: Exception) {
                android.util.Log.e("VoiceKbdSetup", "prepare failed", x)
            }
            prepareDone = true
        }
        main.post {
            prepared.value = true
            refreshProgress()
            onPrepared.toList().forEach { it() }
            onPrepared.clear()
        }
    }

    /** [block] на главном потоке, когда [prepare] закончен (сразу, если уже). */
    fun whenPrepared(block: () -> Unit) {
        if (prepared.value) { block(); return }
        onPrepared += block
        // Первая попытка могла быть до разблокировки телефона — повторить (повтор ничего не делает).
        Thread({ prepareBlocking() }, "setup-prepare").start()
    }

    /** Сеть платная (мобильная) или неизвестна — перед загрузкой спросить. */
    fun metered(): Boolean = runCatching {
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true
    }.getOrDefault(true)

    /** Недостающее и скачанная его часть. Только пока загрузка не идёт: во время неё total не меняется. */
    fun refreshProgress() {
        if (status.value == Status.RUNNING) return
        val todo = manifest.downloadable(::present)
        missing.longValue = todo.sumOf { it.size }
        done.longValue = downloader.partialBytes(todo)
    }

    fun start() {
        if (status.value == Status.RUNNING) return
        cancel.set(false)
        error.value = null
        status.value = Status.RUNNING
        Thread({
            // Файлы 305 и копия модели — до загрузки, чтобы не качать то, что уже есть.
            prepareBlocking()
            val todo = manifest.downloadable(::present)
            main.post { missing.longValue = todo.sumOf { it.size } }
            var posted = -1L
            val result = try {
                downloader.run(todo, progress = { n ->
                    // Не чаще чем раз на мегабайт.
                    if (n - posted >= 1_000_000 || n < posted) { posted = n; main.post { done.longValue = n } }
                }, cancelled = { cancel.get() })
            } catch (x: Exception) {
                // Например, нет разрешения на интернет.
                SetupDownloader.Result.Failed(x.message ?: x.javaClass.simpleName)
            }
            main.post {
                when (result) {
                    SetupDownloader.Result.Done -> {
                        status.value = Status.DONE
                        // Словарь терминов мог скачаться — подхватить без перезапуска (чтение — не на главном потоке).
                        Thread({ com.involta.voice.dictation.RuEngineConfig.termsDownloaded(context) }, "terms-reload").start()
                    }
                    SetupDownloader.Result.Paused -> status.value = Status.PAUSED
                    is SetupDownloader.Result.Failed -> { error.value = result.reason; status.value = Status.FAILED }
                }
                refreshProgress()
            }
        }, "setup-download").start()
    }

    fun pause() = cancel.set(true)

    companion object {
        @Volatile private var instance: SetupFiles? = null
        /** Одна на процесс; при первом вызове в фоне запускается [prepareBlocking]. */
        fun get(context: Context): SetupFiles =
            instance ?: synchronized(this) {
                instance ?: SetupFiles(context.applicationContext).also { f ->
                    instance = f
                    Thread({ f.prepareBlocking() }, "setup-prepare").start()
                }
            }
    }
}
