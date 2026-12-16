package com.example.icsgenerator

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Ошибка формата вставленного ICS-текста. Сообщение — для показа пользователю. */
class IcsFormatException(message: String) : Exception(message)

/** Результат нормализации: готовое содержимое .ics и число событий. */
data class IcsNormalizationResult(
    val content: String,
    val eventCount: Int
)

/**
 * Принимает «сырой» текст календаря, вставленный пользователем, и приводит его
 * к валидному содержимому .ics (RFC 5545):
 *
 *  - понимает как обычный многострочный текст, так и «сплющенный» в одну строку
 *    (частый случай при копировании из мессенджеров/документов);
 *  - разворачивает folded-строки (перенос с пробелом/табом, RFC 5545 3.1);
 *  - проверяет структуру BEGIN/END, наличие VERSION, DTSTART у событий;
 *  - автоматически добавляет недостающие UID и DTSTAMP;
 *  - заново сворачивает длинные строки и нормализует переводы строк на CRLF.
 */
object IcsTextProcessor {

    private const val CRLF = "\r\n"

    /**
     * Начало свойства или компонента: BEGIN:, END: или ИМЯ[;ПАРАМ=...]:
     * Имя — заглавные латинские буквы/цифры/дефис (VERSION, DTSTART, X-WR-CALNAME...).
     */
    private val TOKEN_START =
        Regex("(?:BEGIN:|END:|[A-Z][A-Z0-9-]*(?:;[^:\\s]*)?:)")

    /** Разделитель перед началом следующего свойства в «сплющенном» тексте. */
    private val FLAT_SPLIT = Regex("\\s+(?=$TOKEN_START)")

    fun normalize(raw: String): IcsNormalizationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            throw IcsFormatException("Поле пустое — вставьте текст календаря")
        }

        // 1. Единый перевод строк + разворачивание folded-строк (RFC 5545, 3.1)
        var text = trimmed.replace("\r\n", "\n").replace("\r", "\n")
        text = text.replace(Regex("\n[ \t]"), "")

        val nonEmpty = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // 2. Если всё пришло одной строкой — восстанавливаем переносы перед свойствами
        val lines: List<String> = if (nonEmpty.size == 1) {
            nonEmpty[0].replace(FLAT_SPLIT, "\n").lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            nonEmpty
        }

        validateAndRepair(lines).let { repaired ->
            val eventCount = repaired.count { it.equals("BEGIN:VEVENT", ignoreCase = true) }
            val content = repaired.joinToString(CRLF) { foldLine(it) } + CRLF
            return IcsNormalizationResult(content, eventCount)
        }
    }

    /** Проверяет структуру, добавляет недостающие UID/DTSTAMP. Возвращает итоговые строки. */
    private fun validateAndRepair(lines: List<String>): List<String> {
        if (!lines.first().equals("BEGIN:VCALENDAR", ignoreCase = true)) {
            throw IcsFormatException("Текст должен начинаться с BEGIN:VCALENDAR")
        }
        if (!lines.last().equals("END:VCALENDAR", ignoreCase = true)) {
            throw IcsFormatException("Не найден END:VCALENDAR в конце текста")
        }

        val result = mutableListOf<String>()
        val stack = ArrayDeque<String>()
        var hasVersion = false
        var eventCount = 0

        // Флаги текущего VEVENT
        var inEvent = false
        var eventHasUid = false
        var eventHasDtstamp = false
        var eventHasDtstart = false

        val nowUtc = formatUtcNow()

        for (line in lines) {
            val upper = line.uppercase(Locale.US)
            when {
                upper.startsWith("BEGIN:") -> {
                    val component = line.substringAfter(':').trim().uppercase(Locale.US)
                    stack.addLast(component)
                    if (component == "VEVENT") {
                        eventCount++
                        inEvent = true
                        eventHasUid = false
                        eventHasDtstamp = false
                        eventHasDtstart = false
                    }
                    result += line
                }

                upper.startsWith("END:") -> {
                    val component = line.substringAfter(':').trim().uppercase(Locale.US)
                    val open = stack.removeLastOrNull()
                        ?: throw IcsFormatException("Лишний END:$component без соответствующего BEGIN")
                    if (open != component) {
                        throw IcsFormatException("Нарушена вложенность: ожидался END:$open, найден END:$component")
                    }
                    if (component == "VEVENT") {
                        if (!eventHasDtstart) {
                            throw IcsFormatException("У события №$eventCount нет DTSTART (даты начала)")
                        }
                        if (!eventHasUid) result += "UID:${generateUid(eventCount)}"
                        if (!eventHasDtstamp) result += "DTSTAMP:$nowUtc"
                        inEvent = false
                    }
                    result += line
                }

                else -> {
                    if (!line.contains(':')) {
                        throw IcsFormatException("Строка не является свойством ICS: «${line.take(40)}»")
                    }
                    val name = line.substringBefore(':').substringBefore(';').trim().uppercase(Locale.US)
                    when (name) {
                        "VERSION" -> hasVersion = true
                        "UID" -> if (inEvent) eventHasUid = true
                        "DTSTAMP" -> if (inEvent) eventHasDtstamp = true
                        "DTSTART" -> if (inEvent) eventHasDtstart = true
                    }
                    result += line
                }
            }
        }

        if (stack.isNotEmpty()) {
            throw IcsFormatException("Не закрыт компонент BEGIN:${stack.last()}")
        }
        if (!hasVersion) {
            // VERSION обязателен; вставляем сразу после BEGIN:VCALENDAR
            result.add(1, "VERSION:2.0")
        }
        if (eventCount == 0) {
            throw IcsFormatException("В тексте нет ни одного события (BEGIN:VEVENT)")
        }
        return result
    }

    /** Сворачивание длинных строк (RFC 5545, 3.1): продолжение с пробела. */
    private fun foldLine(line: String): String {
        if (line.length <= 74) return line
        val sb = StringBuilder()
        var index = 0
        var first = true
        while (index < line.length) {
            val size = if (first) 74 else 73
            if (!first) sb.append(CRLF).append(' ')
            sb.append(line.substring(index, minOf(index + size, line.length)))
            index += size
            first = false
        }
        return sb.toString()
    }

    private fun formatUtcNow(): String {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)
        return String.format(
            Locale.US, "%04d%02d%02dT%02d%02d%02dZ",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND)
        )
    }

    private fun generateUid(index: Int): String =
        "${System.currentTimeMillis()}-$index@ics-generator-2"
}
