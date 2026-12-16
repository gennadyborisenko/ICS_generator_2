package com.example.icsgenerator


import java.io.Serializable
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Модель события для генерации ICS-файла (RFC 5545).
 */
data class CalendarEvent(
    val title: String,
    val description: String,
    val location: String,
    val startMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val reminderMinutes: Int? = null
) : Serializable

/**
 * Утилита для сборки текста ICS-файла из [CalendarEvent].
 */
object IcsBuilder {

    private const val CRLF = "\r\n"

    /** Экранирование текста по RFC 5545. */
    fun escapeText(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
        .replace(";", "\\;")
        .replace(",", "\\,")

    /** Разбиение длинной строки по правилу folding (RFC 5545, 3.1). */
    private fun foldLine(line: String): String {
        if (line.length <= 74) return line
        val sb = StringBuilder()
        var index = 0
        var first = true
        while (index < line.length) {
            val size = if (first) 74 else 73
            sb.append(if (first) "" else " ").append(line.substring(index, minOf(index + size, line.length)))
            sb.append(CRLF)
            index += size
            first = false
        }
        return sb.toString().trimEnd('\r', '\n')
    }

    private fun calendar(millis: Long): Calendar =
        Calendar.getInstance().apply { timeInMillis = millis }

        /** Формат UTC: 20260101T120000Z. Всегда в UTC, независимо от пояса устройства. */
    fun formatUtc(millis: Long): String {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return String.format(Locale.US, "%04d%02d%02dT%02d%02d%02dZ",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND))
    }

    /** Формат даты: 20260101 */
    fun formatDate(millis: Long): String {
        val c = calendar(millis)
        return String.format(Locale.US, "%04d%02d%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    /** Локальный идентификатор часового пояса устройства, например Europe/Moscow. */
    fun deviceTimeZoneId(): String = Calendar.getInstance().timeZone.id

    /** Генерация уникального UID события. */
    fun generateUid(): String =
        "${System.currentTimeMillis()}@ics-generator-2"

    /**
     * Собирает полное содержимое .ics файла.
     */
    fun build(event: CalendarEvent): String {
        val lines = mutableListOf<String>()
        lines += "BEGIN:VCALENDAR"
        lines += "VERSION:2.0"
        lines += "PRODID:-//ICS Generator 2//Kotlin//"
        lines += "CALSCALE:GREGORIAN"
        lines += "METHOD:PUBLISH"
        lines += "BEGIN:VEVENT"
        lines += "UID:${generateUid()}"
        lines += "DTSTAMP:${formatUtc(System.currentTimeMillis())}"

        if (event.isAllDay) {
            lines += "DTSTART;VALUE=DATE:${formatDate(event.startMillis)}"
            // DTEND для многосуточных событий должен быть на день позже (exclusive)
            val nextDay = calendar(event.endMillis).apply { add(Calendar.DAY_OF_MONTH, 1) }
            lines += "DTEND;VALUE=DATE:${formatDate(nextDay.timeInMillis)}"
        } else {
            val tzId = deviceTimeZoneId()
            lines += "DTSTART;TZID=$tzId:${formatLocal(event.startMillis)}"
            lines += "DTEND;TZID=$tzId:${formatLocal(event.endMillis)}"
        }

        if (event.title.isNotBlank()) lines += "SUMMARY:${escapeText(event.title)}"
        if (event.description.isNotBlank()) lines += "DESCRIPTION:${escapeText(event.description)}"
        if (event.location.isNotBlank()) lines += "LOCATION:${escapeText(event.location)}"

        event.reminderMinutes?.let { minutes ->
            lines += "BEGIN:VALARM"
            lines += "TRIGGER:-PT${minutes}M"
            lines += "ACTION:DISPLAY"
            lines += "DESCRIPTION:${escapeText(event.title.ifBlank { "Reminder" })}"
            lines += "END:VALARM"
        }

        lines += "END:VEVENT"
        lines += "END:VCALENDAR"

        return lines.joinToString(CRLF) + CRLF
    }

    /** Формат локального времени без суффикса Z: 20260101T120000 */
    private fun formatLocal(millis: Long): String {
        val c = calendar(millis)
        return String.format(Locale.US, "%04d%02d%02dT%02d%02d%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND))
    }
}
