package com.involta.voice.setup

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupFlowTest {
    private fun state(enabled: Boolean = true, selected: Boolean = true, mic: Boolean = true, later: Boolean = false, files: Boolean = true) =
        SetupState(enabled, selected, mic, later, files)

    @Test
    fun firstUnfinishedStep() {
        assertEquals(SetupStep.ENABLE, SetupFlow.step(state(enabled = false, selected = false, mic = false, files = false)))
        assertEquals(SetupStep.SELECT, SetupFlow.step(state(selected = false, mic = false, files = false)))
        assertEquals(SetupStep.MIC, SetupFlow.step(state(mic = false, files = false)))
        assertEquals(SetupStep.DOWNLOAD, SetupFlow.step(state(files = false)))
        assertEquals(SetupStep.DONE, SetupFlow.step(state()))
    }

    /** Выключили клавиатуру в системе после выбора — снова первый шаг. */
    @Test
    fun disabledWinsOverEverything() {
        assertEquals(SetupStep.ENABLE, SetupFlow.step(state(enabled = false)))
        assertEquals(SetupStep.ENABLE, SetupFlow.step(state(enabled = false, selected = true, mic = true)))
    }

    /** Выбрана другая клавиатура — шаг 2, даже если микрофон и файлы готовы. */
    @Test
    fun otherKeyboardSelected() {
        assertEquals(SetupStep.SELECT, SetupFlow.step(state(selected = false)))
    }

    /** «Позже» на микрофоне — дальше, к загрузке или к «Всё готово». */
    @Test
    fun micLater() {
        assertEquals(SetupStep.DOWNLOAD, SetupFlow.step(state(mic = false, later = true, files = false)))
        assertEquals(SetupStep.DONE, SetupFlow.step(state(mic = false, later = true)))
    }

    /** Файлы уже в APK — шаг загрузки пропускается: после микрофона сразу «Всё готово». */
    @Test
    fun filesInApkSkipDownload() {
        assertEquals(SetupStep.DONE, SetupFlow.step(state(files = true)))
    }

    @Test
    fun storySegments() {
        val c = SetupFlow.CURRENT
        assertEquals(listOf(c, 0f, 0f, 0f), SetupFlow.segments(SetupStep.ENABLE))
        assertEquals(listOf(1f, c, 0f, 0f), SetupFlow.segments(SetupStep.SELECT))
        assertEquals(listOf(1f, 1f, c, 0f), SetupFlow.segments(SetupStep.MIC))
        assertEquals(listOf(1f, 1f, 1f, c), SetupFlow.segments(SetupStep.DOWNLOAD))
        assertEquals(listOf(1f, 1f, 1f, 1f), SetupFlow.segments(SetupStep.DONE))
    }

    /** Нужен ли мастер при запуске: все сочетания. */
    @Test
    fun modeAtLaunch() {
        for (done in listOf(false, true)) for (enabled in listOf(false, true)) for (selected in listOf(false, true)) for (files in listOf(false, true)) {
            val expected = when {
                !done -> SetupMode.FIRST
                !enabled || !selected || !files -> SetupMode.REPAIR
                else -> null
            }
            assertEquals("done=$done enabled=$enabled selected=$selected files=$files", expected, SetupFlow.mode(done, enabled, selected, files))
        }
    }

    @Test
    fun repairPlans() {
        val s = SetupStep.ENABLE; val sel = SetupStep.SELECT; val mic = SetupStep.MIC
        assertEquals(listOf(s, sel), SetupFlow.repairPlan(state(enabled = false, selected = false)))
        assertEquals(listOf(sel), SetupFlow.repairPlan(state(selected = false)))
        assertEquals(listOf(s, sel, mic), SetupFlow.repairPlan(state(enabled = false, selected = false, mic = false)))
        assertEquals(listOf(sel, mic), SetupFlow.repairPlan(state(selected = false, mic = false)))
        // «Позже» из первой настройки не мешает спросить микрофон снова, если разрешения нет.
        assertEquals(listOf(sel, mic), SetupFlow.repairPlan(state(selected = false, mic = false, later = true)))
        // Не хватает файлов (обновление со сборки с моделями в APK) — загрузка; «Всё готово» в починке нет.
        assertEquals(listOf(sel, SetupStep.DOWNLOAD), SetupFlow.repairPlan(state(selected = false, files = false)))
        assertEquals(listOf(SetupStep.DOWNLOAD), SetupFlow.repairPlan(state(files = false)))
    }

    /** Починка идёт по шагам подряд и заканчивается (null — сразу настройки). */
    @Test
    fun repairWalk() {
        val plan = SetupFlow.repairPlan(state(enabled = false, selected = false, mic = false))
        assertEquals(SetupStep.ENABLE, SetupFlow.repairStep(plan, state(enabled = false, selected = false, mic = false), false))
        assertEquals(SetupStep.SELECT, SetupFlow.repairStep(plan, state(selected = false, mic = false), false))
        assertEquals(SetupStep.MIC, SetupFlow.repairStep(plan, state(mic = false), false))
        assertEquals(null, SetupFlow.repairStep(plan, state(mic = false), true))
        assertEquals(null, SetupFlow.repairStep(plan, state(), false))
        // Только выбор: после выбора — настройки.
        val only = SetupFlow.repairPlan(state(selected = false))
        assertEquals(SetupStep.SELECT, SetupFlow.repairStep(only, state(selected = false), false))
        assertEquals(null, SetupFlow.repairStep(only, state(), false))
        // Только загрузка: пока файлов нет — шаг загрузки, скачано — настройки.
        val download = SetupFlow.repairPlan(state(files = false))
        assertEquals(SetupStep.DOWNLOAD, SetupFlow.repairStep(download, state(files = false), false))
        assertEquals(null, SetupFlow.repairStep(download, state(), false))
    }

    /** Выключили клавиатуру посреди починки «только выбор» — добавляется включение, сегментов больше. */
    @Test
    fun repairPlanGrows() {
        val only = SetupFlow.repairPlan(state(selected = false))
        val grown = SetupFlow.repairPlan(state(enabled = false, selected = false), only)
        assertEquals(listOf(SetupStep.ENABLE, SetupStep.SELECT), grown)
        assertEquals(SetupStep.ENABLE, SetupFlow.repairStep(grown, state(enabled = false, selected = false), false))
        // Сделанные шаги не выпадают: число сегментов не уменьшается.
        assertEquals(grown, SetupFlow.repairPlan(state(), grown))
    }

    /** Сегментов — по числу шагов починки. */
    @Test
    fun repairSegments() {
        val c = SetupFlow.CURRENT
        val plan = listOf(SetupStep.ENABLE, SetupStep.SELECT)
        assertEquals(listOf(c, 0f), SetupFlow.segments(plan, SetupStep.ENABLE))
        assertEquals(listOf(1f, c), SetupFlow.segments(plan, SetupStep.SELECT))
        assertEquals(listOf(1f, 1f), SetupFlow.segments(plan, null))
        assertEquals(listOf(c), SetupFlow.segments(listOf(SetupStep.SELECT), SetupStep.SELECT))
        assertEquals(listOf(1f, 1f, c), SetupFlow.segments(listOf(SetupStep.ENABLE, SetupStep.SELECT, SetupStep.MIC), SetupStep.MIC))
        assertEquals(4, SetupFlow.segments(SetupStep.ENABLE).size)
    }

    @Test
    fun progressText() {
        assertEquals("200 из 429 МБ", SetupFlow.sizeText(200_000_000, 428_769_455))
        assertEquals(46, SetupFlow.percent(200_000_000, 428_769_455))
        assertEquals(99, SetupFlow.percent(428_769_454, 428_769_455))
        assertEquals(100, SetupFlow.percent(428_769_455, 428_769_455))
        assertEquals(0, SetupFlow.percent(0, 428_769_455))
    }
}
