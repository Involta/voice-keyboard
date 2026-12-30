package ru.voicelab.variants

/** Поле адреса: почта или ссылка (по типу поля ввода). */
enum class AddressKind {
    EMAIL, URL;

    companion object {
        // android.text.InputType: TYPE_CLASS_TEXT=0x1, MASK_VARIATION=0xff0;
        // URI=0x10, EMAIL_ADDRESS=0x20, WEB_EMAIL_ADDRESS=0xd0.
        fun of(inputType: Int): AddressKind? {
            if (inputType and 0xF != 0x1) return null
            return when (inputType and 0xFF0) {
                0x20, 0xD0 -> EMAIL
                0x10 -> URL
                else -> null
            }
        }
    }
}

/**
 * Голосовой ввод адреса почты или ссылки: «денч сорок семь собака мэйл ру» → dench47@mail.ru,
 * «зет и би би би ар о двадцать семь собака джимейл ком» → zebbbro27@gmail.com.
 * Понимает «собака» (@), «точка», «нижнее»/«подчёркивание» (_), «дефис», «плюс», «слэш»,
 * «двоеточие», названия латинских букв, числа словами и пропущенную «точку» перед доменом.
 */
object SpokenAddress {
    private enum class Kind { TEXT, AT, DOT, SYM, SEP, WWW }

    private data class Piece(val text: String, val kind: Kind = Kind.TEXT)

    private val TLDS = setOf(
        "ru", "com", "org", "net", "info", "io", "me", "tv", "biz", "su", "pro", "site", "online",
        "shop", "store", "app", "dev", "club", "rf", "by", "kz", "ua", "de", "uk", "us", "fr", "it",
        "es", "cn", "co", "ai", "gg", "to", "email", "tech", "space", "website", "xyz", "mobi", "name",
        "life", "world", "today", "news", "money", "bank", "moscow", "spb", "cloud", "blog", "design",
    )

    private val DOMAIN_WORDS = mapOf(
        "мейл" to "mail", "мэйл" to "mail", "маил" to "mail", "mail" to "mail",
        "джимейл" to "gmail", "джимэйл" to "gmail", "гмейл" to "gmail", "гмэйл" to "gmail", "gmail" to "gmail",
        "гугл" to "google", "google" to "google",
        "яндекс" to "yandex", "yandex" to "yandex",
        "рамблер" to "rambler", "рамбл ёр" to "rambler", "rambler" to "rambler",
        "аутлук" to "outlook", "оутлук" to "outlook", "outlook" to "outlook",
        "хотмейл" to "hotmail", "хотмэйл" to "hotmail", "hotmail" to "hotmail",
        "иклауд" to "icloud", "айклауд" to "icloud", "icloud" to "icloud",
        "вк" to "vk",
        "ру" to "ru", "ru" to "ru",
        "ком" to "com", "com" to "com",
        "орг" to "org", "org" to "org",
        "нет" to "net", "net" to "net",
        "ио" to "io", "io" to "io",
        "инфо" to "info", "info" to "info",
        "про" to "pro",
        "рф" to "rf",
        "сайт" to "site",
        "онлайн" to "online",
        "биз" to "biz",
    )

    private val LETTERS = mapOf(
        // латинские названия букв по-русски
        "эй" to "a", "ей" to "a", "а" to "a",
        "би" to "b", "бэ" to "b", "бе" to "b",
        "си" to "c", "цэ" to "c",
        "ди" to "d", "дэ" to "d", "де" to "d",
        "е" to "e", "и" to "e", "э" to "e",
        "эф" to "f",
        "джи" to "g", "гэ" to "g", "ге" to "g",
        "эйч" to "h", "аш" to "h", "ха" to "h",
        "ай" to "i",
        "джей" to "j", "джэй" to "j",
        "кей" to "k", "ка" to "k", "кэ" to "k",
        "эл" to "l", "эль" to "l",
        "эм" to "m",
        "эн" to "n",
        "оу" to "o", "о" to "o",
        "пи" to "p", "пэ" to "p", "пе" to "p",
        "кью" to "q", "ку" to "q",
        "ар" to "r", "эр" to "r",
        "эс" to "s", "сэ" to "s",
        "ти" to "t", "тэ" to "t", "те" to "t",
        "ю" to "u", "у" to "u",
        "ви" to "v", "вэ" to "v", "ве" to "v",
        "дабл ю" to "w",
        "икс" to "x",
        "уай" to "y", "вай" to "y", "й" to "y",
        "зет" to "z", "зэд" to "z", "зи" to "z", "зэ" to "z",
        // русские названия букв (если диктуют по-русски)
        "б" to "b", "в" to "v", "г" to "g", "д" to "d", "ж" to "zh", "з" to "z",
        "к" to "k", "л" to "l", "м" to "m", "н" to "n", "п" to "p", "р" to "r",
        "с" to "s", "т" to "t", "ф" to "f", "х" to "h", "ц" to "c", "ч" to "ch",
        "ш" to "sh", "щ" to "shch", "ы" to "y", "я" to "ya", "жэ" to "zh", "че" to "ch",
    )

