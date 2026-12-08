package pe.ofertas.cazador.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.ofertas.cazador.MainActivity
import pe.ofertas.cazador.data.DealsRepository
import pe.ofertas.cazador.model.Deal
import java.net.URL
import java.util.concurrent.TimeUnit

class DealsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repo = DealsRepository(applicationContext)
        val result = repo.fetchDeals()
        val feed = result.getOrElse { return@withContext Result.retry() }

        pe.ofertas.cazador.widget.DealsWidgetProvider.updateAll(applicationContext)

        val seen = repo.getSeenIds().toMutableSet()
        val newDeals = feed.deals.filter { it.id !in seen }

        if (newDeals.isNotEmpty()) {
            val topDeal = newDeals.first()
            showDealNotification(topDeal, newDeals.size)
            seen.addAll(newDeals.map { it.id })
            repo.saveSeenIds(seen)
        }

        Result.success()
    }

    private fun showDealNotification(topDeal: Deal, newCount: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel()

        val openAppIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val appPendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openOfferIntent = Intent(Intent.ACTION_VIEW, Uri.parse(topDeal.productUrl))
        val offerPendingIntent = PendingIntent.getActivity(
            applicationContext,
            1,
            openOfferIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bitmap: Bitmap? = runCatching {
            URL(topDeal.imageUrl).openStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()

        val title = if (newCount == 1) {
            "🔥 -${topDeal.discountPct}% en ${topDeal.store}"
        } else {
            "🔥 $newCount ofertas nuevas (top -${topDeal.discountPct}%)"
        }
        val body = "${topDeal.title} • S/ ${String.format("%.2f", topDeal.price)} (antes S/ ${String.format("%.2f", topDeal.originalPrice)})"

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(appPendingIntent)
            .addAction(android.R.drawable.ic_menu_view, "Ver oferta", offerPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (bitmap != null) {
            builder.setLargeIcon(bitmap)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(bitmap)
                    .setSummaryText(body)
            )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        NotificationManagerCompat.from(applicationContext).notify(NOTIF_ID, builder.build())
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alertas de Ofertas",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notificaciones de descuentos >= 60% en Perú"
            }
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "ofertas_pe_alerts"
        private const val NOTIF_ID = 6001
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
