package com.hosungna.caloriecalc

/** One bundled food from app/src/main/assets/foods.json (curated US + Korean everyday foods). */
data class FoodItem(
    val id: String,
    val en: String,
    val ko: String,
    val aliases: List<String>,
    val servingEn: String,
    val servingKo: String,
    val kcalLow: Int,
    val kcalMid: Int,
    val kcalHigh: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val cat: String
) {
    fun name(lang: Lang): String = if (lang == Lang.KO) ko else en
    fun serving(lang: Lang): String = if (lang == Lang.KO) servingKo else servingEn
}

/** One logged food for one day. Nutrition is stored already scaled by [mult]. */
data class LogEntry(
    val id: String,
    val dateKey: String,
    val title: String,
    val serving: String,
    val mult: Double,
    val kcalLow: Int,
    val kcalMid: Int,
    val kcalHigh: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val source: String,
    val photoPath: String?,
    val createdAt: Long
)

/** What a Nutrition Facts label OCR pass produced. All fields null when nothing matched. */
data class ParsedLabel(
    val calories: Int? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val protein: Double? = null,
    val serving: String? = null,
    val looksLikeLabel: Boolean = false
) {
    val hasAnything: Boolean get() = calories != null || fat != null || carbs != null || protein != null
}

/** A pending estimate shown in the portion sheet before it is added to the log. */
data class Estimate(
    val title: String,
    val serving: String,
    val kcalLow: Int,
    val kcalMid: Int,
    val kcalHigh: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val source: String,
    val photoPath: String?
)

/** A localized status message under the photo card. */
data class Notice(val resId: Int, val arg: Int? = null)
