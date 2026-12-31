package com.hosungna.caloriecalc

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Bundled offline food database (assets/foods.json) + instant EN/KO search. */
class FoodRepository(context: Context) {
    val items: List<FoodItem> = load(context)

    private fun load(context: Context): List<FoodItem> {
        val out = ArrayList<FoodItem>()
        try {
            val text = context.assets.open("foods.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONObject(text).getJSONArray("items")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val aliases = ArrayList<String>()
                val a = o.optJSONArray("aliases")
                if (a != null) for (j in 0 until a.length()) aliases.add(a.optString(j))
                out.add(
                    FoodItem(
                        id = o.getString("id"),
                        en = o.getString("en"),
                        ko = o.getString("ko"),
                        aliases = aliases,
                        servingEn = o.optString("servingEn"),
                        servingKo = o.optString("servingKo"),
                        kcalLow = o.getInt("kcalLow"),
                        kcalMid = o.getInt("kcalMid"),
                        kcalHigh = o.getInt("kcalHigh"),
                        protein = o.optDouble("protein", 0.0),
                        carbs = o.optDouble("carbs", 0.0),
                        fat = o.optDouble("fat", 0.0),
                        cat = o.optString("cat")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /**
     * Instant client-side search over English + Korean names and aliases.
     * Exact > starts-with > contains > all-tokens; the current language's name breaks ties.
     */
    fun search(query: String, lang: Lang, limit: Int = 40): List<FoodItem> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val scored = ArrayList<Pair<FoodItem, Int>>()
        for (item in items) {
            val names = ArrayList<String>()
            names.add(item.en.lowercase(Locale.ROOT))
            names.add(item.ko.lowercase(Locale.ROOT))
            for (al in item.aliases) names.add(al.lowercase(Locale.ROOT))
            var best = 0
            for (n in names) {
                if (n == q) best = maxOf(best, 100)
                else if (n.startsWith(q)) best = maxOf(best, 85)
                else if (n.contains(q)) best = maxOf(best, 70)
            }
            if (best == 0 && tokens.size > 1) {
                val hay = names.joinToString(" ")
                if (tokens.all { hay.contains(it) }) best = 50
            }
            if (best > 0) scored.add(item to best)
        }
        return scored
            .sortedWith(
                compareByDescending<Pair<FoodItem, Int>> { it.second }
                    .thenBy { it.first.name(lang).length }
                    .thenBy { it.first.name(lang) }
            )
            .take(limit)
            .map { it.first }
    }
}
