package com.example.icsgenerator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IcsBuilderTest {

    @Test
    fun `escape text per rfc5545`() {
        assertEquals("a\\,b\\;c\\\\d\\ne", IcsBuilder.escapeText("a,b;c;d\ne"))
    }

    @Test
    fun `build contains required properties`() {
        val event = CalendarEvent(
            title = "Встреча, с \"кавычками\"; точка",
            description = "Описание",
            location = "Москва",
            startMillis = 1_767_225_600_000L,
            endMillis = 1_767_229_200_000L,
            isAllDay = false
        )
        val ics = IcsBuilder.build(event)
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.contains("BEGIN:VEVENT"))
        assertTrue(ics.contains("END:VEVENT"))
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"))
        assertTrue(ics.contains("SUMMARY:"))
        assertTrue(ics.contains("DTSTART;TZID="))
        assertTrue(ics.contains("DTEND;TZID="))
    }

    @Test
    fun `all day event uses date values`() {
        val event = CalendarEvent(
            title = "Праздник",
            description = "",
            location = "",
            startMillis = System.currentTimeMillis(),
            endMillis = System.currentTimeMillis(),
            isAllDay = true
        )
        val ics = IcsBuilder.build(event)
        assertTrue(ics.contains("DTSTART;VALUE=DATE:"))
        assertTrue(ics.contains("DTEND;VALUE=DATE:"))
    }

    @Test
    fun `alarm added when reminder set`() {
        val event = CalendarEvent(
            title = "Созвон",
            description = "",
            location = "",
            startMillis = System.currentTimeMillis(),
            endMillis = System.currentTimeMillis() + 3_600_000,
            isAllDay = false,
            reminderMinutes = 15
        )
        val ics = IcsBuilder.build(event)
        assertTrue(ics.contains("BEGIN:VALARM"))
        assertTrue(ics.contains("TRIGGER:-PT15M"))
        assertTrue(ics.contains("END:VALARM"))
    }

    @Test
    fun `utc format has expected shape`() {
        val formatted = IcsBuilder.formatUtc(0L)
        assertEquals("19700101T000000Z", formatted)
    }
}
