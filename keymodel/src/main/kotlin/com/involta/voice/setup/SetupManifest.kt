package com.involta.voice.setup

/**
 * Список файлов моделей и словарей для загрузки. Строка: `sha256 байт путь url распаковка`;
 * пустые поля — `-`, `#` — комментарий.
 *
 * - путь — как в assets APK (`gigaam/tokens.e2e.txt`); с `/` на конце — каталог: скачивается
 *   zip, из него берутся файлы с префиксом из поля «распаковка» (без префикса);
 * - url — адрес файла (GitHub Releases); `-` — пока не задан, файл не скачивается.
 */
class SetupManifest(val entries: List<Entry>) {
    data class Entry(val sha256: String, val size: Long, val asset: String, val url: String?, val unpack: String?) {
        val isDir: Boolean get() = asset.endsWith("/")
    }

    val totalBytes: Long get() = entries.sumOf { it.size }

    /** Нет на телефоне (ни в APK, ни загруженных). */
    fun missing(present: (Entry) -> Boolean): List<Entry> = entries.filterNot(present)

    /** Недостающие файлы, которые можно скачать. */
    fun downloadable(present: (Entry) -> Boolean): List<Entry> = missing(present).filter { it.url != null }

    /**
     * Шаг загрузки выполнен: всё, что можно скачать, уже есть. Файла нет и адреса нет — шаг не
     * ждёт его (иначе мастер застрянет): возможность без файла просто не работает.
     */
    fun ready(present: (Entry) -> Boolean): Boolean = downloadable(present).isEmpty()

    /** Уже на телефоне, байт (для «200 из 429 МБ»). */
    fun presentBytes(present: (Entry) -> Boolean): Long = entries.filter(present).sumOf { it.size }

    companion object {
        private val SHA = Regex("[0-9a-f]{64}")

        fun parse(text: String): SetupManifest = SetupManifest(text.lines().mapIndexedNotNull { n, raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) return@mapIndexedNotNull null
            val f = line.split(Regex("\\s+"))
            require(f.size == 5) { "манифест, строка ${n + 1}: нужно 5 полей, а их ${f.size}" }
            require(f[0].matches(SHA)) { "манифест, строка ${n + 1}: неверный sha256" }
            val size = requireNotNull(f[1].toLongOrNull()?.takeIf { it > 0 }) { "манифест, строка ${n + 1}: неверный размер" }
            val asset = f[2]
            require(!asset.startsWith("/") && ".." !in asset.split('/')) { "манифест, строка ${n + 1}: неверный путь" }
            val url = f[3].takeIf { it != "-" }
            require(url == null || url.startsWith("https://")) { "манифест, строка ${n + 1}: адрес не https" }
            val unpack = f[4].takeIf { it != "-" }
            require((unpack != null) == asset.endsWith("/")) { "манифест, строка ${n + 1}: распаковка — только для каталога" }
            Entry(f[0], size, asset, url, unpack)
        }).also { m ->
            val dup = m.entries.groupBy { it.asset }.filterValues { it.size > 1 }.keys
            require(dup.isEmpty()) { "манифест: повторяются $dup" }
        }
    }
}
