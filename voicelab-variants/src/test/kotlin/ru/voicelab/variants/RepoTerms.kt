package ru.voicelab.variants

import java.io.File

/** Словарь терминов из репозитория (tools/dict): в APK и ресурсах модуля его нет (сборка 323). */
internal fun repoTermsFile(): File = generateSequence(File("").absoluteFile) { it.parentFile }
    .map { File(it, "tools/dict/terms_dictionary-v1.txt") }.first { it.isFile }

internal fun repoTerms(): TermDictionary = TermDictionary.parse(repoTermsFile().readText(Charsets.UTF_8))
