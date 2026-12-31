package com.hosungna.caloriecalc

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Lang { EN, KO }

data class Totals(val low: Int, val mid: Int, val high: Int, val protein: Double, val carbs: Double, val fat: Double)

data class Scaled(val low: Int, val mid: Int, val high: Int, val protein: Double, val carbs: Double, val fat: Double)

data class AppSettings(val goal: Int = AppSettings.DEFAULT_GOAL, val lang: Lang = Lang.EN) {
    companion object {
        const val DEFAULT_GOAL = 2000
        const val MIN_GOAL = 800
        const val MAX_GOAL = 6000
        val QUICK_GOALS = listOf(1500, 1800, 2000, 2200, 2500)
    }
}

/**
 * Pure calorie / portion / date / persistence logic. Mirrored 1:1 by
 * tools/logic_test.py (Python) and its unit tests — keep the three in sync.
 */
object Logic {
    val PORTION_CHIPS = listOf(0.5, 1.0, 1.5, 2.0)
    const val MIN_MULT = 0.25
    const val MAX_MULT = 10.0

    fun round1(x: Double): Double = Math.round(x * 10.0) / 10.0

    fun clampMult(m: Double): Double = (Math.round(m * 100.0) / 100.0).coerceIn(MIN_MULT, MAX_MULT)

    /** Portion math: scales the kcal range and macros by [mult], half-up rounding. */
    fun scale(low: Int, mid: Int, high: Int, protein: Double, carbs: Double, fat: Double, mult: Double): Scaled {
        val m = clampMult(mult)
        return Scaled(
            low = Math.round(low * m).toInt(),
            mid = Math.round(mid * m).toInt(),
            high = Math.round(high * m).toInt(),
            protein = round1(protein * m),
            carbs = round1(carbs * m),
            fat = round1(fat * m)
        )
    }

    /** Daily sums for a list of entries (already filtered to one day). */
    fun totals(entries: List<LogEntry>): Totals = Totals(
        low = entries.sumOf { it.kcalLow },
        mid = entries.sumOf { it.kcalMid },
        high = entries.sumOf { it.kcalHigh },
        protein = round1(entries.sumOf { it.protein }),
        carbs = round1(entries.sumOf { it.carbs }),
        fat = round1(entries.sumOf { it.fat })
    )

    fun progress(mid: Int, goal: Int): Float =
        if (goal <= 0) 0f else (mid.toFloat() / goal.toFloat()).coerceIn(0f, 1f)

    fun remaining(mid: Int, goal: Int): Int = goal - mid

    fun clampGoal(goal: Int): Int = goal.coerceIn(AppSettings.MIN_GOAL, AppSettings.MAX_GOAL)

    // ── Dates (java.util.Calendar so minSdk 24 works without desugaring) ──────
    private fun calOf(key: String): Calendar {
        val parts = key.split("-")
        val c = Calendar.getInstance()
        c.clear()
        c.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
        return c
    }

    fun dateKeyOf(c: Calendar): String = String.format(
        Locale.US, "%04d-%02d-%02d",
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
    )

    fun dateKeyOf(millis: Long): String {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return dateKeyOf(c)
    }

    fun todayKey(): String = dateKeyOf(System.currentTimeMillis())

    fun shiftKey(key: String, days: Int): String {
        val c = calOf(key)
        c.add(Calendar.DAY_OF_YEAR, days)
        return dateKeyOf(c)
    }

    fun formatMonthDay(key: String, lang: Lang): String {
        val c = calOf(key)
        val locale = if (lang == Lang.KO) Locale.KOREAN else Locale.ENGLISH
        val pattern = if (lang == Lang.KO) "M월 d일 EEE" else "EEE, MMM d"
        return SimpleDateFormat(pattern, locale).format(Date(c.timeInMillis))
    }

    fun formatNumber(n: Int): String = String.format(Locale.US, "%,d", n)

    fun fmtGrams(g: Double): String =
        if (Math.abs(g - Math.round(g).toDouble()) < 0.05) Math.round(g).toString()
        else String.format(Locale.US, "%.1f", g)

    fun fmtMult(m: Double): String =
        if (Math.abs(m - Math.round(m).toDouble()) < 0.005) Math.round(m).toString()
        else String.format(Locale.US, "%.2f", m).trimEnd('0').trimEnd('.')

    // ── Settings JSON ────────────────────────────────────────────────────────
    fun settingsToJson(s: AppSettings): String =
        JSONObject().put("goal", s.goal).put("lang", s.lang.name).toString()

    fun settingsFromJson(json: String?): AppSettings? {
        if (json.isNullOrBlank()) return null
        return try {
            val o = JSONObject(json)
            val goal = clampGoal(o.optInt("goal", AppSettings.DEFAULT_GOAL))
            val lang = try {
                Lang.valueOf(o.optString("lang", "EN"))
            } catch (_: Exception) {
                Lang.EN
            }
            AppSettings(goal, lang)
        } catch (_: Exception) {
            null
        }
    }

    // ── Meal log JSON (shared shape with iOS LogEntry Codable) ───────────────
    fun entriesToJson(list: List<LogEntry>): String {
        val arr = JSONArray()
        for (e in list) {
            arr.put(
                JSONObject()
                    .put("id", e.id).put("dateKey", e.dateKey).put("title", e.title).put("serving", e.serving)
                    .put("mult", e.mult).put("kcalLow", e.kcalLow).put("kcalMid", e.kcalMid).put("kcalHigh", e.kcalHigh)
                    .put("protein", e.protein).put("carbs", e.carbs).put("fat", e.fat)
                    .put("source", e.source).put("photoPath", e.photoPath ?: JSONObject.NULL)
                    .put("createdAt", e.createdAt)
            )
        }
        return arr.toString()
    }

    fun entriesFromJson(json: String?): List<LogEntry> {
        if (json.isNullOrBlank()) return emptyList()
        val out = ArrayList<LogEntry>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val dateKey = o.optString("dateKey")
                if (id.isEmpty() || dateKey.isEmpty()) continue
                out.add(
                    LogEntry(
                        id = id,
                        dateKey = dateKey,
                        title = o.optString("title"),
                        serving = o.optString("serving"),
                        mult = o.optDouble("mult", 1.0),
                        kcalLow = o.optInt("kcalLow"),
                        kcalMid = o.optInt("kcalMid"),
                        kcalHigh = o.optInt("kcalHigh"),
                        protein = o.optDouble("protein", 0.0),
                        carbs = o.optDouble("carbs", 0.0),
                        fat = o.optDouble("fat", 0.0),
                        source = o.optString("source", "db"),
                        photoPath = if (o.isNull("photoPath")) null else o.optString("photoPath").takeIf { it.isNotEmpty() },
                        createdAt = o.optLong("createdAt")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }
}
