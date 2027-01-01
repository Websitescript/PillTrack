package com.pilltack.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Suggests a name for a scanned barcode from two free public lists (UPCitemdb, Open Food Facts).
 * Only the barcode number is sent. Many medicines, especially prescription ones, are not in these lists;
 * the app then asks you to type the name once and remembers it.
 */
object Lookup {
    suspend fun name(code: String): String? = withContext(Dispatchers.IO) {
        if (code.length < 8 || !code.all { it.isDigit() }) null
        else fromUpcItemDb(code) ?: fromOpenFoodFacts(code)
    }

    private fun get(url: String): String? = try {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("User-Agent", "PillTrack/1.6 (Android; personal use)")
            setRequestProperty("Accept", "application/json")
        }
        if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
    } catch (e: Exception) { null }

    private fun fromUpcItemDb(code: String): String? = try {
        val body = get("https://api.upcitemdb.com/prod/trial/lookup?upc=$code")
        val items = body?.let { JSONObject(it).optJSONArray("items") }
        if (items == null || items.length() == 0) null
        else items.getJSONObject(0).let { clean(it.optString("title"), it.optString("brand")) }
    } catch (e: Exception) { null }

    private fun fromOpenFoodFacts(code: String): String? = try {
        val body = get("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,brands")
        val root = body?.let { JSONObject(it) }
        val p = if (root != null && root.optInt("status") == 1) root.optJSONObject("product") else null
        if (p == null) null else clean(p.optString("product_name"), p.optString("brands").substringBefore(","))
    } catch (e: Exception) { null }

    private fun clean(title: String, brand: String): String? {
        val t = title.trim()
        if (t.isBlank()) return null
        val withBrand = if (brand.isNotBlank() && !t.contains(brand, ignoreCase = true)) "$brand $t" else t
        return if (withBrand.length > 60) withBrand.take(60).trimEnd() else withBrand
    }
}
