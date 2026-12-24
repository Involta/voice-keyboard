package com.involta.voice.words

/** Справка экрана «Выученное клавиатурой» (кнопка «?»). */
object LearnedHelp {
    fun parts(): List<HelpText.Part> = listOf(
        HelpText.Part("Как клавиатура учится", HelpText.Style.TITLE),
        HelpText.Part("• Отменили одно и то же исправление дважды — клавиатура запомнит ваше слово и больше его не тронет.", HelpText.Style.BULLET),
        HelpText.Part("• Отменить замену: свайп влево по клавиатуре — до неё или сразу после.", HelpText.Style.BULLET),
        HelpText.Part("• Выбрали слово в подсказках — клавиатура запомнит, что вы имели в виду, и в следующий раз исправит сама.", HelpText.Style.BULLET),
        HelpText.Part("• Написали новое слово ${Learned.MIN_COUNT} раза — оно станет вашим.", HelpText.Style.BULLET),
        HelpText.Part("Пароли и адреса не запоминаются. Свайп влево — удалить.", HelpText.Style.TEXT),
    )
}
