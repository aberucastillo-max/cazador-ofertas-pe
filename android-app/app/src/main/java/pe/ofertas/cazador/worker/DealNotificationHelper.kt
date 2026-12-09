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
import pe.ofertas.cazador.MainActivity
import pe.ofertas.cazador.model.Deal
import java.net.URL

object DealNotificationHelper {

    private const val CHANNEL_ID = "ofertas_pe_alerts_v2"
    private const val NOTIF_ID = 6002

    fun notifyNewDeals(context: Context, newDeals: List<Deal>) {
        if (newDeals.isEmpty()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_only_new", true)
        }
        val appPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val topDeal = newDeals.first()
        val openOfferIntent = Intent(Intent.ACTION_VIEW, Uri.parse(topDeal.productUrl))
        val offerPendingIntent = PendingIntent.getActivity(
            context,
            1,
            openOfferIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bitmap: Bitmap? = runCatching {
            URL(topDeal.imageUrl).openStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()

        val title = if (newDeals.size == 1) {
            "🆕 -${topDeal.discountPct}% en ${topDeal.store}: ${topDeal.title.take(35)}"
        } else {
            "🆕 ${newDeals.size} ofertas nuevas detectadas (top -${topDeal.discountPct}%)"
        }

        val inbox = NotificationCompat.InboxStyle()
            .setBigContentTitle(title)

        newDeals.take(6).forEach { d ->
            val resaleTag = if (d.isHighResale) "💰" else ""
            inbox.addLine("$resaleTag-${d.discountPct}% S/${String.format("%.0f", d.price)} • ${d.title.take(32)} (${d.store})")
        }
        if (newDeals.size > 6) {
            inbox.setSummaryText("+ ${newDeals.size - 6} ofertas nuevas más — Toca para ver todas")
        } else {
            inbox.setSummaryText("Toca para abrir las ofertas nuevas")
        }

        val summaryLine = "-${topDeal.discountPct}% ${topDeal.title} • S/ ${String.format("%.2f", topDeal.price)} (${topDeal.store})"

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setStyle(inbox)
            .setContentIntent(appPendingIntent)
            .addAction(android.R.drawable.ic_menu_view, "Ver top oferta", offerPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)

        if (bitmap != null) {
            builder.setLargeIcon(bitmap)
        }

        NotificationManagerCompat.from(context).notify(NOTIF_ID, builder.build())
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alertas de Ofertas Nuevas",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Listado de nuevas liquidaciones y caídas de precio detectadas"
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
