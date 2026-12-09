package pe.ofertas.cazador.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import pe.ofertas.cazador.data.DealsRepository
import pe.ofertas.cazador.data.LiveSearchService
import pe.ofertas.cazador.model.Deal
import pe.ofertas.cazador.widget.DealsWidgetProvider
import java.util.concurrent.TimeUnit

class DealsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repo = DealsRepository(applicationContext)
        val liveSearch = LiveSearchService(applicationContext)

        val cloudDeferred = async { repo.fetchDeals() }
        val liveDeferred = async {
            runCatching { liveSearch.fetchLiveTopDiscounts(repo.minDiscount) }.getOrDefault(emptyList())
        }

        val cloudFeed = cloudDeferred.await().getOrNull()
        val liveDeals = liveDeferred.await()

        if (cloudFeed == null && liveDeals.isEmpty()) {
            return@withContext Result.retry()
        }

        val mergedMap = LinkedHashMap<String, Deal>()
        liveDeals.forEach { mergedMap[it.id] = it }
        cloudFeed?.deals?.forEach { if (!mergedMap.containsKey(it.id)) mergedMap[it.id] = it }

        val mergedList = mergedMap.values
            .filter { it.discountPct >= repo.minDiscount }
            .sortedWith(
                compareByDescending<Deal> { it.isHighResale }
                    .thenByDescending { it.discountPct }
                    .thenByDescending { it.resaleScore }
                    .thenByDescending { it.isVerifiedSeller }
                    .thenByDescending { it.savings }
            )

        DealsWidgetProvider.updateAll(applicationContext)

        val seen = repo.getSeenIds().toMutableSet()
        val tracked = repo.applyLocalNewTracking(mergedList, commitSeen = true)
        val newDeals = tracked.filter { it.isNew || it.id !in seen }

        if (newDeals.isNotEmpty() && seen.isNotEmpty()) {
            DealNotificationHelper.notifyNewDeals(applicationContext, newDeals)
        } else if (newDeals.isNotEmpty() && seen.isEmpty()) {
            // Primera ejecución: notifica el top 6 para confirmar que las alertas están activas
            DealNotificationHelper.notifyNewDeals(applicationContext, newDeals.take(6))
        }

        seen.addAll(tracked.map { it.id })
        repo.saveSeenIds(seen)

        Result.success()
    }

    companion object {
        private const val WORK_NAME = "cazador_ofertas_periodic_sync"

        fun schedule(context: Context, intervalMinutes: Int = DealsRepository(context).syncIntervalMinutes) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val request = PeriodicWorkRequestBuilder<DealsSyncWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
