package com.pilltack.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.pilltack.app.notify.Reminders
import com.pilltack.app.MainActivity
import com.pilltack.app.PillApp
import com.pilltack.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 2x1 home-screen widget: shows the next medicine, its date and time. Tap to open the app. */
class NextDoseWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { (ctx.applicationContext as PillApp).repo.updateWidget() } finally { pending.finish() }
        }
    }

    companion object {
        private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        /** Two-second confirmation shown right after Taken / Skip is tapped on the widget. */
        fun flashViews(ctx: Context, title: String, sub: String, ok: Boolean): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_done)
            rv.setTextViewText(R.id.f_title, title)
            rv.setTextViewText(R.id.f_sub, sub)
            rv.setImageViewResource(R.id.f_icon, if (ok) R.drawable.ic_done_circle else R.drawable.ic_skipped_circle)
            rv.setOnClickPendingIntent(R.id.f_root, openApp(ctx))
            return rv
        }

        fun views(ctx: Context, name: String, whenText: String, dueDoseId: Long? = null): RemoteViews {
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (dueDoseId == null) {
                // Resting state: compact card, same height as the other 2x1 widgets.
                val rv = RemoteViews(ctx.packageName, R.layout.widget_next)
                rv.setTextViewText(R.id.w_name, name)
                rv.setTextViewText(R.id.w_when, whenText)
                rv.setOnClickPendingIntent(R.id.w_root, open)
                return rv
            }
            // A dose is due: taller card with name/time on top and Skip + Taken buttons underneath.
            val rv = RemoteViews(ctx.packageName, R.layout.widget_due)
            rv.setTextViewText(R.id.d_name, name)
            rv.setTextViewText(R.id.d_when, whenText)
            rv.setOnClickPendingIntent(R.id.d_root, open)
            rv.setOnClickPendingIntent(R.id.d_taken, Reminders.takenIntent(ctx, dueDoseId))
            rv.setOnClickPendingIntent(R.id.d_skip, Reminders.skipIntent(ctx, dueDoseId))
            return rv
        }
    }
}
