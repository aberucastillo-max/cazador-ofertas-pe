package pe.ofertas.cazador

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ofertas.cazador.data.DealsRepository
import pe.ofertas.cazador.data.LiveSearchService
import pe.ofertas.cazador.model.Deal
import pe.ofertas.cazador.model.DealsFeed
import pe.ofertas.cazador.ui.DealsScreen
import pe.ofertas.cazador.ui.theme.CazadorTheme
import pe.ofertas.cazador.widget.DealsWidgetProvider
import pe.ofertas.cazador.worker.DealsSyncWorker

class MainActivity : ComponentActivity() {

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* no-op */ }

    private var liveSearchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val repo = DealsRepository(applicationContext)
        val liveSearch = LiveSearchService(applicationContext)
        DealsSyncWorker.schedule(this, repo.syncIntervalMinutes)

        setContent {
            CazadorTheme {
                var feed by remember { mutableStateOf<DealsFeed?>(repo.getCachedFeed()) }
                var favorites by remember { mutableStateOf<List<Deal>>(repo.getFavorites()) }
                var isLoading by remember { mutableStateOf(false) }
                var errorMsg by remember { mutableStateOf<String?>(null) }
                var feedUrl by remember { mutableStateOf(repo.feedUrl) }
                var minDiscount by remember { mutableStateOf(repo.minDiscount) }
                var syncMinutes by remember { mutableStateOf(repo.syncIntervalMinutes) }
                var gridColumns by remember { mutableStateOf(repo.gridColumns) }

                var liveResults by remember { mutableStateOf<List<Deal>>(emptyList()) }
                var isLiveSearchingFast by remember { mutableStateOf(false) }
                var isLiveSearchingFalabella by remember { mutableStateOf(false) }
                var lastLiveQuery by remember { mutableStateOf("") }

                fun refresh() {
                    isLoading = true
                    errorMsg = null
                    lifecycleScope.launch {
                        val cloudDeferred = async { withContext(Dispatchers.IO) { repo.fetchDeals() } }
                        val liveDeferred = async {
                            runCatching { liveSearch.fetchLiveTopDiscounts(minDiscount) }.getOrDefault(emptyList())
                        }

                        val cloudRes = cloudDeferred.await()
                        val liveDeals = liveDeferred.await()

                        val cloudFeed = cloudRes.getOrNull()
                        if (cloudFeed != null || liveDeals.isNotEmpty()) {
                            val mergedMap = LinkedHashMap<String, Deal>()
                            // Prioriza los precios en vivo recién consultados desde las tiendas
                            liveDeals.forEach { mergedMap[it.id] = it }
                            cloudFeed?.deals?.forEach { if (!mergedMap.containsKey(it.id)) mergedMap[it.id] = it }

                            val mergedList = mergedMap.values
                                .filter { it.discountPct >= minDiscount }
                                .sortedWith(
                                    compareByDescending<Deal> { it.isHighResale }
                                        .thenByDescending { it.discountPct }
                                        .thenByDescending { it.resaleScore }
                                        .thenByDescending { it.isVerifiedSeller }
                                        .thenByDescending { it.savings }
                                )

                            val trackedList = withContext(Dispatchers.IO) {
                                val list = repo.applyLocalNewTracking(mergedList, commitSeen = true)
                                val newlyAdded = list.filter { it.isNew }
                                if (newlyAdded.isNotEmpty()) {
                                    pe.ofertas.cazador.worker.DealNotificationHelper.notifyNewDeals(
                                        applicationContext,
                                        newlyAdded
                                    )
                                }
                                list
                            }

                            val nowLabel = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                            val finalUpdated = if (liveDeals.isNotEmpty()) {
                                "En vivo $nowLabel (Nube: ${cloudFeed?.updatedAt ?: "hoy"})"
                            } else {
                                cloudFeed?.updatedAt ?: "Hoy $nowLabel"
                            }

                            feed = DealsFeed(
                                updatedAt = finalUpdated,
                                minDiscount = minDiscount,
                                rejectedFakeCount = cloudFeed?.rejectedFakeCount ?: 0,
                                total = trackedList.size,
                                deals = trackedList
                            )
                            DealsWidgetProvider.updateAll(applicationContext)
                        } else {
                            errorMsg = cloudRes.exceptionOrNull()?.message ?: "Error de red"
                        }
                        isLoading = false
                    }
                }

                fun runLiveMultiStoreSearch(query: String) {
                    val trimmed = query.trim()
                    if (trimmed.isEmpty()) return
                    liveSearchJob?.cancel()
                    lastLiveQuery = trimmed
                    liveResults = emptyList()
                    isLiveSearchingFast = true
                    isLiveSearchingFalabella = true

                    liveSearchJob = lifecycleScope.launch {
                        var rawAcc = emptyList<Deal>()

                        val falabellaGroupDeferred = launch {
                            liveSearch.searchFalabellaGroupLive(trimmed) { partialDeals ->
                                rawAcc = (rawAcc + partialDeals).distinctBy { it.id }
                                liveResults = liveSearch.enrichWithCrossStoreMedian(rawAcc, trimmed)
                            }
                            isLiveSearchingFalabella = false
                        }

                        val fastDeals = liveSearch.searchFastStores(trimmed)
                        rawAcc = (rawAcc + fastDeals).distinctBy { it.id }
                        liveResults = liveSearch.enrichWithCrossStoreMedian(rawAcc, trimmed)
                        isLiveSearchingFast = false

                        falabellaGroupDeferred.join()
                    }
                }

                LaunchedEffect(Unit) {
                    refresh()
                }

                DealsScreen(
                    feed = feed,
                    isLoading = isLoading,
                    errorMsg = errorMsg,
                    currentFeedUrl = feedUrl,
                    currentMinDiscount = minDiscount,
                    currentSyncMinutes = syncMinutes,
                    currentGridColumns = gridColumns,
                    favorites = favorites,
                    liveResults = liveResults,
                    isLiveSearchingFast = isLiveSearchingFast,
                    isLiveSearchingFalabella = isLiveSearchingFalabella,
                    lastLiveQuery = lastLiveQuery,
                    onToggleFavorite = { deal ->
                        val (added, updatedList) = repo.toggleFavorite(deal)
                        favorites = updatedList
                        added
                    },
                    onRunLiveSearch = { q -> runLiveMultiStoreSearch(q) },
                    onChangeGridColumns = { newCols ->
                        repo.gridColumns = newCols
                        gridColumns = newCols
                    },
                    onRefresh = { refresh() },
                    onSaveSettings = { newUrl, newMin, newSyncMin ->
                        repo.feedUrl = newUrl
                        repo.minDiscount = newMin
                        repo.syncIntervalMinutes = newSyncMin
                        feedUrl = newUrl
                        minDiscount = newMin
                        syncMinutes = newSyncMin
                        DealsSyncWorker.schedule(this@MainActivity, newSyncMin)
                        repo.getCachedFeed()?.let {
                            feed = it
                            DealsWidgetProvider.updateAll(applicationContext)
                        }
                        refresh()
                    }
                )
            }
        }
    }
}
