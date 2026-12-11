package com.studypet

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Mission(var title: String, var minutes: Int, var reward: String)

object Store {
    private lateinit var sp: SharedPreferences
    val missions = ArrayList<Mission>()
    var idx = 0
    var prog = 0.0          // seconds of focused study toward the current mission
    var total = 0.0         // seconds focused today
    var date = ""
    var panelOpen = true
    var blockOnlyStudying = false
    var snow = false
    var studying = false
    var phase = "work"
    var phaseEnd = 0L
    var freeUntil = 0L
    var pendingReward: String? = null
    val blocked = HashSet<String>()

    val KNOWN_APPS = listOf(
        "TikTok" to "com.zhiliaoapp.musically",
        "TikTok (Asia)" to "com.ss.android.ugc.trill",
        "Facebook" to "com.facebook.katana",
        "Facebook Lite" to "com.facebook.lite",
        "Instagram" to "com.instagram.android",
        "Snapchat" to "com.snapchat.android",
        "X / Twitter" to "com.twitter.android",
        "Reddit" to "com.reddit.frontpage",
        "YouTube" to "com.google.android.youtube",
        "Messenger" to "com.facebook.orca"
    )

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private var inited = false

    fun init(ctx: Context) {
        if (inited) return
        inited = true
        sp = ctx.applicationContext.getSharedPreferences("studypet", Context.MODE_PRIVATE)
        Texts.load(ctx)
        missions.clear()
        val ms = sp.getString("missions", null)
        if (ms != null) {
            try {
                val a = JSONArray(ms)
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    missions.add(Mission(o.getString("title"), o.getInt("minutes"), o.getString("reward")))
                }
            } catch (e: Exception) { missions.clear() }
        }
        if (missions.isEmpty()) for (m in Texts.defaultMissions) missions.add(Mission(m.title, m.minutes, m.reward))
        idx = sp.getInt("idx", 0)
        prog = sp.getFloat("prog", 0f).toDouble()
        total = sp.getFloat("total", 0f).toDouble()
        date = sp.getString("date", today()) ?: today()
        panelOpen = sp.getBoolean("panelOpen", true)
        blockOnlyStudying = sp.getBoolean("blockOnlyStudying", false)
        snow = sp.getBoolean("snow", false)
        blocked.clear()
        val b = sp.getStringSet("blocked", null)
        if (b != null) blocked.addAll(b)
        else for (p in KNOWN_APPS) if (p.second != "com.google.android.youtube" && p.second != "com.facebook.orca") blocked.add(p.second)
        if (date != today()) { date = today(); idx = 0; prog = 0.0; total = 0.0 }
        if (idx > missions.size) idx = missions.size
    }

    fun checkDay() {
        if (date != today()) { date = today(); idx = 0; prog = 0.0; total = 0.0; save() }
    }

    fun targetSecs(i: Int): Int = maxOf(1, missions[i].minutes) * 60

    fun state(i: Int): String = when {
        i < idx -> "done"
        i == idx -> if (prog >= targetSecs(i)) "ready" else "active"
        else -> "locked"
    }

    fun startStudy() {
        studying = true; phase = "work"; phaseEnd = System.currentTimeMillis() + PetService.STUDY_MIN * 60000L
        freeUntil = 0L
        PetService.instance?.studyStarted()
    }

    fun stopStudy() {
        studying = false
        PetService.instance?.studyStopped()
    }

    /** Claims the active mission if it is complete. Returns the reward key, or null. */
    fun claim(): String? {
        if (idx >= missions.size || prog < targetSecs(idx)) return null
        val m = missions[idx]
        prog = maxOf(0.0, prog - targetSecs(idx))
        idx += 1
        save()
        return m.reward
    }

    fun save() {
        val a = JSONArray()
        for (m in missions) a.put(JSONObject().put("title", m.title).put("minutes", m.minutes).put("reward", m.reward))
        sp.edit()
            .putString("missions", a.toString()).putInt("idx", idx)
            .putFloat("prog", prog.toFloat()).putFloat("total", total.toFloat())
            .putString("date", date).putBoolean("panelOpen", panelOpen)
            .putBoolean("blockOnlyStudying", blockOnlyStudying).putBoolean("snow", snow)
            .putStringSet("blocked", HashSet(blocked))
            .apply()
    }
}
