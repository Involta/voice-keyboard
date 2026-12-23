package com.involta.voice.fix

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Проверка конвертации (не тест модели): токены Kotlin-токенизатора совпадают с Python
 * (transformers) на фразах scripts/token-check.tsv. Нужен каталог модели вне git — иначе пропуск.
 */
class ByteBpeCheck {
    private val dir = File(System.getenv("VOICELAB_SAGE_DIR") ?: "E:/voicelab/models/sage-fredt5-distilled-95m")

    @Test
    fun tokensMatchPython() {
        val check = File(dir, "scripts/token-check.tsv")
        assumeTrue(check.isFile)
        val bpe = ByteBpe(File(dir, "onnx/tokens.txt").readLines(), File(dir, "onnx/merges.txt").readLines())
        val lines = check.readLines().filter { it.isNotBlank() }
        assertEquals(true, lines.size >= 20)
        for (line in lines) {
            val (json, ids) = line.split('\t')
            val text = com.involta.voice.words.MiniJson.parse(json) as String
            assertEquals(text, ids, bpe.encode(text).joinToString(" "))
            // Обратно — тот же текст (служебный <LM> пропускается).
            assertEquals(text, bpe.decode(bpe.encode(text)))
        }
    }
}
