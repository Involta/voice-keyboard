package com.involta.voice.setup

/** Шаги мастера первоначальной настройки. */
enum class SetupStep { ENABLE, SELECT, MIC, DOWNLOAD, DONE }

/**
 * Режим мастера: [FIRST] — первая настройка (все шаги и «Всё готово»); [REPAIR] — мастер уже
 * пройден, но клавиатуру выключили или выбрали другую, или не хватает файлов (обновление со сборки
 * с моделями в APK, новая версия файла в files.txt): только недостающие шаги, затем сразу настройки.
 */
enum class SetupMode { FIRST, REPAIR }

/**
 * Фактическое состояние телефона, по которому выбирается шаг мастера.
 * [micLater] — пользователь нажал «Позже» на шаге микрофона.
 * [filesReady] — нет недостающих файлов, которые можно скачать (см. [SetupManifest.ready]).
 */
data class SetupState(
    val enabled: Boolean,
    val selected: Boolean,
    val mic: Boolean,
    val micLater: Boolean,
    val filesReady: Boolean,
)

object SetupFlow {
    /** Сегментов прогресса сверху (как в сторис): по одному на шаги 1–4. */
    const val SEGMENTS = 4

    /** Заполнение сегмента текущего шага. */
    const val CURRENT = 0.45f

    /** Первый невыполненный шаг; всё выполнено — [SetupStep.DONE]. */
    fun step(s: SetupState): SetupStep = when {
        !s.enabled -> SetupStep.ENABLE
        !s.selected -> SetupStep.SELECT
        !s.mic && !s.micLater -> SetupStep.MIC
        !s.filesReady -> SetupStep.DOWNLOAD
        else -> SetupStep.DONE
    }

    /** Шаги первой настройки с сегментами (у «Всё готово» сегмента нет). */
    val FIRST_PLAN: List<SetupStep> = listOf(SetupStep.ENABLE, SetupStep.SELECT, SetupStep.MIC, SetupStep.DOWNLOAD)

    /**
     * Нужен ли мастер при запуске (и при возврате на экран настроек): не пройден — [SetupMode.FIRST];
     * пройден, но клавиатура не включена или не выбрана или не хватает файлов ([filesReady]) —
     * [SetupMode.REPAIR]; иначе null.
     */
    fun mode(setupDone: Boolean, enabled: Boolean, selected: Boolean, filesReady: Boolean = true): SetupMode? = when {
        !setupDone -> SetupMode.FIRST
        !enabled || !selected || !filesReady -> SetupMode.REPAIR
        else -> null
    }

    /**
     * Шаги починки по состоянию на её начало: не включена — включение и выбор; не выбрана — выбор;
     * нет разрешения на микрофон — микрофон («Позже» из первой настройки не учитывается).
     * [plan] — уже идущая починка: шаги только добавляются (выключили клавиатуру посреди
     * починки), чтобы число сегментов не прыгало вниз.
     */
    fun repairPlan(s: SetupState, plan: List<SetupStep> = emptyList()): List<SetupStep> {
        val add = buildSet {
            if (!s.enabled) add(SetupStep.ENABLE)
            if (!s.enabled || !s.selected) add(SetupStep.SELECT)
            if (!s.mic) add(SetupStep.MIC)
            // Не хватает файлов — загрузка только недостающих (сборка 306).
            if (!s.filesReady) add(SetupStep.DOWNLOAD)
        }
        return (plan + add).distinct().sortedBy { it.ordinal }
    }

    /**
     * Текущий шаг починки: первый невыполненный из [plan]. [micLater] — «Позже» в этой починке.
     * null — всё сделано, мастер закрывается и открываются настройки.
     */
    fun repairStep(plan: List<SetupStep>, s: SetupState, micLater: Boolean): SetupStep? = plan.firstOrNull { step ->
        when (step) {
            SetupStep.ENABLE -> !s.enabled
            SetupStep.SELECT -> !s.selected
            SetupStep.MIC -> !s.mic && !micLater
            SetupStep.DOWNLOAD -> !s.filesReady
            else -> false
        }
    }

    /** Заполнение сегментов 0..1: пройденные целиком, текущий — [CURRENT], следующие пустые. */
    fun segments(step: SetupStep): List<Float> = segments(FIRST_PLAN, step)

    /** То же для произвольного списка шагов: по сегменту на шаг; [step] не из списка — всё пройдено. */
    fun segments(plan: List<SetupStep>, step: SetupStep?): List<Float> {
        val at = plan.indexOf(step)
        return List(plan.size) { i ->
            when {
                at < 0 || i < at -> 1f
                i == at -> CURRENT
                else -> 0f
            }
        }
    }

    /** «200 из 429 МБ» (МБ — миллион байт, округление). */
    fun sizeText(done: Long, total: Long): String = "${mb(done)} из ${mb(total)} МБ"

    /** Проценты, без округления вверх: 100% — только когда всё загружено. */
    fun percent(done: Long, total: Long): Int =
        if (total <= 0) 100 else (done.coerceIn(0, total) * 100 / total).toInt()

    /** Мегабайты (миллион байт), с округлением. */
    fun mb(bytes: Long): Long = (bytes + 500_000) / 1_000_000
}
