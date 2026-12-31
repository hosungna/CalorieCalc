package com.hosungna.caloriecalc

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Free barcode lookup via Open Food Facts (https://world.openfoodfacts.org) — no API key, no cost.
 * Returns Result.success(null) when the barcode is simply not in the database,
 * Result.failure when the network call itself failed (offline / timeout).
 */
object OpenFoodFacts {
    data class Product(
        val name: String,
        val brand: String,
        val serving: String,
        val kcalLow: Int,
        val kcalMid: Int,
        val kcalHigh: Int,
        val protein: Double,
        val carbs: Double,
        val fat: Double
    )

    private const val USER_AGENT = "CalorieCalc/1.0 (Android; com.hosungna.caloriecalc)"

    fun fetch(barcode: String): Result<Product?> {
        val clean = barcode.trim().filter { it.isDigit() }
        if (clean.length < 6) return Result.success(null)
        return try {
            val url = URL(
                "https://world.openfoodfacts.org/api/v2/product/$clean.json" +
                    "?fields=product_name,product_name_en,brands,serving_size,serving_quantity,nutriments"
            )
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 6000
                conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.setRequestProperty("Accept", "application/json")
                val code = conn.responseCode
                if (code !in 200..299) return Result.failure(Exception("HTTP $code"))
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                Result.success(parse(body, clean))
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun round5(x: Double): Int = Math.round(x / 5.0).toInt() * 5

    /** Parses the OFF v2 product JSON (separated from [fetch] so it is unit-testable). */
    fun parse(body: String, barcode: String): Product? {
        val root = try {
            JSONObject(body)
        } catch (_: Exception) {
            return null
        }
        if (root.optInt("status", 0) != 1) return null
        val p = root.optJSONObject("product") ?: return null
        val n = p.optJSONObject("nutriments") ?: JSONObject()

        val name = p.optString("product_name").trim()
            .ifEmpty { p.optString("product_name_en").trim() }
            .ifEmpty { "Barcode $barcode" }
            .take(60)
        val brand = p.optString("brands").trim().take(40)
        val servingSize = p.optString("serving_size").trim().take(40)

        fun num(key: String): Double? {
            if (!n.has(key)) return null
            val v = n.optDouble(key, Double.NaN)
            return if (v.isNaN()) null else v
        }

        val servingQty: Double? = run {
            val a = p.optDouble("serving_quantity", Double.NaN)
            val b = n.optDouble("serving_quantity", Double.NaN)
            when {
                !a.isNaN() && a > 0 -> a
                !b.isNaN() && b > 0 -> b
                else -> null
            }
        }
        val factor = if (servingQty != null) servingQty / 100.0 else 1.0

        val kcalServing = num("energy-kcal_serving")
        val kcal100 = num("energy-kcal_100g")
        val kcalRaw = when {
            kcalServing != null -> kcalServing
            kcal100 != null -> kcal100 * factor
            else -> return null
        }
        val kcal = Math.round(kcalRaw).toInt()
        if (kcal <= 0 || kcal > 5000) return null

        fun macro(servingKey: String, hundredKey: String): Double {
            val s = num(servingKey)
            if (s != null) return Logic.round1(s.coerceIn(0.0, 500.0))
            val h = num(hundredKey)
            if (h != null) return Logic.round1((h * factor).coerceIn(0.0, 500.0))
            return 0.0
        }

        val serving = servingSize.ifEmpty {
            when {
                servingQty != null -> (if (servingQty == Math.floor(servingQty)) servingQty.toInt().toString() else servingQty.toString()) + " g"
                else -> "100 g"
            }
        }

        return Product(
            name = name,
            brand = brand,
            serving = serving,
            kcalLow = round5(kcal * 0.90),
            kcalMid = kcal,
            kcalHigh = round5(kcal * 1.12),
            protein = macro("proteins_serving", "proteins_100g"),
            carbs = macro("carbohydrates_serving", "carbohydrates_100g"),
            fat = macro("fat_serving", "fat_100g")
        )
    }
}
