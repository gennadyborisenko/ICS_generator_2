package com.example.icsgenerator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IcsTextProcessorTest {

    private val validMultiline = """
        BEGIN:VCALENDAR
        VERSION:2.0
        PRODID:-//Test//RU
        BEGIN:VEVENT
        UID:test-1@example
        DTSTAMP:20261115T120000Z
        DTSTART;TZID=Europe/Moscow:20261116T132500
        DTEND;TZID=Europe/Moscow:20261116T142500
        SUMMARY:Хоккей: лед
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()

    @Test
    fun `valid multiline text passes and counts events`() {
        val result = IcsTextProcessor.normalize(validMultiline)
        assertEquals(1, result.eventCount)
        assertTrue(result.content.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(result.content.endsWith("END:VCALENDAR\r\n"))
        assertTrue(result.content.contains("SUMMARY:Хоккей: лед"))
    }

    @Test
    fun `flattened single line text is restored`() {
        val flat = validMultiline.replace("\n", " ")
        val result = IcsTextProcessor.normalize(flat)
        assertEquals(1, result.eventCount)
        assertTrue(result.content.contains("\r\nSUMMARY:Хоккей: лед\r\n"))
        assertTrue(result.content.contains("\r\nDTSTART;TZID=Europe/Moscow:20261116T132500\r\n"))
    }

    @Test
    fun `user hockey schedule example with seven events`() {
        val flat = "BEGIN:VCALENDAR VERSION:2.0 PRODID:-//Hockey Schedule//RU CALSCALE:GREGORIAN " +
            "METHOD:PUBLISH X-WR-CALNAME:Хоккей — расписание (16-22 ноября 2026) X-WR-TIMEZONE:Europe/Moscow " +
            "BEGIN:VTIMEZONE TZID:Europe/Moscow BEGIN:STANDARD DTSTART:19700101T000000 " +
            "TZOFFSETFROM:+0300 TZOFFSETTO:+0300 TZNAME:MSK END:STANDARD END:VTIMEZONE " +
            "BEGIN:VEVENT UID:hockey-20261116-1325@schedule DTSTAMP:20261115T120000Z " +
            "DTSTART;TZID=Europe/Moscow:20261116T132500 DTEND;TZID=Europe/Moscow:20261116T142500 " +
            "SUMMARY:Хоккей: лед DESCRIPTION:Понедельник\\, 16.11.2026 STATUS:CONFIRMED TRANSP:OPAQUE SEQUENCE:0 END:VEVENT " +
            "BEGIN:VEVENT UID:hockey-20261117-1310@schedule DTSTAMP:20261115T120000Z " +
            "DTSTART;TZID=Europe/Moscow:20261117T131000 DTEND;TZID=Europe/Moscow:20261117T141000 " +
            "SUMMARY:Хоккей: лед DESCRIPTION:Вторник\\, 17.11.2026 STATUS:CONFIRMED TRANSP:OPAQUE SEQUENCE:0 END:VEVENT " +
            "BEGIN:VEVENT UID:hockey-20261117-1425@schedule DTSTAMP:20261115T120000Z " +
            "DTSTART;TZID=Europe/Moscow:20261117T142500 DTEND;TZID=Europe/Moscow:20261117T152500 " +
            "SUMMARY:Хоккей: ОФП DESCRIPTION:Вторник\\, 17.11.2026 STATUS:CONFIRMED TRANSP:OPAQUE SEQUENCE:0 END:VEVENT " +
            "BEGIN:VEVENT UID:hockey-20261118-1340@schedule DTSTAMP:20261115T120000Z " +
            "DTSTART;TZID=Europe/Moscow:20261118T134000 DTEND;TZID=Europe/Moscow:20261118T144000 " +
            "SUMMARY:Хоккей: лед DESCRIPTION:Среда\\, 18.11.2026 STATUS:CONFIRMED TRANSP:OPAQUE SEQUENCE:0 END:VEVENT " +
            "BEGIN:VEVENT UID:hockey-20261119-1340@schedule DTSTAMP:20261115T120000Z " +
            "DTSTART;TZID=Europe/Moscow:20261119T134000 DTEND;TZID=Europe/Moscow:20261119T144000 " +
            "SUMMARY:Хоккей: лед DESCRIPTION:Четверг\\, 19.11.2026 STATUS:CONFIRMED TRANSP:OPAQUE SEQUENCE:0 END:VEVENT " +
            "BEGIN:VEVENT UID:hockey-20261119-1500@schedule DTSTAMP:20261115T120000Z " +
            "DTSTART;TZID=Europe/Moscow:20261119T150000 DTEND;TZID=Europe/Moscow:20261119T160000 " +
            "SUMMARY:Хоккей: ОФП DESCRIPTION:Четверг\\, 19.11.2026 STATUS:CONFIRMED TRANSP:OPAQUE SEQUENCE:0 END:VEVENT " +
            "BEGIN:VEVENT UID:hockey-20261120-0630@schedule DTSTAMP:20261115T120000Z " +
            "DTSTART;TZID=Europe/Moscow:20261120T063000 DTEND;TZID=Europe/Moscow:20261120T074500 " +
            "SUMMARY:Хоккей: лед DESCRIPTION:Пятница\\, 20.11.2026 (утренняя тренировка) " +
            "STATUS:CONFIRMED TRANSP:OPAQUE SEQUENCE:0 END:VEVENT END:VCALENDAR"

        val result = IcsTextProcessor.normalize(flat)
        assertEquals(7, result.eventCount)
        assertTrue(result.content.contains("X-WR-CALNAME:Хоккей — расписание (16-22 ноября 2026)"))
        assertTrue(result.content.contains("BEGIN:VTIMEZONE\r\n"))
        assertTrue(result.content.contains("DESCRIPTION:Понедельник\\, 16.11.2026"))
        assertTrue(result.content.contains("UID:hockey-20261120-0630@schedule"))
    }

    @Test
    fun `folded lines are unfolded`() {
        val folded = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\n" +
            "UID:f-1@example\r\nDTSTAMP:20261115T120000Z\r\n" +
            "DTSTART:20261116T132500Z\r\nSUMMARY:Очень длинное назва\r\n ние события\r\n" +
            "END:VEVENT\r\nEND:VCALENDAR"
        val result = IcsTextProcessor.normalize(folded)
        assertTrue(result.content.contains("SUMMARY:Очень длинное название события"))
    }

    @Test
    fun `missing uid and dtstamp are added`() {
        val noUid = "BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VEVENT\n" +
            "DTSTART:20261116T132500Z\nSUMMARY:Без UID\nEND:VEVENT\nEND:VCALENDAR"
        val result = IcsTextProcessor.normalize(noUid)
        assertTrue(result.content.contains("UID:"))
        assertTrue(result.content.contains("DTSTAMP:"))
    }

    @Test
    fun `missing version is added`() {
        val noVersion = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nUID:x@y\nDTSTAMP:20261115T120000Z\n" +
            "DTSTART:20261116T132500Z\nEND:VEVENT\nEND:VCALENDAR"
        val result = IcsTextProcessor.normalize(noVersion)
        assertTrue(result.content.contains("\r\nVERSION:2.0\r\n"))
    }

    @Test(expected = IcsFormatException::class)
    fun `empty input throws`() {
        IcsTextProcessor.normalize("   ")
    }

    @Test(expected = IcsFormatException::class)
    fun `text without vcalendar throws`() {
        IcsTextProcessor.normalize("Просто какой-то текст без календаря")
    }

    @Test(expected = IcsFormatException::class)
    fun `unclosed event throws`() {
        IcsTextProcessor.normalize(
            "BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VEVENT\nUID:x@y\n" +
                "DTSTART:20261116T132500Z\nEND:VCALENDAR"
        )
    }

    @Test(expected = IcsFormatException::class)
    fun `event without dtstart throws`() {
        IcsTextProcessor.normalize(
            "BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VEVENT\nUID:x@y\n" +
                "SUMMARY:Без даты\nEND:VEVENT\nEND:VCALENDAR"
        )
    }

    @Test(expected = IcsFormatException::class)
    fun `no events throws`() {
        IcsTextProcessor.normalize("BEGIN:VCALENDAR\nVERSION:2.0\nEND:VCALENDAR")
    }

    @Test
    fun `long lines are folded with continuation space`() {
        val longSummary = "X".repeat(200)
        val text = "BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VEVENT\nUID:x@y\n" +
            "DTSTAMP:20261115T120000Z\nDTSTART:20261116T132500Z\n" +
            "SUMMARY:$longSummary\nEND:VEVENT\nEND:VCALENDAR"
        val result = IcsTextProcessor.normalize(text)
        // Ни одна физическая строка не длиннее 75 октетов (74 + запас), продолжение с пробела
        result.content.split("\r\n").forEach { assertTrue(it.length <= 75) }
        assertTrue(result.content.contains("\r\n "))
        // После разворачивания исходное значение восстанавливается
        val unfolded = result.content.replace("\r\n ", "")
        assertTrue(unfolded.contains("SUMMARY:$longSummary"))
    }
}
