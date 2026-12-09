package pe.ofertas.cazador.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import pe.ofertas.cazador.model.Deal
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

class LiveSearchService(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val vtexStores = listOf(
        "Promart" to "https://www.promart.pe",
        "Oechsle" to "https://www.oechsle.pe",
        "PlazaVea" to "https://www.plazavea.com.pe",
        "Coolbox" to "https://www.coolbox.pe",
        "Carsa" to "https://www.carsa.pe"
    )

    private val officialKeywords = listOf(
        "falabella", "promart", "oechsle", "coolbox", "rash",
        "plazavea", "plaza vea", "sodimac", "tottus", "carsa",
        "efe", "curacao", "hiraoka", "tai loy", "wong", "metro",
        "samsung", "lg", "sony", "makita", "philips", "lenovo", "xiaomi"
    )

    private fun isOfficial1P(seller: String, store: String): Boolean {
        val s = seller.trim().lowercase()
        if (s.isEmpty() || s == store.lowercase()) return true
        return officialKeywords.any { s.contains(it) }
    }

    private fun isFakeInflated3P(orig: Double, price: Double, disc: Int, is1P: Boolean): Boolean {
        if (is1P) return false
        if (orig >= 12000.0) return true
        if (disc >= 80 && orig >= 700.0) return true
        if (disc >= 85 && orig >= 400.0 && price >= 80.0) return true
        return false
    }

    suspend fun searchFastStores(query: String): List<Deal> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val nowStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        coroutineScope {
            vtexStores.map { (storeName, baseUrl) ->
                async {
                    runCatching {
                        fetchSingleVtexStore(storeName, baseUrl, encoded, nowStr)
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
    }

    private fun fetchSingleVtexStore(
        storeName: String,
        baseUrl: String,
        encodedQuery: String,
        nowStr: String
    ): List<Deal> {
        val url = "$baseUrl/api/catalog_system/pub/products/search/?ft=$encodedQuery&_from=0&_to=24"
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "application/json")
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string() ?: return emptyList()
            val arr = JSONArray(body)
            val results = mutableListOf<Deal>()

            for (i in 0 until arr.length()) {
                val prod = arr.optJSONObject(i) ?: continue
                val prodId = prod.optString("productId")
                if (prodId.isBlank()) continue

                val items = prod.optJSONArray("items") ?: continue
                var bestPrice = 0.0
                var bestOrig = 0.0
                var bestDisc = -1
                var bestSeller = storeName
                var bestStock = 0
                var bestImg = ""

                for (j in 0 until items.length()) {
                    val item = items.optJSONObject(j) ?: continue
                    val imgs = item.optJSONArray("images")
                    if (bestImg.isEmpty() && imgs != null && imgs.length() > 0) {
                        bestImg = imgs.optJSONObject(0)?.optString("imageUrl").orEmpty()
                    }
                    val sellers = item.optJSONArray("sellers") ?: continue
                    for (k in 0 until sellers.length()) {
                        val sellerObj = sellers.optJSONObject(k) ?: continue
                        val offer = sellerObj.optJSONObject("commertialOffer") ?: continue
                        val avail = offer.optInt("AvailableQuantity", 0)
                        val price = offer.optDouble("Price", 0.0)
                        val listPrice = offer.optDouble("ListPrice", 0.0).coerceAtLeast(price)
                        if (avail > 0 && price > 0.0) {
                            val disc = if (listPrice > price) {
                                ((1.0 - price / listPrice) * 100.0).roundToInt()
                            } else 0
                            if (disc > bestDisc || (disc == bestDisc && (bestPrice == 0.0 || price < bestPrice))) {
                                bestDisc = disc
                                bestPrice = price
                                bestOrig = listPrice
                                bestSeller = sellerObj.optString("sellerName", storeName).trim()
                                bestStock = avail
                            }
                        }
                    }
                }

                if (bestDisc < 0 || bestImg.isBlank()) continue
                val link = prod.optString("link")
                if (link.isBlank()) continue

                val is1P = isOfficial1P(bestSeller, storeName)
                if (isFakeInflated3P(bestOrig, bestPrice, bestDisc, is1P)) continue

                val savings = (bestOrig - bestPrice).coerceAtLeast(0.0)
                val sellerBadge = if (is1P) "✅ 1P Oficial" else "🏪 3P"
                val stockInfo = when {
                    bestStock in 1..10 -> " • ⚡ Últimas $bestStock und."
                    bestStock > 10 -> " • 📦 Stock: $bestStock"
                    else -> ""
                }
                val savingsInfo = if (savings > 0.5) " • Ahorras S/ ${String.format("%.2f", savings)}" else ""

                val titleText = prod.optString("productName").trim()
                val brandText = prod.optString("brand").trim()
                val (resaleScore, isHighResale) = pe.ofertas.cazador.model.ResaleScorer.evaluate(
                    title = titleText,
                    brand = brandText,
                    category = "Búsqueda en vivo",
                    price = bestPrice,
                    savings = savings,
                    discountPct = bestDisc,
                    isVerified1P = is1P
                )
                val resalePrefix = if (isHighResale) "💰 Reventa ($resaleScore pts) • " else ""

                results.add(
                    Deal(
                        id = "live-${storeName.lowercase()}-$prodId",
                        store = storeName,
                        seller = bestSeller,
                        isVerifiedSeller = is1P,
                        stockQty = bestStock,
                        title = titleText,
                        brand = brandText,
                        price = bestPrice,
                        originalPrice = bestOrig,
                        discountPct = bestDisc,
                        savings = savings,
                        imageUrl = bestImg,
                        productUrl = link,
                        category = "Búsqueda en vivo",
                        details = "$resalePrefix$sellerBadge ($bestSeller)$savingsInfo$stockInfo",
                        scrapedAt = nowStr,
                        resaleScore = resaleScore,
                        isHighResale = isHighResale
                    )
                )
            }
            return results
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun searchFalabellaLive(query: String): List<Deal> = withContext(Dispatchers.Main) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val targetUrl = "https://www.falabella.com.pe/falabella-pe/search?Ntt=$encoded"
        val nowStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        val rawJson = withTimeoutOrNull(13_000L) {
            suspendCancellableCoroutine<String?> { cont ->
                val webView = WebView(context.applicationContext)
                val mainHandler = Handler(Looper.getMainLooper())
                var completed = false

                fun finish(res: String?) {
                    if (!completed) {
                        completed = true
                        runCatching {
                            webView.stopLoading()
                            webView.destroy()
                        }
                        if (cont.isActive) cont.resume(res)
                    }
                }

                cont.invokeOnCancellation {
                    mainHandler.post {
                        runCatching {
                            webView.stopLoading()
                            webView.destroy()
                        }
                    }
                }

                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    blockNetworkImage = true
                    userAgentString =
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        mainHandler.postDelayed({
                            if (completed) return@postDelayed
                            val js = """
                                (function() {
                                    const pods = Array.from(document.querySelectorAll('a[id^="testId-pod-"]')).slice(0, 28);
                                    return pods.map(el => ({
                                        id: el.id || '',
                                        href: (el.href || '').split('?')[0],
                                        img: el.querySelector('img')?.src || el.querySelector('img')?.getAttribute('data-src') || '',
                                        text: (el.innerText || '').trim()
                                    }));
                                })();
                            """.trimIndent()
                            webView.evaluateJavascript(js) { evalRes ->
                                finish(evalRes)
                            }
                        }, 2200L)
                    }
                }

                webView.loadUrl(targetUrl)
            }
        } ?: return@withContext emptyList()

        parseFalabellaJson(rawJson, nowStr)
    }

    private fun parseFalabellaJson(rawEval: String, nowStr: String): List<Deal> = runCatching {
        val trimmed = rawEval.trim()
        if (trimmed.isEmpty() || trimmed == "null") return emptyList()
        val parsed = org.json.JSONTokener(trimmed).nextValue()
        val arr = when (parsed) {
            is JSONArray -> parsed
            is String -> JSONArray(parsed)
            else -> return emptyList()
        }
        val priceRegex = Regex("""S/\s*([\d,]+(?:\.\d{1,2})?)""")
        val discRegex = Regex("""-(\d{1,2})%""")
        val out = mutableListOf<Deal>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val podId = obj.optString("id").removePrefix("testId-pod-").trim()
            val href = obj.optString("href")
            val img = obj.optString("img").replace("width=240,height=240", "width=480,height=480")
            val text = obj.optString("text")
            if (podId.isBlank() || href.isBlank() || text.isBlank()) continue

            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size < 2) continue

            val prices = priceRegex.findAll(text)
                .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }
                .filter { it > 0.0 }
                .toList()
            if (prices.isEmpty()) continue

            val curPrice = prices.minOrNull() ?: continue
            val origPrice = (prices.maxOrNull() ?: curPrice).coerceAtLeast(curPrice)
            val badgeDisc = discRegex.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val calcDisc = if (origPrice > curPrice) ((1.0 - curPrice / origPrice) * 100.0).roundToInt() else 0
            val discPct = maxOf(badgeDisc, calcDisc)

            val sellerLine = lines.firstOrNull { it.startsWith("Por ") } ?: "Por Falabella"
            val seller = sellerLine.removePrefix("Por ").trim().ifBlank { "Falabella" }
            val is1P = isOfficial1P(seller, "Saga Falabella")
            if (isFakeInflated3P(origPrice, curPrice, discPct, is1P)) continue

            val savings = (origPrice - curPrice).coerceAtLeast(0.0)
            val sellerBadge = if (is1P) "✅ 1P Oficial" else "🏪 3P"
            val savingsInfo = if (savings > 0.5) " • Ahorras S/ ${String.format("%.2f", savings)}" else ""

            val titleText = if (lines.size > 1) lines[1] else lines[0]
            val brandText = lines[0]
            val (resaleScore, isHighResale) = pe.ofertas.cazador.model.ResaleScorer.evaluate(
                title = titleText,
                brand = brandText,
                category = "Búsqueda en vivo",
                price = curPrice,
                savings = savings,
                discountPct = discPct,
                isVerified1P = is1P
            )
            val resalePrefix = if (isHighResale) "💰 Reventa ($resaleScore pts) • " else ""

            out.add(
                Deal(
                    id = "live-falabella-$podId",
                    store = "Saga Falabella",
                    seller = seller,
                    isVerifiedSeller = is1P,
                    stockQty = 0,
                    title = titleText,
                    brand = brandText,
                    price = curPrice,
                    originalPrice = origPrice,
                    discountPct = discPct,
                    savings = savings,
                    imageUrl = img,
                    productUrl = href,
                    category = "Búsqueda en vivo",
                    details = "$resalePrefix$sellerBadge ($seller)$savingsInfo",
                    scrapedAt = nowStr,
                    resaleScore = resaleScore,
                    isHighResale = isHighResale
                )
            )
        }
        out
    }.getOrDefault(emptyList())
}
