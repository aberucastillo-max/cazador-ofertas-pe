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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ofertas.cazador.data.DealsRepository
import pe.ofertas.cazador.model.DealsFeed
import pe.ofertas.cazador.ui.DealsScreen
import pe.ofertas.cazador.ui.theme.CazadorTheme
import pe.ofertas.cazador.widget.DealsWidgetProvider
import pe.ofertas.cazador.worker.DealsSyncWorker

class MainActivity : ComponentActivity() {

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* no-op */ }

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
        // Programa trabajo en 2do plano según el intervalo configurado (por defecto 60 min = cada hora)
        DealsSyncWorker.schedule(this, repo.syncIntervalMinutes)

        setContent {
            CazadorTheme {
                var feed by remember { mutableStateOf<DealsFeed?>(repo.getCachedFeed()) }
                var isLoading by remember { mutableStateOf(false) }
                var errorMsg by remember { mutableStateOf<String?>(null) }
                var feedUrl by remember { mutableStateOf(repo.feedUrl) }
                var minDiscount by remember { mutableStateOf(repo.minDiscount) }
                var syncMinutes by remember { mutableStateOf(repo.syncIntervalMinutes) }
                var gridColumns by remember { mutableStateOf(repo.gridColumns) }

                fun refresh() {
                    isLoading = true
                    errorMsg = null
                    lifecycleScope.launch {
                        val res = withContext(Dispatchers.IO) { repo.fetchDeals() }
                        res.onSuccess {
                            feed = it
                            DealsWidgetProvider.updateAll(applicationContext)
                        }.onFailure {
                            errorMsg = it.message ?: "Error de red"
                        }
                        isLoading = false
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
                        // Re-filtra caché de inmediato mientras refresca de red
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