    private val TRANSLIT = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e",
        'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
        'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
        'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
        'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
    )

    private val DELIMS = ".@_+-"
    private val QUOTES = "\"'«»„“”()[]{}"

    /** Преобразовать надиктованный адрес; нераспознанные слова транслитерируются. */
    fun convert(text: String, kind: AddressKind): String {
        val lead = text.takeWhile { it.isWhitespace() }
        val trail = text.takeLastWhile { it.isWhitespace() }
        val core = text.trim()
        if (core.isEmpty()) return text
        val tokens = core.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val pieces = mapTokens(tokens)
        if (pieces.isEmpty()) return text
        val out = build(pieces)
        return lead + out + trail
    }

    private fun build(pieces: List<Piece>): String {
        val at = pieces.indexOfFirst { it.kind == Kind.AT }
        if (at >= 0) {
            val local = pieces.subList(0, at).joinToString("") { pieceText(it) }
            val domain = joinDomain(pieces.subList(at + 1, pieces.size))
            return local + "@" + domain
        }
        return joinUrl(pieces)
    }

    private fun mapTokens(tokens: List<String>): List<Piece> {
        val cleaned = tokens.map { it.trim { c -> c.isWhitespace() || c in QUOTES } }
        val lows = cleaned.map { normWord(it) }
        val out = ArrayList<Piece>()
        var i = 0
        while (i < tokens.size) {
            val raw0 = cleaned[i]
            if (raw0.isEmpty()) { i++; continue }

            // Точка в конце фразы от модели («мэйл. ру», «mail.ru.») — не часть адреса.
            if (raw0 == "." || raw0 == "..") { out += Piece(".", Kind.DOT); i++; continue }
            if (raw0 == "," || raw0 == "?" || raw0 == "!" || raw0 == ";") { i++; continue }
            val raw = raw0.trimEnd('.', ',', ';', ':', '!', '?')
            if (raw.isEmpty()) { i++; continue }
            val low = normWord(raw)

            // Многословные связки.
            if (low == "нижнее" || low == "нижнеее") {
                if (i + 1 < lows.size && lows[i + 1].startsWith("подчерк")) i++
                out += Piece("_", Kind.SYM)
                i++
                continue
            }
            if (low == "дабл" && i + 1 < lows.size && lows[i + 1] == "ю") {
                out += Piece("w", Kind.TEXT)
                i += 2
                continue
            }
            if (low == "вэ" && i + 2 < lows.size && lows[i + 1] == "вэ" && lows[i + 2] == "вэ") {
                out += Piece("www", Kind.WWW)
                i += 3
                continue
            }
            if (low == "дабл" && i + 5 < lows.size &&
                lows[i + 1] == "ю" && lows[i + 2] == "дабл" && lows[i + 3] == "ю" && lows[i + 4] == "дабл" && lows[i + 5] == "ю") {
                out += Piece("www", Kind.WWW)
                i += 6
                continue
            }

            // Знаки и слова-символы.
            val sym = when (low) {
                "собака", "собачка", "собаку", "собаки", "собачкой", "собакой", "at", "эт", "ат" -> Piece("@", Kind.AT)
                "точка", "точку", "точки", "тчк", "dot", "дот" -> Piece(".", Kind.DOT)
                "подчеркивание", "подчеркиванием", "андерскор", "underscore" -> Piece("_", Kind.SYM)
                "дефис", "тире", "минус", "hyphen", "dash" -> Piece("-", Kind.SYM)
                "плюс", "plus" -> Piece("+", Kind.SYM)
                "слэш", "слеш", "дробь", "slash" -> Piece("/", Kind.SEP)
                "двоеточие", "colon" -> Piece(":", Kind.SEP)
                "вопросительный" -> Piece("?", Kind.SEP)
                "решетка", "хештег" -> Piece("#", Kind.SEP)
                else -> null
            }
            if (sym != null) { out += sym; i++; continue }

            // Токены-знаки от модели («@», «-», «_», «/», «:»).
            if (raw == "@") { out += Piece("@", Kind.AT); i++; continue }
            if (raw == "_") { out += Piece("_", Kind.SYM); i++; continue }
            if (raw == "-") { out += Piece("-", Kind.SYM); i++; continue }
            if (raw == "+") { out += Piece("+", Kind.SYM); i++; continue }
            if (raw == "/") { out += Piece("/", Kind.SEP); i++; continue }
            if (raw == ":") { out += Piece(":", Kind.SEP); i++; continue }

            // Числа словами («сорок семь» → 47).
            val num = RussianNumbers.parseAt(lows, i)
            if (num != null && !num.ordinal) {
                out += Piece(num.value.toString(), Kind.TEXT)
                i += num.count
                continue
            }
            if (raw.all { it.isDigit() }) {
                out += Piece(raw, Kind.TEXT)
                i++
                continue
            }

            // Токен с разделителями внутри («мэйл.ру», «zebbbro27@gmail.com»).
            if (raw.length > 1 && raw.any { it in DELIMS } && !isAsciiAddress(raw)) {
                val parts = raw.split(Regex("(?=[" + Regex.escape(DELIMS) + "])|(?<=[" + Regex.escape(DELIMS) + "])"))
                for (p in parts) {
                    if (p.isEmpty()) continue
                    if (p.length == 1 && p[0] in DELIMS) {
                        out += delimPiece(p[0])
                    } else {
                        out += mapSimple(p)
                    }
                }
                i++
                continue
            }

            out += mapSimple(raw)
            i++
        }
        return out
    }

    private fun delimPiece(c: Char): Piece = when (c) {
        '@' -> Piece("@", Kind.AT)
        '.' -> Piece(".", Kind.DOT)
        '_' -> Piece("_", Kind.SYM)
        '-' -> Piece("-", Kind.SYM)
        '+' -> Piece("+", Kind.SYM)
        else -> Piece(c.toString(), Kind.SYM)
    }

    private fun mapSimple(raw: String): Piece {
        val low = normWord(raw)
        if (low.isEmpty()) return Piece(raw, Kind.TEXT)
        if (low == "www" || low == "вв") return Piece("www", Kind.WWW)
        DOMAIN_WORDS[low]?.let { return Piece(it, Kind.TEXT) }
        LETTERS[low]?.let { return Piece(it, Kind.TEXT) }
        if (isAsciiAddress(raw)) return Piece(raw.lowercase(), Kind.TEXT)
        return Piece(translit(raw), Kind.TEXT)
    }

    private fun isAsciiAddress(s: String): Boolean =
        s.all { it.code in 0x21..0x7e && (it.isLetterOrDigit() || it in "@._+-/:?#=&%") }

    private fun translit(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            val l = ch.lowercaseChar()
            if (l in 'a'..'z' || l in '0'..'9' || l in DELIMS || l == '/' || l == ':' || l == '?' || l == '#' || l == '&' || l == '=') {
                sb.append(l)
            } else {
                TRANSLIT[l]?.let { sb.append(it) }
            }
        }
        return sb.toString()
    }

    private fun joinDomain(pieces: List<Piece>): String {
        if (pieces.isEmpty()) return ""
        val groups = ArrayList<MutableList<Piece>>()
        var cur = ArrayList<Piece>()
        for (p in pieces) {
            if (p.kind == Kind.DOT) {
                if (cur.isNotEmpty()) { groups.add(cur); cur = ArrayList() }
            } else cur.add(p)
        }
        if (cur.isNotEmpty()) groups.add(cur)
        if (groups.isEmpty()) return pieces.joinToString("") { pieceText(it) }
        return groups.joinToString(".") { joinLabel(it) }
    }

    private fun joinLabel(parts: List<Piece>): String {
        if (parts.isEmpty()) return ""
        if (parts.first().kind == Kind.WWW) {
            val rest = parts.drop(1)
            return if (rest.isEmpty()) "www" else "www." + joinLabel(rest)
        }
        val strs = parts.map { pieceText(it) }.filter { it.isNotEmpty() }
        if (strs.size >= 2) {
            val last = strs.last().lowercase()
            if (last in TLDS) {
                val before = strs.dropLast(1).joinToString("")
                if (before.isNotEmpty() && !before.endsWith(".") && !before.endsWith("@")) {
                    return before + "." + last
                }
            }
        }
        return strs.joinToString("")
    }

    private fun joinUrl(pieces: List<Piece>): String {
        val sb = StringBuilder()
        val run = ArrayList<Piece>()
        fun flush() {
            if (run.isEmpty()) return
            sb.append(joinDomain(run))
            run.clear()
        }
        for (p in pieces) {
            if (p.kind == Kind.SEP) {
                flush()
                sb.append(p.text)
            } else run.add(p)
        }
        flush()
        return sb.toString()
    }

    private fun pieceText(p: Piece): String = when (p.kind) {
        Kind.DOT -> "."
        else -> p.text
    }

    private fun normWord(w: String): String =
        w.trim { !it.isLetterOrDigit() }.lowercase().replace('ё', 'е')
}
