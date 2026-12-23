package com.involta.voice.gesture

/**
 * Удалить строку после свайпа влево или вернуть её (SwipeToDelete, сборка 309): удаляется, если
 * сдвиг больше половины ширины строки, или если палец отпущен на быстром движении влево —
 * как SwipeToDismissBox в Material 3 (Compose): порог скорости 125 dp/с и минимальный сдвиг
 * 56 dp, чтобы случайный рывок на месте строку не удалял.
 */
object SwipeDelete {
    /** Скорость влево при отпускании, dp/с: быстрее — удалить (Material 3 SwipeToDismissBox, 125 dp/с). */
    const val VELOCITY_DP = 125f

    /** Минимальный сдвиг для удаления по скорости, dp (позиционный порог SwipeToDismissBox, 56 dp). */
    const val MIN_SHIFT_DP = 56f

    /** Меньше стольких точек за жест — скорость трекера ненадёжна, берётся средняя. */
    const val MIN_POINTS = 4

    /**
     * Скорость пальца при отпускании, px/с (влево — отрицательная) (сборка 310). [trackerVx] —
     * VelocityTracker, кормится с момента касания; [points] — сколько точек он получил за жест.
     * Быстрый свайп даёт 1–3 точки, и трекер может вернуть ≈0 — тогда средняя: [dxPx] (от касания
     * до отпускания) за [durationMs]. При достаточном числе точек — трекер как есть: 0 значит, палец
     * остановился перед отпусканием (медленный свайп возвращает строку).
     */
    fun releaseVelocity(trackerVx: Float, points: Int, dxPx: Float, durationMs: Long): Float {
        if (points >= MIN_POINTS) return trackerVx
        if (durationMs <= 0L) return trackerVx
        val average = dxPx / (durationMs / 1000f)
        // Из двух — та, что быстрее в сторону движения.
        return if (kotlin.math.abs(average) > kotlin.math.abs(trackerVx)) average else trackerVx
    }

    /**
     * [shiftPx] — сдвиг строки влево (≥ 0), [widthPx] — ширина строки, [velocityXPx] — скорость
     * пальца при отпускании по оси X, px/с (влево — отрицательная), [density] — px на dp.
     */
    fun shouldDelete(shiftPx: Float, widthPx: Float, velocityXPx: Float, density: Float): Boolean {
        if (widthPx <= 0f || shiftPx <= 0f) return false
        if (shiftPx > widthPx / 2f) return true
        val left = -velocityXPx
        return left >= VELOCITY_DP * density && shiftPx >= MIN_SHIFT_DP * density
    }
}
