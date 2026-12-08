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

        // Programa el trabajo en segundo plano cada 4 horas
        DealsSyncWorker.schedule(this)

        val repo = DealsRepository(applicationContext)

        setContent {
            CazadorTheme {
                var feed by remember { mutableStateOf<DealsFeed?>(repo.getCachedFeed()) }
                var isLoading by remember { mutableStateOf(false) }
                var errorMsg by remember { mutableStateOf<String?>(null) }
                var feedUrl by remember { mutableStateOf(repo.feedUrl) }
                var minDiscount by remember { mutableStateOf(repo.minDiscount) }

                fun refresh() {
                    isLoading = true
                    errorMsg = null
                    lifecycleScope.launch {
                        val res = withContext(Dispatchers.IO) { repo.fetchDeals() }
                        res.onSuccess {
                            feed = it
                            pe.ofertas.cazador.widget.DealsWidgetProvider.updateAll(applicationContext)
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
                    onRefresh = { refresh() },
                    onSaveSettings = { newUrl, newMin ->
                        repo.feedUrl = newUrl
                        repo.minDiscount = newMin
                        feedUrl = newUrl
                        minDiscount = newMin
                        refresh()
                    }
                )
            }
        }
    }
}
