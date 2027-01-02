package com.pilltack.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pilltack.app.PillApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Handles alarm fires, notification/widget buttons, and system events (boot, clock/zone change, app update). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val repo = (ctx.applicationContext as PillApp).repo
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dose = intent.getLongExtra("dose", 0L)
                var toSpeak: String? = null
                when (intent.action) {
                    Reminders.FIRE -> {
                        val id = intent.getLongExtra("med", 0L)
                        val at = intent.getLongExtra("at", 0L)
                        val m = repo.getMed(id)
                        if (m != null && m.status == "ACTIVE") {
                            val d = repo.ensureDose(m, at)
                            val p = repo.prefsNow()
                            if (d.status == "PENDING" && p.notif) {
                                Reminders.show(ctx, m, d, p.snooze, p.h24, p.alarm, p.live)
                                if (p.speak) toSpeak = Speaker.textFor(m)
                            }
                        }
                        repo.refresh(id, maxOf(at, System.currentTimeMillis()))   // next alarm first, speech last
                    }
                    Reminders.SNOOZE_FIRE -> {
                        val d = repo.getDose(dose)
                        val m = d?.let { repo.getMed(it.medicineId) }
                        val p = repo.prefsNow()
                        if (d != null && m != null && d.status == "PENDING" && p.notif) {
                            Reminders.show(ctx, m, d, p.snooze, p.h24, p.alarm, p.live)
                            if (p.speak) toSpeak = Speaker.textFor(m)
                        }
                    }
                    Reminders.TAKEN -> {
                        val name = repo.getDose(dose)?.medName ?: ""
                        Reminders.dismiss(ctx, dose); repo.mark(dose, "TAKEN")
                        if (intent.getLongExtra("widget", 0L) == 1L) {      // tapped on the widget: show a short confirmation
                            repo.widgetFlash("Marked as taken", name, true); delay(2200); repo.updateWidget()
                        }
                    }
                    Reminders.SKIP -> {
                        val name = repo.getDose(dose)?.medName ?: ""
                        Reminders.dismiss(ctx, dose); repo.mark(dose, "SKIPPED")
                        if (intent.getLongExtra("widget", 0L) == 1L) {
                            repo.widgetFlash("Skipped", name, false); delay(2200); repo.updateWidget()
                        }
                    }
                    Reminders.SNOOZE -> { Reminders.dismiss(ctx, dose); repo.snooze(dose, repo.prefsNow().snooze) }
                    Reminders.TEST_FIRE -> {
                        val p = repo.prefsNow()
                        Reminders.showTest(ctx, p.snooze, p.alarm, p.live)
                        if (p.speak) toSpeak = "Time to take your medicine. Test medicine."
                    }
                    else -> repo.sweep()   // boot, time/zone change, app update, exact-alarm permission change
                }
                toSpeak?.let { Speaker.say(ctx, it, delayMs = 1500) }
            } finally {
                pending.finish()
            }
        }
    }
}
