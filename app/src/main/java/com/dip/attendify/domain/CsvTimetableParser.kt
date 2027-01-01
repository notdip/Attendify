package com.dip.attendify.domain

import com.dip.attendify.data.entity.SubjectType

data class ParsedTimetableRow(
    val dayOfWeek: Int,         // 1 = Monday .. 7 = Sunday
    val startTime: String,      // "09:00"
    val endTime: String,        // "10:00"
    val subjectName: String,
    val shortName: String,
    val subjectType: SubjectType,
)

data class CsvParseResult(
    val rows: List<ParsedTimetableRow>,
    val errors: List<String>,
)

object CsvTimetableParser {

    /**
     * Parses a timetable CSV with columns:
     * Day,StartTime,EndTime,SubjectName,ShortName,Type
     * Header row is optional and auto-detected.
     */
    fun parse(csvText: String): CsvParseResult {
        val lines = csvText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) {
            return CsvParseResult(emptyList(), listOf("CSV file is empty"))
        }

        val rows = mutableListOf<ParsedTimetableRow>()
        val errors = mutableListOf<String>()

        lines.forEachIndexed { idx, line ->
            val cols = splitCsvLine(line)
            // Skip header row if first column looks like "day"
            if (idx == 0 && cols.firstOrNull()?.lowercase() in setOf("day", "dayofweek", "day_of_week")) {
                return@forEachIndexed
            }
            if (cols.size < 4) {
                errors.add("Line ${idx + 1}: expected at least 4 columns (Day,StartTime,EndTime,SubjectName)")
                return@forEachIndexed
            }

            val day = parseDay(cols[0])
            if (day == null) {
                errors.add("Line ${idx + 1}: invalid day '${cols[0]}'")
                return@forEachIndexed
            }

            val start = normalizeTime(cols[1])
            val end = normalizeTime(cols[2])
            if (start == null || end == null) {
                errors.add("Line ${idx + 1}: invalid time '${cols[1]}' - '${cols[2]}'")
                return@forEachIndexed
            }

            val subjectName = cols[3].trim()
            if (subjectName.isBlank()) {
                errors.add("Line ${idx + 1}: subject name is blank")
                return@forEachIndexed
            }

            val shortName = cols.getOrNull(4)?.trim()?.takeIf { it.isNotBlank() }
                ?.take(5)?.uppercase()
                ?: subjectName.split(" ").filter { it.isNotBlank() }
                    .joinToString("") { it.first().uppercase() }
                    .take(5).ifBlank { subjectName.take(4).uppercase() }

            val type = parseSubjectType(cols.getOrNull(5))

            rows.add(
                ParsedTimetableRow(
                    dayOfWeek = day,
                    startTime = start,
                    endTime = end,
                    subjectName = subjectName,
                    shortName = shortName,
                    subjectType = type,
                )
            )
        }

        return CsvParseResult(rows, errors)
    }

    private fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        result.add(current.toString().trim())
        return result
    }

    private fun parseDay(raw: String): Int? {
        val clean = raw.trim().lowercase()
        clean.toIntOrNull()?.let { if (it in 1..7) return it }
        return when {
            clean.startsWith("mon") -> 1
            clean.startsWith("tue") -> 2
            clean.startsWith("wed") -> 3
            clean.startsWith("thu") -> 4
            clean.startsWith("fri") -> 5
            clean.startsWith("sat") -> 6
            clean.startsWith("sun") -> 7
            else -> null
        }
    }

    private fun normalizeTime(raw: String): String? {
        val parts = raw.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return "%02d:%02d".format(h, m)
    }

    private fun parseSubjectType(raw: String?): SubjectType {
        val clean = raw?.trim()?.uppercase() ?: return SubjectType.LECTURE
        return when {
            clean.contains("BOTH") -> SubjectType.BOTH
            clean.contains("LAB") -> SubjectType.LAB
            else -> SubjectType.LECTURE
        }
    }
}
