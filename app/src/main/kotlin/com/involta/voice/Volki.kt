package com.involta.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import android.graphics.fonts.FontVariationAxis
import android.os.Build
import android.util.Log
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/**
 * Единственный шрифт текста приложения и клавиатуры — Involta Volki (© 2026 Involta, SIL OFL 1.1):
 * Regular, Medium, SemiBold, Bold из assets/fonts (скачивается при сборке, сверка с SHA256SUMS Volki —
 * tools/fetch-volki.sh). Знак, которого нет в Volki, берётся из Inter Regular (© The Inter Project Authors,
 * SIL OFL 1.1; оригинальный файл релиза Inter 4.1, tools/font/Inter-Regular.ttf, размер не подгоняется):
 * это запасной шрифт каждого начертания.
 *
 * API 29+ — [Typeface.CustomFallbackBuilder]; API 26–28 — тот же запасной шрифт через скрытый
 * android.graphics.FontFamily (так же делает androidx TypefaceCompat). Поэтому один [Typeface]
 * годится везде: Canvas, StaticLayout, EditText, Compose ([family]). Последним в цепочке Android всегда
 * ставит системный шрифт — его не убрать; до него доходят только знаки вне Volki и Inter (эмодзи,
 * другие письменности в набранном тексте). Сборка проверяет, что шрифты в APK (app/build.gradle.kts).
 */
object Volki {
    enum class Weight(val file: String, val compose: FontWeight) {
        Regular("InvoltaVolki-Regular.ttf", FontWeight.Normal),
        Medium("InvoltaVolki-Medium.ttf", FontWeight.Medium),
        SemiBold("InvoltaVolki-SemiBold.ttf", FontWeight.SemiBold),
        Bold("InvoltaVolki-Bold.ttf", FontWeight.Bold),
    }

    /** Запасной шрифт: знаки, которых нет в Volki. */
    const val INTER = "fonts/Inter-Regular.ttf"

    private val typefaces = HashMap<Weight, Typeface>()
    @Volatile private var family: FontFamily? = null

    /** false — запасной Inter не подключился (см. лог), знаки вне Volki рисует система. */
    @Volatile var withInter: Boolean = true
        private set

    /** Начертание для View и Canvas: Volki с запасным Inter. */
    fun typeface(context: Context, weight: Weight = Weight.Regular): Typeface = synchronized(typefaces) {
        typefaces.getOrPut(weight) { load(context.applicationContext.assets, "fonts/" + weight.file) }
    }

    /** Семейство для Compose: жирность текста выбирает начертание (400, 500, 600, 700), у каждого запасной Inter. */
    fun family(context: Context): FontFamily = family ?: synchronized(this) {
        family ?: FontFamily(Weight.entries.map { Loaded(it.compose, typeface(context, it)) }).also { family = it }
    }

    private fun load(assets: AssetManager, path: String): Typeface {
        runCatching {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Без setSystemFallback: системный запасной Android всё равно добавляет сам (sans-serif).
                Typeface.CustomFallbackBuilder(family29(assets, path)).addCustomFallback(family29(assets, INTER)).build()
            } else {
                Legacy.create(assets, listOf(path, INTER))
            }
        }.onFailure { Log.w("Volki", "no Inter fallback for $path", it) }
        withInter = false
        return Typeface.createFromAsset(assets, path)
    }

    private fun family29(assets: AssetManager, path: String) =
        android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(assets, path).build()).build()

    /** API 26–28: семейства шрифтов из assets одной цепочкой (скрытый API, как в androidx TypefaceCompatApi26/28Impl). */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi")
    private object Legacy {
        fun create(assets: AssetManager, paths: List<String>): Typeface {
            val familyClass = Class.forName("android.graphics.FontFamily")
            val int = Int::class.javaPrimitiveType
            val add = familyClass.getMethod("addFontFromAssetManager", AssetManager::class.java, String::class.java,
                int, Boolean::class.javaPrimitiveType, int, int, int, Array<FontVariationAxis>::class.java)
            val freeze = familyClass.getMethod("freeze")
            val families = java.lang.reflect.Array.newInstance(familyClass, paths.size)
            paths.forEachIndexed { i, path ->
                val f = familyClass.getConstructor().newInstance()
                // cookie 0, из assets, ttc 0, жирность и наклон — из таблиц шрифта (-1).
                check(add.invoke(f, assets, path, 0, true, 0, -1, -1, null) == true) { "addFont $path" }
                check(freeze.invoke(f) == true) { "freeze $path" }
                java.lang.reflect.Array.set(families, i, f)
            }
            val tf = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // API 28 требует имя системного запасного семейства.
                Typeface::class.java.getDeclaredMethod("createFromFamiliesWithDefault", families.javaClass, String::class.java, int, int)
                    .apply { isAccessible = true }.invoke(null, families, "sans-serif", -1, -1)
            } else {
                Typeface::class.java.getDeclaredMethod("createFromFamiliesWithDefault", families.javaClass, int, int)
                    .apply { isAccessible = true }.invoke(null, families, -1, -1)
            }
            return tf as Typeface
        }
    }

    /** Начертание Compose — готовый [Typeface] (с запасным Inter), а не файл: Compose его не пересобирает. */
    private class Loaded(override val weight: FontWeight, val typeface: Typeface) :
        AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
        override val style: FontStyle = FontStyle.Normal
    }

    private object Loader : AndroidFont.TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface = (font as Loaded).typeface
        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface = (font as Loaded).typeface
    }
}

/** Типографика Material на Volki: размеры и жирность — по умолчанию Material, меняется только шрифт. */
fun volkiTypography(family: FontFamily): androidx.compose.material3.Typography {
    val t = androidx.compose.material3.Typography()
    return t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = family),
        displayMedium = t.displayMedium.copy(fontFamily = family),
        displaySmall = t.displaySmall.copy(fontFamily = family),
        headlineLarge = t.headlineLarge.copy(fontFamily = family),
        headlineMedium = t.headlineMedium.copy(fontFamily = family),
        headlineSmall = t.headlineSmall.copy(fontFamily = family),
        titleLarge = t.titleLarge.copy(fontFamily = family),
        titleMedium = t.titleMedium.copy(fontFamily = family),
        titleSmall = t.titleSmall.copy(fontFamily = family),
        bodyLarge = t.bodyLarge.copy(fontFamily = family),
        bodyMedium = t.bodyMedium.copy(fontFamily = family),
        bodySmall = t.bodySmall.copy(fontFamily = family),
        labelLarge = t.labelLarge.copy(fontFamily = family),
        labelMedium = t.labelMedium.copy(fontFamily = family),
        labelSmall = t.labelSmall.copy(fontFamily = family),
    )
}
