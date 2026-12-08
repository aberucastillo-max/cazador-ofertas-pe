package pe.ofertas.cazador.data

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import pe.ofertas.cazador.model.Deal
import pe.ofertas.cazador.model.DealsFeed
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

    // 0 = Automático (2 col en celular, 3-4+ col en tablet), o fijo (2, 3, 4)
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

    private fun parseFeed(raw: String): DealsFeed {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("deals")
        val list = mutableListOf<Deal>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val disc = obj.optInt("discount_pct", 0)
                if (disc >= minDiscount) {
                    val store = obj.optString("store")
                    list.add(
                        Deal(
                            id = obj.optString("id"),
                            store = store,
                            seller = obj.optString("seller", store),
                            isVerifiedSeller = obj.optBoolean("is_verified_seller", true),
                            stockQty = obj.optInt("stock_qty", 0),
                            title = obj.optString("title"),
                            brand = obj.optString("brand"),
                            price = obj.optDouble("price", 0.0),
                            originalPrice = obj.optDouble("original_price", 0.0),
                            discountPct = disc,
                            savings = obj.optDouble("savings", 0.0),
                            imageUrl = obj.optString("image_url"),
                            productUrl = obj.optString("product_url"),
                            category = obj.optString("category"),
                            details = obj.optString("details"),
                            scrapedAt = obj.optString("scraped_at")
                        )
                    )
                }
            }
        }
        list.sortWith(
            compareByDescending<Deal> { it.discountPct }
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
