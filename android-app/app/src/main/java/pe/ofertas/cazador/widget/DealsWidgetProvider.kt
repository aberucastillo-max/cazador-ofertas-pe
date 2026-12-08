package pe.ofertas.cazador.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import pe.ofertas.cazador.MainActivity
import pe.ofertas.cazador.R
import pe.ofertas.cazador.data.DealsRepository
import pe.ofertas.cazador.worker.DealsSyncWorker

class DealsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            WorkManager.getInstance(context)
                .enqueue(OneTimeWorkRequestBuilder<DealsSyncWorker>().build())
            updateAll(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "pe.ofertas.cazador.ACTION_WIDGET_REFRESH"

        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, DealsWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, mgr, id)
            }
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_deals)
            val repo = DealsRepository(context)
            val feed = repo.getCachedFeed()
            val deals = feed?.deals.orEmpty().take(3)

            views.setTextViewText(R.id.widget_updated, feed?.updatedAt ?: "")

            val openAppIntent = PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_header, openAppIntent)

            val refreshIntent = PendingIntent.getBroadcast(
                context,
                11,
                Intent(context, DealsWidgetProvider::class.java).apply { action = ACTION_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh, refreshIntent)

            val rows = listOf(
                Triple(R.id.deal_row_1, R.id.deal_disc_1, Pair(R.id.deal_title_1, R.id.deal_meta_1)),
                Triple(R.id.deal_row_2, R.id.deal_disc_2, Pair(R.id.deal_title_2, R.id.deal_meta_2)),
                Triple(R.id.deal_row_3, R.id.deal_disc_3, Pair(R.id.deal_title_3, R.id.deal_meta_3))
            )

            rows.forEachIndexed { idx, (rowId, discId, textPair) ->
                val deal = deals.getOrNull(idx)
                if (deal == null) {
                    if (idx == 0) {
                        views.setViewVisibility(rowId, View.VISIBLE)
                        views.setTextViewText(discId, "INFO")
                        views.setTextViewText(textPair.first, "Toca 🔄 para cargar ofertas")
                        views.setTextViewText(textPair.second, "Configura tu feed en la app")
                        views.setOnClickPendingIntent(rowId, openAppIntent)
                    } else {
                        views.setViewVisibility(rowId, View.GONE)
                    }
                } else {
                    views.setViewVisibility(rowId, View.VISIBLE)
                    views.setTextViewText(discId, "-${deal.discountPct}%")
                    views.setTextViewText(textPair.first, deal.title)
                    views.setTextViewText(
                        textPair.second,
                        "${deal.store} • S/ ${String.format("%.2f", deal.price)} (antes S/ ${String.format("%.2f", deal.originalPrice)})"
                    )
                    val offerIntent = PendingIntent.getActivity(
                        context,
                        100 + idx,
                        Intent(Intent.ACTION_VIEW, Uri.parse(deal.productUrl)),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(rowId, offerIntent)
                }
            }

            mgr.updateAppWidget(widgetId, views)
        }
    }
}
