package com.pilltack.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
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
        fun views(ctx: Context, name: String, whenText: String, dueDoseId: Long? = null): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_next)
            rv.setTextViewText(R.id.w_name, name)
            rv.setTextViewText(R.id.w_when, whenText)
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            rv.setOnClickPendingIntent(R.id.w_root, open)
            if (dueDoseId != null) {
                rv.setViewVisibility(R.id.w_taken, View.VISIBLE)
                rv.setViewVisibility(R.id.w_icon, View.GONE)      // more room for the name while the button shows
                rv.setOnClickPendingIntent(R.id.w_taken, Reminders.takenIntent(ctx, dueDoseId))
            } else {
                rv.setViewVisibility(R.id.w_taken, View.GONE)
                rv.setViewVisibility(R.id.w_icon, View.VISIBLE)
            }
            return rv
        }
    }
}
