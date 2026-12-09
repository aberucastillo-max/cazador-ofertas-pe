package pe.ofertas.cazador.data

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import pe.ofertas.cazador.model.Deal
import pe.ofertas.cazador.model.DealsFeed
import pe.ofertas.cazador.model.ResaleScorer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class DealsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("cazador_prefs", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    var feedUrl: String
        get() = prefs.getString("feed_url", DEFAULT_FEED_URL) ?: DEFAULT_FEED_URL
        set(value) = prefs.edit().putString("feed_url", value.trim()).apply()

    var minDiscount: Int
        get() = prefs.getInt("min_discount", 60)
        set(value) = prefs.edit().putInt("min_discount", value.coerceIn(40, 95)).apply()

    var syncIntervalMinutes: Int
        get() = prefs.getInt("sync_interval_minutes", 60)
        set(value) = prefs.edit().putInt("sync_interval_minutes", value.coerceAtLeast(15)).apply()

    var gridColumns: Int
        get() = prefs.getInt("grid_columns", 0)
        set(value) = prefs.edit().putInt("grid_columns", value).apply()

    fun getSeenIds(): Set<String> =
        prefs.getStringSet("seen_ids", emptySet()) ?: emptySet()

    fun saveSeenIds(ids: Set<String>) {
        prefs.edit().putStringSet("seen_ids", ids.take(500).toSet()).apply()
    }

    fun getCachedFeed(): DealsFeed? {
        val raw = prefs.getString("cached_json", null) ?: return null
        return runCatching { parseFeed(raw) }.getOrNull()
    }

    fun fetchDeals(): Result<DealsFeed> = runCatching {
        val req = Request.Builder().url(feedUrl).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body?.string() ?: error("Respuesta vacía")
            val feed = parseFeed(body)
            prefs.edit().putString("cached_json", body).apply()
            feed
        }
    }

    // ================= SNAPSHOTS PERSISTENTES DE FAVORITOS =================

    fun getFavorites(): List<Deal> {
        val raw = prefs.getString("favorites_snapshots_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<Deal>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                out.add(dealFromJson(obj))
            }
            out
        }.getOrDefault(emptyList())
    }

    /**
     * Agrega o quita un artículo de Favoritos guardando la oferta TAL CUAL (snapshot con precio,
     * descuento, foto, detalle, fecha de guardado y enlace intacto para comparación futura).
     * Retorna true si quedó agregado, false si fue eliminado.
     */
    fun toggleFavorite(deal: Deal): Pair<Boolean, List<Deal>> {
        val current = getFavorites().toMutableList()
        val existingIdx = current.indexOfFirst { it.id == deal.id }
        val added: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            added = false
        } else {
            val stamp = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
            current.add(0, deal.copy(savedAt = stamp))
            added = true
        }
        saveFavorites(current)
        return added to current
    }

    private fun saveFavorites(list: List<Deal>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("store", d.store)
                    put("seller", d.seller)
                    put("is_verified_seller", d.isVerifiedSeller)
                    put("stock_qty", d.stockQty)
                    put("title", d.title)
                    put("brand", d.brand)
                    put("price", d.price)
                    put("original_price", d.originalPrice)
                    put("discount_pct", d.discountPct)
                    put("savings", d.savings)
                    put("image_url", d.imageUrl)
                    put("product_url", d.productUrl)
                    put("category", d.category)
                    put("details", d.details)
                    put("scraped_at", d.scrapedAt)
                    put("resale_score", d.resaleScore)
                    put("is_high_resale", d.isHighResale)
                    put("saved_at", d.savedAt)
                }
            )
        }
        prefs.edit().putString("favorites_snapshots_v1", arr.toString()).apply()
    }

    private fun dealFromJson(obj: JSONObject): Deal {
        val store = obj.optString("store")
        val title = obj.optString("title")
        val brand = obj.optString("brand")
        val category = obj.optString("category")
        val price = obj.optDouble("price", 0.0)
        val origPrice = obj.optDouble("original_price", 0.0)
        val disc = obj.optInt("discount_pct", 0)
        val savings = obj.optDouble("savings", (origPrice - price).coerceAtLeast(0.0))
        val is1P = obj.optBoolean("is_verified_seller", true)

        val (calcScore, calcHigh) = ResaleScorer.evaluate(
            title = title,
            brand = brand,
            category = category,
            price = price,
            savings = savings,
            discountPct = disc,
            isVerified1P = is1P
        )
        val resaleScore = if (obj.has("resale_score")) obj.optInt("resale_score", calcScore) else calcScore
        val isHighResale = if (obj.has("is_high_resale")) obj.optBoolean("is_high_resale", calcHigh) else calcHigh

        return Deal(
            id = obj.optString("id"),
            store = store,
            seller = obj.optString("seller", store),
            isVerifiedSeller = is1P,
            stockQty = obj.optInt("stock_qty", 0),
            title = title,
            brand = brand,
            price = price,
            originalPrice = origPrice,
            discountPct = disc,
            savings = savings,
            imageUrl = obj.optString("image_url"),
            productUrl = obj.optString("product_url"),
            category = category,
            details = obj.optString("details"),
            scrapedAt = obj.optString("scraped_at"),
            resaleScore = resaleScore,
            isHighResale = isHighResale,
            savedAt = obj.optString("saved_at", "")
        )
    }

    private fun parseFeed(raw: String): DealsFeed {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("deals")
        val list = mutableListOf<Deal>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val disc = obj.optInt("discount_pct", 0)
                if (disc >= minDiscount) {
                    list.add(dealFromJson(obj))
                }
            }
        }
        // Coloca PRIMERO los artículos más comerciales / alta probabilidad de reventa, sin crear grupo aparte
        list.sortWith(
            compareByDescending<Deal> { it.isHighResale }
                .thenByDescending { it.discountPct }
                .thenByDescending { it.resaleScore }
                .thenByDescending { it.isVerifiedSeller }
                .thenByDescending { it.savings }
        )
        return DealsFeed(
            updatedAt = root.optString("updated_at", ""),
            minDiscount = root.optInt("min_discount", 60),
            rejectedFakeCount = root.optInt("rejected_fake_count", 0),
            total = list.size,
            deals = list
        )
    }

    companion object {
        const val DEFAULT_FEED_URL =
            "https://raw.githubusercontent.com/aberucastillo-max/cazador-ofertas-pe/main/docs/deals.json"
    }
}
