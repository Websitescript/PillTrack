package com.pilltack.app.ui

import com.pilltack.app.data.Medicine
import java.time.LocalDate
import java.time.LocalTime

sealed class VoiceCmd {
    data class Add(val med: Medicine) : VoiceCmd()
    data class Remove(val med: Medicine) : VoiceCmd()
    data class Mark(val med: Medicine, val status: String) : VoiceCmd()
    data class Edit(val after: Medicine, val changes: List<String>) : VoiceCmd()
    data class SetStatus(val med: Medicine, val status: String) : VoiceCmd()
    data class Error(val message: String) : VoiceCmd()
}

/**
 * Understands spoken or typed commands such as
 *  "add medicine Glimisave M1 for each day after food at 7 am"
 *  "remove Glimisave M1", "mark Glimisave M1 as taken", "skip Glimisave M1",
 *  "change Glimisave M1 to after food at 8 pm", "pause Glimisave M1".
 * Runs fully on the phone (no internet) once the speech has been turned into text.
 */
object VoiceParser {
    private val numberWords = mapOf(
        "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6",
        "seven" to "7", "eight" to "8", "nine" to "9", "ten" to "10", "eleven" to "11", "twelve" to "12"
    )

    fun normalize(raw: String): String {
        var t = raw.lowercase()
        t = t.replace(Regex("a\\.\\s?m\\.?"), "am").replace(Regex("p\\.\\s?m\\.?"), "pm")
        t = t.replace(Regex("[,!?;]"), " ").replace(".", " ")
        t = t.replace(Regex("\\b(ok|okay|hey)\\s+google\\b"), " ")
        t = t.replace(Regex("\\b(in|on|to|inside|using|from|into)\\s+(the\\s+)?pill\\s?t(r)?ack(\\s+app)?\\b"), " ")
        t = t.replace(Regex("\\bpill\\s?t(r)?ack\\b"), " ")
        t = t.split(" ").joinToString(" ") { numberWords[it] ?: it }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun n(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun title(s: String): String {
        val joined = s.replace(Regex("\\b([a-z]) (\\d+)\\b"), "$1$2")          // "m 1" -> "m1"
        return joined.split(" ").filter { it.isNotBlank() }.joinToString(" ") { w ->
            if (w.any { it.isDigit() } && w.length <= 4) w.uppercase() else w.replaceFirstChar { c -> c.uppercase() }
        }
    }

    fun times(t0: String): List<LocalTime> {
        val t = Regex("(\\d{1,2}(?::\\d{2})?)\\s+and\\s+(\\d{1,2}(?::\\d{2})?\\s*(am|pm))")
            .replace(t0) { "${it.groupValues[1]} ${it.groupValues[3]} and ${it.groupValues[2]}" }
        val out = mutableListOf<LocalTime>()
        Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b").findAll(t).forEach {
            var h = it.groupValues[1].toInt()
            val m = it.groupValues[2].ifEmpty { "0" }.toInt()
            if (h in 1..12 && m in 0..59) {
                if (h == 12) h = 0
                if (it.groupValues[3] == "pm") h += 12
                out += LocalTime.of(h, m)
            }
        }
        if (out.isEmpty()) {
            // "at 7" with no am/pm: 7-11 = morning, 12 = noon, 1-6 = afternoon/evening, 13-23 = 24-hour clock
            Regex("\\bat\\s+(\\d{1,2})(?::(\\d{2}))?\\b(?!\\s*(?:days?|doses?|tablets?|times?|am|pm))").findAll(t).forEach {
                val h = it.groupValues[1].toInt()
                val m = it.groupValues[2].ifEmpty { "0" }.toInt()
                val hh = if (h > 12) h else if (h == 12) 12 else if (h >= 7) h else h + 12
                if (hh in 0..23 && m in 0..59) out += LocalTime.of(hh, m)
            }
        }
        if (out.isEmpty()) {
            when {
                Regex("\\b(twice|2 times)\\b").containsMatchIn(t) -> out += listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))
                Regex("\\b(thrice|3 times)\\b").containsMatchIn(t) ->
                    out += listOf(LocalTime.of(8, 0), LocalTime.of(14, 0), LocalTime.of(20, 0))
                Regex("\\b4 times\\b").containsMatchIn(t) ->
                    out += listOf(LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(16, 0), LocalTime.of(20, 0))
                else -> {
                    if (Regex("\\bmorning\\b").containsMatchIn(t)) out += LocalTime.of(8, 0)
                    if (Regex("\\bnoon\\b").containsMatchIn(t)) out += LocalTime.of(12, 0)
                    if (Regex("\\bafternoon\\b").containsMatchIn(t)) out += LocalTime.of(14, 0)
                    if (Regex("\\bevening\\b").containsMatchIn(t)) out += LocalTime.of(18, 0)
                    if (Regex("\\b(night|bedtime)\\b").containsMatchIn(t)) out += LocalTime.of(21, 0)
                }
            }
        }
        return out.distinct().sorted()
    }

    /** null = not mentioned, "" = any time. */
    fun meal(t: String): String? = when {
        Regex("\\bempty stomach\\b").containsMatchIn(t) -> "EMPTY"
        Regex("\\bbefore (food|meals?|eating|breakfast|lunch|dinner)\\b").containsMatchIn(t) -> "BEFORE_FOOD"
        Regex("\\bafter (food|meals?|eating|breakfast|lunch|dinner)\\b").containsMatchIn(t) -> "AFTER_FOOD"
        Regex("\\bwith (food|meals?|milk|breakfast|lunch|dinner)\\b").containsMatchIn(t) -> "WITH_FOOD"
        Regex("\\b(any time|anytime)\\b").containsMatchIn(t) -> ""
        else -> null
    }

    class Sched(val type: String, val weekdays: Int = 0, val interval: Int = 2)

    fun schedule(t: String): Sched? {
        Regex("\\bevery (\\d+) days?\\b").find(t)?.let {
            val k = it.groupValues[1].toInt()
            if (k >= 2) return Sched("INTERVAL", interval = k)
        }
        if (Regex("\\b(alternate days?|every other day|every second day|every 2nd day)\\b").containsMatchIn(t)) return Sched("INTERVAL", interval = 2)
        var mask = 0
        listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday").forEachIndexed { i, d ->
            if (Regex("\\b${d}s?\\b").containsMatchIn(t)) mask = mask or (1 shl i)
        }
        if (Regex("\\bweekends?\\b").containsMatchIn(t)) mask = mask or (1 shl 5) or (1 shl 6)
        if (Regex("\\bweekdays?\\b").containsMatchIn(t)) mask = mask or 0b11111
        if (mask != 0) return Sched("WEEKDAYS", weekdays = mask)
        if (Regex("\\b(every ?day|each day|daily|everyday|per day)\\b").containsMatchIn(t)) return Sched("DAILY")
        return null
    }

    class Dur(val type: String, val days: Int = 0, val doses: Int = 0)

    fun duration(t: String): Dur? {
        Regex("\\bfor (\\d+) (days?|weeks?|months?)\\b").find(t)?.let {
            val k = it.groupValues[1].toInt()
            val d = when { it.groupValues[2].startsWith("week") -> k * 7; it.groupValues[2].startsWith("month") -> k * 30; else -> k }
            return Dur("DAYS", days = d)
        }
        Regex("\\bfor (\\d+) (doses?|tablets?|capsules?|pills?)\\b").find(t)?.let {
            return Dur("DOSES", doses = it.groupValues[1].toInt())
        }
        return null
    }

    private fun form(t: String): String? =
        listOf("tablet", "capsule", "syrup", "injection", "drops", "inhaler", "cream", "liquid")
            .firstOrNull { Regex("\\b${it}s?\\b").containsMatchIn(t) }?.replaceFirstChar { it.uppercase() }

    private fun timesText(l: List<LocalTime>) = l.joinToString(", ") { it.toString() }

    fun findMed(t: String, meds: List<Medicine>): Medicine? {
        val tn = n(t)
        meds.sortedByDescending { it.name.length }.firstOrNull { n(it.name).isNotEmpty() && tn.contains(n(it.name)) }?.let { return it }
        val words = t.split(" ").filter { it.length > 2 }
        var best: Medicine? = null
        var bestScore = 0.0
        for (m in meds) {
            val parts = m.name.lowercase().split(" ", "-").filter { it.isNotBlank() }
            if (parts.isEmpty()) continue
            val hit = parts.count { p -> words.any { w -> w.contains(p) || p.contains(w) } }
            val score = hit.toDouble() / parts.size
            if (score > bestScore) { bestScore = score; best = m }
        }
        return if (bestScore >= 0.5) best else null
    }

    private fun notFound(meds: List<Medicine>) = VoiceCmd.Error(
        if (meds.isEmpty()) "You have no medicines in PillTrack yet."
        else "I couldn't find that medicine. You have: " + meds.take(6).joinToString(", ") { it.name }
    )

    fun parse(raw: String, meds: List<Medicine>, today: LocalDate = LocalDate.now()): VoiceCmd {
        val t = normalize(raw)
        if (t.isBlank()) return VoiceCmd.Error("I didn't hear anything. Try again.")
        val add = Regex("^(please )?(add|create|new|insert|setup|set up)\\b( a| an| new)?( medicines?| medications?| tablets?| capsules?| syrup| drops)?( called| named)?")
        val remove = Regex("^(please )?(remove|delete|erase|cancel)\\b")
        val edit = Regex("^(please )?(edit|change|update|modify|reschedule|set)\\b")
        val pause = Regex("^(please )?(pause|hold)\\b")
        val resume = Regex("^(please )?(resume|restart|unpause|reactivate)\\b")
        val stop = Regex("^(please )?(stop|archive|end|finish|complete)\\b")
        return when {
            add.containsMatchIn(t) -> parseAdd(t, add, meds, today)
            remove.containsMatchIn(t) -> findMed(t, meds)?.let { VoiceCmd.Remove(it) } ?: notFound(meds)
            edit.containsMatchIn(t) -> parseEdit(t, edit, meds, today)
            pause.containsMatchIn(t) -> findMed(t, meds)?.let { VoiceCmd.SetStatus(it, "PAUSED") } ?: notFound(meds)
            resume.containsMatchIn(t) -> findMed(t, meds)?.let { VoiceCmd.SetStatus(it, "ACTIVE") } ?: notFound(meds)
            stop.containsMatchIn(t) -> findMed(t, meds)?.let { VoiceCmd.SetStatus(it, "COMPLETED") } ?: notFound(meds)
            else -> {
                val status = when {
                    Regex("\\b(skip|skipped|skipping)\\b").containsMatchIn(t) -> "SKIPPED"
                    Regex("\\b(missed|miss)\\b").containsMatchIn(t) -> "MISSED"
                    Regex("\\b(taken|took|take|had|done|finished)\\b").containsMatchIn(t) -> "TAKEN"
                    else -> null
                }
                if (status == null) VoiceCmd.Error(
                    "Sorry, I didn't understand. Try: \u201Cadd medicine Glimisave M1 every day after food at 7 am\u201D, " +
                        "\u201Cremove Glimisave M1\u201D or \u201Cmark Glimisave M1 as taken\u201D.")
                else findMed(t, meds)?.let { VoiceCmd.Mark(it, status) } ?: notFound(meds)
            }
        }
    }

    private fun parseAdd(t: String, add: Regex, meds: List<Medicine>, today: LocalDate): VoiceCmd {
        val afterVerb = t.replaceFirst(add, "").trim()
        val cut = Regex("\\b(for|every|each|daily|everyday|at|after|before|with|on|twice|thrice|once|alternate|morning|afternoon|evening|night|noon|bedtime|from|starting|till|until|empty|per)\\b|\\b\\d{1,2}(?::\\d{2})?\\s?(?:am|pm)\\b")
            .find(afterVerb)
        val rawName = (if (cut != null) afterVerb.substring(0, cut.range.first) else afterVerb).trim()
        if (rawName.isBlank()) return VoiceCmd.Error("Tell me the medicine name, for example \u201Cadd medicine Glimisave M1 every day after food at 7 am\u201D.")
        val name = title(rawName)
        if (meds.any { n(it.name) == n(name) && it.status != "COMPLETED" })
            return VoiceCmd.Error("$name is already in PillTrack. Say \u201Cchange $name \u2026\u201D to edit it.")
        val attrs = if (cut != null) afterVerb.substring(cut.range.first) else ""
        val tm = times(attrs).ifEmpty { listOf(LocalTime.of(8, 0)) }
        val sc = schedule(attrs) ?: Sched("DAILY")
        val du = duration(attrs)
        val med = Medicine(
            name = name, form = form(t) ?: "Tablet",
            colorLeft = 0xFFE5383B.toInt(), colorRight = 0xFFFFFFFF.toInt(), colorBg = 0xFFF5A623.toInt(),
            scheduleType = sc.type, weekdays = sc.weekdays, intervalDays = sc.interval, times = timesText(tm),
            startDate = today.toEpochDay(), durationType = du?.type ?: "ONGOING", durationDays = du?.days ?: 0,
            totalDoses = du?.doses ?: 0, activeFrom = System.currentTimeMillis(), mealNote = meal(attrs) ?: ""
        )
        return VoiceCmd.Add(med)
    }

    private fun parseEdit(t: String, edit: Regex, meds: List<Medicine>, today: LocalDate): VoiceCmd {
        val med = findMed(t, meds) ?: return notFound(meds)
        val rest = t.replaceFirst(edit, " ").replace(med.name.lowercase(), " ")
        val changes = mutableListOf<String>()
        var m = med
        times(rest).takeIf { it.isNotEmpty() }?.let {
            m = m.copy(times = timesText(it)); changes += "Times: " + timesText(it)
        }
        meal(rest)?.let {
            m = m.copy(mealNote = it); changes += "Take it: " + (com.pilltack.app.data.Fmt.meal(it).ifBlank { "any time" })
        }
        schedule(rest)?.let {
            m = m.copy(scheduleType = it.type, weekdays = it.weekdays, intervalDays = it.interval)
            changes += "Schedule: " + freqText(m, true).substringBefore(" \u00B7")
        }
        duration(rest)?.let {
            m = m.copy(durationType = it.type, durationDays = it.days, totalDoses = it.doses, startDate = today.toEpochDay())
            changes += "Duration: " + durationText(m)
        }
        if (changes.isEmpty()) return VoiceCmd.Error(
            "Tell me what to change, for example \u201Cchange ${med.name} to after food\u201D or \u201Cchange ${med.name} time to 8 pm\u201D.")
        return VoiceCmd.Edit(m.copy(activeFrom = System.currentTimeMillis()), changes)
    }
}
