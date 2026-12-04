package com.iqraasma3.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = update(context, mgr, ids)

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            A_PLAY -> if (!Engine.togglePlayPause()) openApp(context)
            A_NEXT -> Engine.action("nexttrack")
            A_PREV -> Engine.action("previoustrack")
            else -> super.onReceive(context, intent)
        }
    }

    private fun openApp(context: Context) {
        context.startActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    companion object {
        const val A_PLAY = "com.iqraasma3.app.WIDGET_PLAY"
        const val A_NEXT = "com.iqraasma3.app.WIDGET_NEXT"
        const val A_PREV = "com.iqraasma3.app.WIDGET_PREV"

        private fun pi(c: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                c, action.hashCode(),
                Intent(c, PlayerWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        fun update(c: Context, mgr: AppWidgetManager, ids: IntArray) {
            for (id in ids) {
                val v = RemoteViews(c.packageName, R.layout.widget_player)
                v.setTextViewText(R.id.w_title, Engine.widgetTitle())
                v.setImageViewResource(
                    R.id.w_play,
                    if (Engine.isPlaying()) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                )
                v.setOnClickPendingIntent(R.id.w_play, pi(c, A_PLAY))
                v.setOnClickPendingIntent(R.id.w_next, pi(c, A_NEXT))
                v.setOnClickPendingIntent(R.id.w_prev, pi(c, A_PREV))
                v.setOnClickPendingIntent(
                    R.id.w_title,
                    PendingIntent.getActivity(
                        c, 1, Intent(c, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
                mgr.updateAppWidget(id, v)
            }
        }
    }
}
