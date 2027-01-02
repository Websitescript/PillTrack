package com.pilltack.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Backup / restore of all medicines, history and settings as one readable JSON file. */
object Backup {
    private fun med(m: Medicine) = JSONObject().apply {
        put("id", m.id); put("name", m.name); put("form", m.form); put("strength", m.strength); put("unit", m.unit)
        put("shape", m.shape); put("colorLeft", m.colorLeft); put("colorRight", m.colorRight); put("colorBg", m.colorBg)
        put("notes", m.notes); put("scheduleType", m.scheduleType); put("weekdays", m.weekdays); put("intervalDays", m.intervalDays)
        put("dates", m.dates); put("times", m.times); put("doseAmount", m.doseAmount); put("startDate", m.startDate)
        put("durationType", m.durationType); put("durationDays", m.durationDays); put("endDate", m.endDate)
        put("totalDoses", m.totalDoses); put("status", m.status); put("pillsLeft", m.pillsLeft); put("refillAt", m.refillAt)
        put("activeFrom", m.activeFrom); put("mealNote", m.mealNote); put("barcode", m.barcode)
    }

    private fun dose(d: Dose) = JSONObject().apply {
        put("id", d.id); put("medicineId", d.medicineId); put("scheduledAt", d.scheduledAt); put("status", d.status)
        put("actualAt", d.actualAt); put("medName", d.medName); put("medDetail", d.medDetail)
    }

    private fun toMed(o: JSONObject) = Medicine(
        id = o.optLong("id"), name = o.optString("name"), form = o.optString("form", "Tablet"),
        strength = o.optString("strength"), unit = o.optString("unit", "mg"), shape = o.optInt("shape"),
        colorLeft = o.optInt("colorLeft", 0xFFE5383B.toInt()), colorRight = o.optInt("colorRight", 0xFFFFFFFF.toInt()),
        colorBg = o.optInt("colorBg", 0xFFF5A623.toInt()), notes = o.optString("notes"),
        scheduleType = o.optString("scheduleType", "DAILY"), weekdays = o.optInt("weekdays"),
        intervalDays = o.optInt("intervalDays", 2), dates = o.optString("dates"), times = o.optString("times", "08:00"),
        doseAmount = o.optInt("doseAmount", 1), startDate = o.optLong("startDate"),
        durationType = o.optString("durationType", "ONGOING"), durationDays = o.optInt("durationDays"),
        endDate = o.optLong("endDate"), totalDoses = o.optInt("totalDoses"), status = o.optString("status", "ACTIVE"),
        pillsLeft = o.optInt("pillsLeft", -1), refillAt = o.optInt("refillAt", -1),
        activeFrom = o.optLong("activeFrom"), mealNote = o.optString("mealNote", ""), barcode = o.optString("barcode", "")
    )

    private fun toDose(o: JSONObject) = Dose(
        id = o.optLong("id"), medicineId = o.optLong("medicineId"), scheduledAt = o.optLong("scheduledAt"),
        status = o.optString("status", "PENDING"), actualAt = o.optLong("actualAt"),
        medName = o.optString("medName"), medDetail = o.optString("medDetail")
    )

    suspend fun export(repo: Repo): String {
        val (meds, doses) = repo.snapshot()
        val p = repo.prefsNow()
        return JSONObject().apply {
            put("app", "PillTrack")
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("prefs", JSONObject().apply {
                put("snooze", p.snooze); put("h24", p.h24); put("notif", p.notif); put("alarm", p.alarm)
                put("live", p.live); put("theme", p.theme); put("speak", p.speak)
            })
            put("medicines", JSONArray().apply { meds.forEach { put(med(it)) } })
            put("doses", JSONArray().apply { doses.forEach { put(dose(it)) } })
        }.toString(2)
    }

    fun looksValid(json: String): Boolean = try {
        val o = JSONObject(json)
        o.optString("app") == "PillTrack" && o.has("medicines")
    } catch (e: Exception) { false }

    /** Replaces everything on this phone with the backup. Returns (medicines, history entries). */
    suspend fun import(repo: Repo, json: String): Pair<Int, Int> {
        val root = JSONObject(json)
        val ma = root.getJSONArray("medicines")
        val meds = (0 until ma.length()).map { toMed(ma.getJSONObject(it)) }
        val da = root.optJSONArray("doses")
        val doses = if (da == null) emptyList() else (0 until da.length()).map { toDose(da.getJSONObject(it)) }
        repo.restore(meds, doses)
        root.optJSONObject("prefs")?.let {
            repo.applyPrefs(it.optInt("snooze", 10), it.optBoolean("h24", false), it.optBoolean("notif", true),
                it.optBoolean("alarm", true), it.optBoolean("live", true), it.optString("theme", "SYSTEM"), it.optBoolean("speak", true))
        }
        return meds.size to doses.size
    }
}
