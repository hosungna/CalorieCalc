package com.hosungna.caloriecalc

/**
 * Parses ML Kit on-device OCR text of a Nutrition Facts / 영양정보 label into calories and macros.
 * Mirrored 1:1 by tools/logic_test.py (same regexes, same order, same validation) — keep in sync.
 *
 * Rules:
 *  - "Calories from Fat 110" is ignored; the real "Calories 250" line wins.
 *  - Macros prefer the "Total Fat / Total Carbohydrate / 단백질 ..." lines; the bare "Fat 9 g" /
 *    "지방 9 g" fallback is anchored to the start of a line so "Saturated Fat" / "포화지방" never match.
 *  - Values outside plausible ranges are rejected (kcal 0–5000, macros 0–300/500 g).
 */
object OcrParser {
    private const val NUM = "(\\d+(?:\\.\\d+)?)"
    private val COMMA_GROUPING = Regex("(?<=\\d),(?=\\d{3})")
    private val CALORIES_FROM_FAT = Regex("calories\\s*from\\s*fat", RegexOption.IGNORE_CASE)
    private val CALORIES_FIRST_NUMBER = Regex("calories\\s*[:\\-]?\\s*\\d", RegexOption.IGNORE_CASE)

    private val ENERGY_PATTERNS = listOf(
        Regex("\\bcalories\\b(?!\\s*from)[^0-9\\n]{0,16}(\\d{1,4})", RegexOption.IGNORE_CASE),
        Regex("(?:칼로리|열량)\\s*[:\\-]?\\s*(\\d{1,4})"),
        Regex("\\benergy\\b[^0-9\\n]{0,16}(\\d{1,4})", RegexOption.IGNORE_CASE),
        Regex("(\\d{1,4})\\s*kcal\\b", RegexOption.IGNORE_CASE)
    )

    private val FAT_PATTERNS = listOf(
        Regex("\\btotal\\s+fat\\b\\s*[:\\-]?\\s*$NUM\\s*g\\b", RegexOption.IGNORE_CASE),
        Regex("총\\s*지방\\s*[:\\-]?\\s*$NUM\\s*g"),
        Regex("(?:^|[^가-힣a-zA-Z0-9])지방\\s*[:\\-]?\\s*$NUM\\s*g"),
        Regex("^[^a-z0-9]*fat\\s*[:\\-]?\\s*$NUM\\s*g\\b", RegexOption.IGNORE_CASE)
    )

    private val CARB_PATTERNS = listOf(
        Regex("\\btotal\\s+carbohydrates?\\b\\s*[:\\-]?\\s*$NUM\\s*g\\b", RegexOption.IGNORE_CASE),
        Regex("탄수화물\\s*[:\\-]?\\s*$NUM\\s*g"),
        Regex("^[^a-z0-9]*carbohydrates?\\s*[:\\-]?\\s*$NUM\\s*g\\b", RegexOption.IGNORE_CASE)
    )

    private val PROTEIN_PATTERNS = listOf(
        Regex("\\bprotein\\b\\s*[:\\-]?\\s*$NUM\\s*g\\b", RegexOption.IGNORE_CASE),
        Regex("단백질\\s*[:\\-]?\\s*$NUM\\s*g")
    )

    private val SERVING_PATTERNS = listOf(
        Regex("serving\\s*size\\s*[:\\-]?\\s*(.{1,40})", RegexOption.IGNORE_CASE),
        Regex("1회\\s*제공량\\s*[:\\-]?\\s*(.{1,40})"),
        Regex("총\\s*내용량\\s*[:\\-]?\\s*(.{1,40})")
    )

    fun parse(raw: String): ParsedLabel {
        val text = COMMA_GROUPING.replace(raw, "")
        val lines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }

        val calories = parseCalories(lines)
        val fat = parseMacro(lines, FAT_PATTERNS, 300.0)
        val carbs = parseMacro(lines, CARB_PATTERNS, 500.0)
        val protein = parseMacro(lines, PROTEIN_PATTERNS, 300.0)
        val serving = parseServing(lines)
        val lower = raw.lowercase()
        val looksLikeLabel = listOf("nutrition", "calories", "영양", "칼로리", "열량").any { lower.contains(it) }
        return ParsedLabel(calories, fat, carbs, protein, serving, looksLikeLabel)
    }

    private fun parseCalories(lines: List<String>): Int? {
        for (line in lines) {
            if (CALORIES_FROM_FAT.containsMatchIn(line) && !CALORIES_FIRST_NUMBER.containsMatchIn(line)) continue
            for (p in ENERGY_PATTERNS) {
                val m = p.find(line) ?: continue
                val v = m.groupValues[1].toIntOrNull() ?: continue
                if (v in 0..5000) return v
            }
        }
        return null
    }

    private fun parseMacro(lines: List<String>, patterns: List<Regex>, max: Double): Double? {
        for (p in patterns) {
            for (line in lines) {
                val m = p.find(line) ?: continue
                val v = m.groupValues[1].toDoubleOrNull() ?: continue
                if (v >= 0.0 && v <= max) return Logic.round1(v)
            }
        }
        return null
    }

    private fun parseServing(lines: List<String>): String? {
        for (p in SERVING_PATTERNS) {
            for (line in lines) {
                val m = p.find(line) ?: continue
                val s = m.groupValues[1].trim().trimEnd('.', '·', '-').trim()
                if (s.isNotEmpty()) return s.take(40)
            }
        }
        return null
    }
}
