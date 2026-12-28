package com.involta.voice.dictation

import com.involta.voice.words.EditJournal

/**
 * Отмена в редакторе голосового ввода — одна на всё: набор, диктовка, барабан. Пока открыт редактор,
 * клавиатура ведёт в его поле этот журнал вместо своего; свайпы влево и вправо — отменить и вернуть.
 * Только главный поток.
 */
class DraftUndo(
    /** Идёт запись: правки с клавиатуры — часть диктовки, она отменяется целиком. */
    val recording: () -> Boolean,
    /** Перед отменой или возвратом (true — отмена): редактор завершает начатую замену слова. */
    val before: (undo: Boolean) -> Unit,
) {
    val journal = EditJournal()

    companion object {
        /** Открытый редактор; null — его нет. */
        var current: DraftUndo? = null
    }
}
