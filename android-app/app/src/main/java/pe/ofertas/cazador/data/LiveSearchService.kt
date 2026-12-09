package pe.ofertas.cazador.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.Html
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
import org.json.JSONTokener
import pe.ofertas.cazador.model.Deal
import pe.ofertas.cazador.model.ResaleScorer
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

    // 10 tiendas VTEX aprobadas (excluyendo Cassinelli, Footloose, Makro, Estilos y Oster)
    private val vtexStores = listOf(
        "Promart" to "https://www.promart.pe",
        "Oechsle" to "https://www.oechsle.pe",
        "PlazaVea" to "https://www.plazavea.com.pe",
        "Coolbox" to "https://www.coolbox.pe",
        "Carsa" to "https://www.carsa.pe",
        "Shopstar" to "https://shopstar.pe",
        "Triathlon" to "https://www.triathlon.com.pe",
        "Topitop" to "https://www.topitop.pe",
        "Aruma" to "https://www.aruma.pe",
        "Casaideas" to "https://www.casaideas.com.pe"
    )

    private val falabellaGroupConfigs = listOf(
        Triple("Saga Falabella", "falabella", "https://www.falabella.com.pe/falabella-pe/search?Ntt="),
        Triple("Sodimac", "sodimac", "https://www.sodimac.com.pe/sodimac-pe/buscar?Ntt="),
        Triple("Tottus", "tottus", "https://www.tottus.com.pe/tottus-pe/buscar?Ntt=")
    )

    private val officialKeywords = listOf(
        "falabella", "promart", "oechsle", "coolbox", "rash",
        "plazavea", "plaza vea", "sodimac", "tottus", "carsa",
        "hiraoka", "shopstar", "triathlon", "topitop", "aruma", "casaideas", "casa ideas",
        "efe", "curacao", "tai loy", "wong", "metro",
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

    /**
     * Consulta en vivo directamente desde la tablet/celular el Top de mayores descuentos
     * (OrderByBestDiscountDESC) en las 10 tiendas VTEX rápidas (~2 seg) para que el botón 🔄
     * siempre muestre precios reales al instante sin depender de la cola de GitHub Actions.
     */
    suspend fun fetchLiveTopDiscounts(minDiscount: Int): List<Deal> = withContext(Dispatchers.IO) {
        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        coroutineScope {
            vtexStores.map { (storeName, baseUrl) ->
                async {
                    runCatching {
                        val url = "$baseUrl/api/catalog_system/pub/products/search?_from=0&_to=39&O=OrderByBestDiscountDESC"
                        fetchVtexUrl(storeName, url, nowStr, minDiscount, idPrefix = storeName.lowercase())
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
    }

    /**
     * Consulta en paralelo (~1.3 seg) las 10 tiendas VTEX + Hiraoka (11 tiendas rápidas por HTTP).
     */
    suspend fun searchFastStores(query: String): List<Deal> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val nowStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        coroutineScope {
            val jobs = vtexStores.map { (storeName, baseUrl) ->
                async {
                    runCatching {
                        val url = "$baseUrl/api/catalog_system/pub/products/search/?ft=$encoded&_from=0&_to=19"
                        fetchVtexUrl(storeName, url, nowStr, minDiscount = 0, idPrefix = "live-${storeName.lowercase()}")
                    }.getOrDefault(emptyList())
                }
            } + async {
                runCatching {
                    fetchHiraokaStore(encoded, nowStr)
                }.getOrDefault(emptyList())
            }
            jobs.awaitAll().flatten()
        }
    }

    private fun fetchHiraokaStore(encodedQuery: String, nowStr: String): List<Deal> {
        val url = "https://hiraoka.com.pe/catalogsearch/result/?q=$encodedQuery&product_list_limit=24"
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val html = resp.body?.string() ?: return emptyList()
            val itemRe = Regex("""<li class="item product product-item[^"]*">(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)
            val pidRe = Regex("""data-product-id="(\d+)"""")
            val fpRe = Regex("""data-price-amount="([0-9.]+)"\s+data-price-type="finalPrice"""")
            val opRe = Regex("""data-price-amount="([0-9.]+)"\s+data-price-type="oldPrice"""")
            val imgRe = Regex("""<img class="product-image-photo"[^>]*?\bsrc="([^"]+)"""", RegexOption.DOT_MATCHES_ALL)
            val brandRe = Regex("""product-item-brand">\s*(?:<a[^>]*>)?\s*([^<]+)""", RegexOption.DOT_MATCHES_ALL)
            val nameLinkRe = Regex("""product-item-name">\s*<a[^>]*href="([^"]+)"[^>]*>\s*(.*?)\s*</a>""", RegexOption.DOT_MATCHES_ALL)

            val results = mutableListOf<Deal>()
            for (m in itemRe.findAll(html)) {
                val blk = m.groupValues[1]
                val pid = pidRe.find(blk)?.groupValues?.get(1) ?: continue
                val price = fpRe.find(blk)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
                if (price <= 0.0) continue
                val origPrice = (opRe.find(blk)?.groupValues?.get(1)?.toDoubleOrNull() ?: price).coerceAtLeast(price)
                val nl = nameLinkRe.find(blk) ?: continue
                val img = imgRe.find(blk)?.groupValues?.get(1) ?: continue

                val link = Html.fromHtml(nl.groupValues[1], Html.FROM_HTML_MODE_LEGACY).toString().trim()
                val title = Html.fromHtml(nl.groupValues[2], Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()
                val brandRaw = brandRe.find(blk)?.groupValues?.get(1).orEmpty()
                val brand = Html.fromHtml(brandRaw, Html.FROM_HTML_MODE_LEGACY).toString().trim().ifBlank { "Hiraoka" }
                val imgUrl = Html.fromHtml(img, Html.FROM_HTML_MODE_LEGACY).toString().trim()

                val discPct = if (origPrice > price) ((1.0 - price / origPrice) * 100.0).roundToInt() else 0
                val savings = (origPrice - price).coerceAtLeast(0.0)
                val savingsInfo = if (savings > 0.5) " • Ahorras S/ ${String.format("%.2f", savings)}" else ""
                val (resaleScore, isHighResale) = ResaleScorer.evaluate(
                    title = title,
                    brand = brand,
                    category = "Búsqueda en vivo",
                    price = price,
                    savings = savings,
                    discountPct = discPct,
                    isVerified1P = true
                )
                val resalePrefix = if (isHighResale) "💰 Reventa ($resaleScore pts) • " else ""

                results.add(
                    Deal(
                        id = "live-hiraoka-$pid",
                        store = "Hiraoka",
                        seller = "Hiraoka",
                        isVerifiedSeller = true,
                        stockQty = 0,
                        title = title,
                        brand = brand,
                        price = price,
                        originalPrice = origPrice,
                        discountPct = discPct,
                        savings = savings,
                        imageUrl = imgUrl,
                        productUrl = link,
                        category = "Búsqueda en vivo",
                        details = "${resalePrefix}✅ 1P Oficial (Hiraoka)$savingsInfo",
                        scrapedAt = nowStr,
                        resaleScore = resaleScore,
                        isHighResale = isHighResale
                    )
                )
            }
            return results
        }
    }

    private fun fetchVtexUrl(
        storeName: String,
        url: String,
        nowStr: String,
        minDiscount: Int,
        idPrefix: String
    ): List<Deal> {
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
                        if (!offer.optBoolean("IsAvailable", true)) continue
                        val slas = offer.optJSONArray("DeliverySlaSamples")
                        if (slas == null || slas.length() == 0) continue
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

                if (bestDisc < minDiscount || bestImg.isBlank()) continue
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
                val (resaleScore, isHighResale) = ResaleScorer.evaluate(
                    title = titleText,
                    brand = brandText,
                    category = if (minDiscount > 0) "En vivo" else "Búsqueda en vivo",
                    price = bestPrice,
                    savings = savings,
                    discountPct = bestDisc,
                    isVerified1P = is1P
                )
                val resalePrefix = if (isHighResale) "💰 Reventa ($resaleScore pts) • " else ""

                results.add(
                    Deal(
                        id = "$idPrefix-$prodId",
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
                        category = if (minDiscount > 0) "En vivo" else "Búsqueda en vivo",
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

    /**
     * Consulta progresivamente Saga Falabella, Sodimac y Tottus mediante WebView invisible en Android.
     */
    suspend fun searchFalabellaGroupLive(
        query: String,
        onPartialResults: (List<Deal>) -> Unit
    ) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val nowStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        for ((storeName, prefix, urlPrefix) in falabellaGroupConfigs) {
            val deals = searchSinglePodWebView(
                storeName = storeName,
                prefix = prefix,
                targetUrl = "$urlPrefix$encoded",
                nowStr = nowStr
            )
            if (deals.isNotEmpty()) {
                onPartialResults(deals)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun searchSinglePodWebView(
        storeName: String,
        prefix: String,
        targetUrl: String,
        nowStr: String
    ): List<Deal> = withContext(Dispatchers.Main) {
        val rawJson = withTimeoutOrNull(11_000L) {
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
                                    const pods = Array.from(document.querySelectorAll('a[id^="testId-pod-"]')).slice(0, 22);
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
                        }, 2100L)
                    }
                }

                webView.loadUrl(targetUrl)
            }
        } ?: return@withContext emptyList()

        parseFalabellaGroupJson(storeName, prefix, rawJson, nowStr)
    }

    private fun parseFalabellaGroupJson(
        storeName: String,
        prefix: String,
        rawEval: String,
        nowStr: String
    ): List<Deal> = runCatching {
        val trimmed = rawEval.trim()
        if (trimmed.isEmpty() || trimmed == "null") return emptyList()
        val parsed = JSONTokener(trimmed).nextValue()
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
            val lowText = text.lowercase()
            if (lowText.contains("agotado") || lowText.contains("sin stock") || lowText.contains("no disponible")) continue
            val hasFulfillment = listOf("llega", "retira", "envío", "envio", "despacho").any { lowText.contains(it) }
            if (!hasFulfillment) continue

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

            val sellerLine = lines.firstOrNull { it.startsWith("Por ") } ?: "Por $storeName"
            val seller = sellerLine.removePrefix("Por ").trim().ifBlank { storeName }
            val is1P = isOfficial1P(seller, storeName)
            if (isFakeInflated3P(origPrice, curPrice, discPct, is1P)) continue

            val savings = (origPrice - curPrice).coerceAtLeast(0.0)
            val sellerBadge = if (is1P) "✅ 1P Oficial" else "🏪 3P"
            val savingsInfo = if (savings > 0.5) " • Ahorras S/ ${String.format("%.2f", savings)}" else ""

            val titleText = if (lines.size > 1) lines[1] else lines[0]
            val brandText = lines[0]
            val (resaleScore, isHighResale) = ResaleScorer.evaluate(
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
                    id = "live-$prefix-$podId",
                    store = storeName,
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

    /**
     * Detecta oportunidades únicas SIN precio anterior tachado (o con poco % nominal) comparando
     * el precio neto de cada artículo contra la mediana real de las demás tiendas para esa búsqueda.
     */
    fun enrichWithCrossStoreMedian(deals: List<Deal>, query: String): List<Deal> {
        if (deals.size < 4) return deals
        val qTokens = query.lowercase().split(Regex("\\s+")).filter { it.length >= 3 }
        val accessoryWords = listOf(
            "case ", "funda", "mica", "cable", "cargador", "soporte", "rack",
            "control", "adaptador", "correa", "protector", "bateria", "broca"
        )

        // Seleccionar artículos principales (no accesorios baratos) para calcular la mediana real del mercado
        val mainCandidates = deals.filter { d ->
            val tl = d.title.lowercase()
            val matchesQuery = qTokens.isEmpty() || qTokens.first().let { tl.contains(it) }
            val notAccessory = accessoryWords.none { tl.contains(it) }
            matchesQuery && notAccessory && d.price >= 45.0
        }
        if (mainCandidates.size < 4) return deals

        val sortedPrices = mainCandidates.map { it.price }.sorted()
        // Descartar cuartil inferior extremo por si quedó algún accesorio suelto
        val upperCluster = sortedPrices.drop(sortedPrices.size / 4)
        if (upperCluster.size < 3) return deals
        val medianPrice = upperCluster[upperCluster.size / 2]
        if (medianPrice < 80.0) return deals

        val candidateIds = mainCandidates.map { it.id }.toSet()

        return deals.map { d ->
            // Si no es accesorio, vale al menos 25% del precio mediano (para no confundir repuestos),
            // cuesta >=28% menos que la mediana de las otras tiendas y no traía un gran descuento tachado:
            if (
                d.id in candidateIds &&
                d.price >= medianPrice * 0.22 &&
                d.price <= medianPrice * 0.72 &&
                d.discountPct < 28
            ) {
                val implicitDisc = ((1.0 - d.price / medianPrice) * 100.0).roundToInt()
                val implicitSavings = (medianPrice - d.price).coerceAtLeast(0.0)
                val (newScore, newHigh) = ResaleScorer.evaluate(
                    title = d.title,
                    brand = d.brand,
                    category = d.category,
                    price = d.price,
                    savings = implicitSavings,
                    discountPct = implicitDisc,
                    isVerified1P = d.isVerifiedSeller
                )
                val cleanDet = d.details.removePrefix("💰 Reventa (${d.resaleScore} pts) • ")
                val tag = "💎 SIN PRECIO ANT. (-$implicitDisc% vs mercado S/ ${String.format("%.0f", medianPrice)}) • "
                d.copy(
                    originalPrice = maxOf(d.originalPrice, medianPrice),
                    discountPct = maxOf(d.discountPct, implicitDisc),
                    savings = maxOf(d.savings, implicitSavings),
                    resaleScore = maxOf(d.resaleScore, newScore),
                    isHighResale = d.isHighResale || newHigh,
                    details = if (cleanDet.contains("💎 SIN PRECIO ANT.")) d.details else tag + cleanDet
                )
            } else {
                d
            }
        }
    }
}
