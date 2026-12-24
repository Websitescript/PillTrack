package com.pilltack.app.notify

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.pilltack.app.data.Fmt
import com.pilltack.app.data.Medicine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Spoken reminders with the phone's own text-to-speech engine. Fails silently if no engine is installed. */
object Speaker {
    fun textFor(m: Medicine): String {
        val amount = if (m.form == "Tablet" || m.form == "Capsule")
            "${m.doseAmount} ${m.form.lowercase()}" + (if (m.doseAmount > 1) "s" else "") else m.form.lowercase()
        val meal = Fmt.meal(m.mealNote).lowercase()
        return "Time to take your medicine. ${m.name}. $amount." + (if (meal.isNotBlank()) " $meal." else "")
    }

    suspend fun say(ctx: Context, text: String, delayMs: Long = 0) {
        if (delayMs > 0) delay(delayMs)
        // Must run on the main thread; capped so a broadcast receiver never overruns its time limit.
        withTimeoutOrNull(7000) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    var tts: TextToSpeech? = null
                    fun finish() { tts?.shutdown(); if (cont.isActive) cont.resume(Unit) }
                    tts = TextToSpeech(ctx.applicationContext) { status ->
                        if (status != TextToSpeech.SUCCESS) { finish(); return@TextToSpeech }
                        tts?.setAudioAttributes(AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) { finish() }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) { finish() }
                        })
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pilltrack")
                    }
                    cont.invokeOnCancellation { tts?.shutdown() }
                }
            }
        }
    }
}
