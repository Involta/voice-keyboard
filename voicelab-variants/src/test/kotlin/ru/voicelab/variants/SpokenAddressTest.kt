package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpokenAddressTest {
    @Test
    fun exampleFromUser() {
        assertEquals("dench47@mail.ru", SpokenAddress.convert("денч сорок семь собака мэйл ру", AddressKind.EMAIL))
        assertEquals("dench47@mail.ru", SpokenAddress.convert("денч сорок семь собака мейл ру", AddressKind.EMAIL))
        assertEquals("dench47@mail.ru", SpokenAddress.convert("денч сорок семь собака мэйл точка ру", AddressKind.EMAIL))
    }

    @Test
    fun spelledAbracadabra() {
        assertEquals(
            "zebbbro27@gmail.com",
            SpokenAddress.convert("зет и би би би ар о двадцать семь собака джимейл ком", AddressKind.EMAIL),
        )
        assertEquals(
            "zebbbro27@gmail.com",
            SpokenAddress.convert("зет и би би би ар о двадцать семь собака gmail com", AddressKind.EMAIL),
        )
        assertEquals(
            "zebbbro27@gmail.com",
            SpokenAddress.convert("zebbbro27@gmail.com", AddressKind.EMAIL),
        )
        assertEquals(
            "zebbbro27@gmail.com",
            SpokenAddress.convert("зебббро двадцать семь собака джимейл ком", AddressKind.EMAIL),
        )
    }

    @Test
    fun underscoreAndDot() {
        assertEquals("ivan_petrov@mail.ru", SpokenAddress.convert("иван нижнее подчёркивание петров собака мэйл ру", AddressKind.EMAIL))
        assertEquals("ivan_petrov@mail.ru", SpokenAddress.convert("иван нижнее петров собака мэйл ру", AddressKind.EMAIL))
        assertEquals("ivan_petrov@mail.ru", SpokenAddress.convert("иван подчеркивание петров собака мэйл ру", AddressKind.EMAIL))
        assertEquals("mariya.ivanova@yandex.ru", SpokenAddress.convert("мария точка иванова собака яндекс ру", AddressKind.EMAIL))
        assertEquals("ivan-petrov@mail.ru", SpokenAddress.convert("иван дефис петров собака мэйл ру", AddressKind.EMAIL))
    }

    @Test
    fun modelPunctuationIsDropped() {
        assertEquals("dench47@mail.ru", SpokenAddress.convert("Деньч, 47, собака мэйл. ру", AddressKind.EMAIL))
        assertEquals("dench47@mail.ru", SpokenAddress.convert("Денч, 47, собака mail.ru.", AddressKind.EMAIL))
        assertEquals("thearr27@gmail.com", SpokenAddress.convert("The arr 27 собака gmail com.", AddressKind.EMAIL))
    }

    @Test
    fun urls() {
        assertEquals("mail.ru", SpokenAddress.convert("мэйл ру", AddressKind.URL))
        assertEquals("site.ru/katalog", SpokenAddress.convert("сайт точка ру слэш каталог", AddressKind.URL))
        assertEquals("www.site.ru", SpokenAddress.convert("вэ вэ вэ сайт ру", AddressKind.URL))
        assertEquals("www.site.ru", SpokenAddress.convert("ВВ сайт.ру.", AddressKind.URL))
        assertEquals("https://mail.ru", SpokenAddress.convert("эйч ти ти пи эс двоеточие слэш слэш мэйл ру", AddressKind.URL))
    }

    @Test
    fun fieldTypes() {
        assertEquals(AddressKind.EMAIL, AddressKind.of(0x1 or 0x20))
        assertEquals(AddressKind.EMAIL, AddressKind.of(0x1 or 0xd0))
        assertEquals(AddressKind.URL, AddressKind.of(0x1 or 0x10))
        assertNull(AddressKind.of(0x1))
        assertNull(AddressKind.of(0x1 or 0x80))
        assertNull(AddressKind.of(0x2))
    }

    @Test
    fun preservesSurroundingSpaces() {
        assertEquals(" dench47@mail.ru ", SpokenAddress.convert(" денч сорок семь собака мэйл ру ", AddressKind.EMAIL))
    }
}
