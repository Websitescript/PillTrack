package com.pilltack.app.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.pilltack.app.data.*
import com.pilltack.app.notify.Speaker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class ExecResult(val message: String, val openId: Long? = null)

private fun statusWord(s: String) = when (s) {
    "TAKEN" -> "taken"; "SKIPPED" -> "skipped"; "MISSED" -> "missed"
    "PAUSED" -> "paused"; "ACTIVE" -> "active again"; "COMPLETED" -> "stopped and archived"; else -> s.lowercase()
}

/** Carries out a confirmed voice command. */
suspend fun runVoice(repo: Repo, cmd: VoiceCmd, h24: Boolean): ExecResult = when (cmd) {
    is VoiceCmd.Add -> {
        val id = repo.save(cmd.med)
        ExecResult("Added ${cmd.med.name}: " + freqText(cmd.med, h24), openId = id)
    }
    is VoiceCmd.Remove -> { repo.delete(cmd.med); ExecResult("Removed ${cmd.med.name}.") }
    is VoiceCmd.Edit -> { repo.save(cmd.after); ExecResult("Updated ${cmd.after.name}.", openId = cmd.after.id) }
    is VoiceCmd.SetStatus -> {
        if (cmd.status == "ACTIVE" && cmd.med.status == "COMPLETED") repo.reactivate(cmd.med) else repo.setStatus(cmd.med, cmd.status)
        ExecResult("${cmd.med.name} is ${statusWord(cmd.status)}.")
    }
    is VoiceCmd.Mark -> {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        if (cmd.med.scheduleType == "AS_NEEDED" && cmd.status == "TAKEN") {
            repo.logNow(cmd.med)
            ExecResult("Logged a dose of ${cmd.med.name}.")
        } else {
            val slots = Planner.slotsFor(LocalDate.now(zone), repo.medicines.first(), repo.doses.first(), zone)
                .filter { it.med?.id == cmd.med.id && it.open }
            // the dose that is due (or overdue) right now, otherwise the next one today
            val slot = slots.filter { it.at <= now + 5 * 60_000 }.maxByOrNull { it.at } ?: slots.minByOrNull { it.at }
            if (slot == null) ExecResult("No dose of ${cmd.med.name} is waiting today.")
            else {
                val d = slot.dose
                if (d != null) repo.setDoseStatus(d.id, cmd.status, now) else repo.setSlotStatus(cmd.med, slot.at, cmd.status, now)
                ExecResult("Marked ${cmd.med.name} (${Fmt.time(slot.at, h24)}) as ${statusWord(cmd.status)}.")
            }
        }
    }
    is VoiceCmd.Error -> ExecResult(cmd.message)
}

@Composable
fun VoiceScreen(nav: NavHostController, repo: Repo) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val meds by repo.medicines.collectAsState(emptyList())
    val prefs by repo.prefs.collectAsState(Prefs())
    var heard by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf("") }
    var cmd by remember { mutableStateOf<VoiceCmd?>(null) }
    var result by remember { mutableStateOf<ExecResult?>(null) }

    fun handle(text: String) { heard = text; result = null; cmd = VoiceParser.parse(text, meds) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && text != null) handle(text)
    }
    fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a command, e.g. add medicine Glimisave after food at 7 am")
        try { launcher.launch(i) } catch (e: Exception) {
            Toast.makeText(ctx, "Voice input isn't available on this phone. Type the command instead.", Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(Unit) { listen() }    // start listening as soon as the screen opens

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar({ nav.popBackStack() }, null)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt("Voice command", T.h1)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(88.dp).clip(CircleShape).background(PT.Blue).clickable { listen() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Mic, "Speak", tint = Color.White, modifier = Modifier.size(40.dp))
                }
            }
            Txt("Tap the microphone and speak", T.c1, PT.Grey, Modifier.fillMaxWidth(), TextAlign.Center)
            if (heard.isNotBlank()) { Txt("I heard:", T.c1, PT.Grey); Txt("\u201C$heard\u201D", T.b2) }

            when (val c = cmd) {
                null -> {}
                is VoiceCmd.Error -> Txt(c.message, T.b3, PT.Red)
                else -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PT.Surface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (c) {
                        is VoiceCmd.Add -> {
                            Txt("Add this medicine?", T.c1, PT.Grey)
                            Txt(c.med.name, T.h2)
                            Txt(detailOf(c.med), T.b3)
                            Txt(freqText(c.med, prefs.h24), T.b3)
                            Txt(durationText(c.med), T.c1, PT.Grey)
                        }
                        is VoiceCmd.Remove -> {
                            Txt("Remove ${c.med.name}?", T.h2)
                            Txt("This deletes the medicine and its reminders. Past history stays.", T.c1, PT.Grey)
                        }
                        is VoiceCmd.Mark -> Txt("Mark ${c.med.name} as ${statusWord(c.status)}?", T.h2)
                        is VoiceCmd.SetStatus -> Txt("Mark ${c.med.name} as ${statusWord(c.status)}?", T.h2)
                        is VoiceCmd.Edit -> {
                            Txt("Update ${c.after.name}?", T.h2)
                            c.changes.forEach { Txt("\u2022 $it", T.b3) }
                        }
                        else -> {}
                    }
                    PrimaryButton("Confirm") {
                        val run = c
                        scope.launch {
                            val r = runVoice(repo, run, prefs.h24)
                            result = r; cmd = null
                            if (prefs.speak) Speaker.say(ctx, r.message)
                        }
                    }
                    SoftButton("Cancel") { cmd = null }
                }
            }

            result?.let { r ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PT.Surface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(r.message, T.b2, PT.Green)
                    r.openId?.let { id -> SoftButton("Edit details") { nav.navigate("add?med=$id") } }
                    SoftButton("Another command") { listen() }
                    PrimaryButton("Done") { nav.popBackStack() }
                }
            }

            Txt("Or type a command", T.b2, modifier = Modifier.padding(top = 8.dp))
            Field(typed, { typed = it }, "e.g. mark Glimisave M1 as taken")
            SoftButton("Run typed command") { if (typed.isNotBlank()) handle(typed) }

            Txt("What you can say", T.b2, modifier = Modifier.padding(top = 8.dp))
            listOf(
                "Add medicine Glimisave M1 for each day after food at 7 am",
                "Add medicine Vitamin D every other day at 9 pm for 30 days",
                "Remove Glimisave M1",
                "Change Glimisave M1 to before food at 8 am",
                "Mark Glimisave M1 as taken  \u00B7  skip Glimisave M1  \u00B7  Glimisave M1 missed",
                "Pause Glimisave M1  \u00B7  resume Glimisave M1  \u00B7  stop Glimisave M1"
            ).forEach { Txt("\u2022 $it", T.c1, PT.Grey) }
        }
    }
}
