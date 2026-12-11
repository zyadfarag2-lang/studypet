package com.studypet

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var missionsView: MissionsView
    private lateinit var overlayBtn: TextView
    private lateinit var a11yBtn: TextView
    private lateinit var notifBtn: TextView
    private lateinit var petBtn: TextView
    private lateinit var studyBtn: TextView
    private lateinit var studyInfo: TextView
    private var d = 1f

    private fun dp(v: Int): Int = (v * d).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        d = resources.displayMetrics.density
        Store.init(this); Atlas.load(this); Sprites.load(this)
        window.statusBarColor = Color.parseColor("#0b0e1c")
        window.navigationBarColor = Color.parseColor("#0b0e1c")
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.parseColor("#10142a"))
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(14), dp(18), dp(14), dp(28))
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(scroll)

        root.addView(label("STUDY PET", 26f, "#ffcc33", true))
        root.addView(label("Your pixel buddy lives on top of every app. It studies with you, and yells at you (and closes the app) when you open social media.", 13f, "#9fb0e8", false))

        // --- setup card
        val setup = card()
        setup.addView(label("Setup", 17f, "#ffffff", true))
        overlayBtn = actionRow(setup, "1. Display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        a11yBtn = actionRow(setup, "2. Accessibility: lets the pet close apps") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "Find 'Study Pet' and turn it on", Toast.LENGTH_LONG).show()
        }
        notifBtn = actionRow(setup, "3. Notifications (keeps the pet alive)") {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        petBtn = bigButton("TURN PET ON", "#3a7a4f") { togglePet() }
        setup.addView(petBtn)
        setup.addView(label("On Android 13+ the Accessibility switch may be greyed out. Open Settings > Apps > Study Pet > (three dots) > 'Allow restricted settings', then try again.", 11f, "#7c86a8", false))
        root.addView(setup)

        // --- study card
        val study = card()
        study.addView(label("Study session", 17f, "#ffffff", true))
        studyInfo = label("25 min study / 5 min break", 13f, "#9fb0e8", false)
        study.addView(studyInfo)
        studyBtn = bigButton("START STUDYING", "#c8102e") { toggleStudy() }
        study.addView(studyBtn)
        root.addView(study)

        // --- missions
        missionsView = MissionsView(this)
        missionsView.onClaim = { claim() }
        missionsView.onAdd = { addDialog() }
        missionsView.onDelete = { i ->
            if (i >= Store.idx && i < Store.missions.size) {
                Store.missions.removeAt(i)
                if (Store.idx > Store.missions.size) Store.idx = Store.missions.size
                Store.save(); missionsView.refresh()
            }
        }
        missionsView.onToggle = { Store.panelOpen = !Store.panelOpen; Store.save(); missionsView.refresh() }
        val mlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        mlp.topMargin = dp(12)
        root.addView(missionsView, mlp)

        // --- blocked apps
        val blk = card()
        blk.addView(label("Apps the pet will close", 17f, "#ffffff", true))
        for ((name, pkg) in Store.KNOWN_APPS) {
            blk.addView(switchRow(name, Store.blocked.contains(pkg)) { on ->
                if (on) Store.blocked.add(pkg) else Store.blocked.remove(pkg)
                Store.save()
            })
        }
        blk.addView(switchRow("Only block while I'm studying", Store.blockOnlyStudying) { on ->
            Store.blockOnlyStudying = on; Store.save()
        })
        root.addView(blk)

        // --- fun card
        val fun_ = card()
        fun_.addView(label("Extras", 17f, "#ffffff", true))
        fun_.addView(switchRow("Snow + snowman", Store.snow) { on ->
            Store.snow = on; Store.save(); PetService.instance?.setSnow(on)
        })
        fun_.addView(bigButton("CALL THE DOG", "#c9953f") { PetService.instance?.callDog() })
        fun_.addView(bigButton("MATCH QUESTION", "#3a4068") { PetService.instance?.askMatch() })
        fun_.addView(label("Tips: drag the pet and throw it! Tap = poke. Long-press = open this app. Shake the phone for an earthquake.", 11f, "#7c86a8", false))
        root.addView(fun_)
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresher)
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        Store.save()
        super.onPause()
    }

    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 500)
        }
    }

    private fun refresh() {
        val ov = Settings.canDrawOverlays(this)
        val a11y = isA11yEnabled()
        val notif = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        setState(overlayBtn, ov); setState(a11yBtn, a11y); setState(notifBtn, notif)
        val running = PetService.instance != null
        petBtn.text = if (running) "TURN PET OFF" else "TURN PET ON"
        studyBtn.text = if (Store.studying) "STOP STUDYING" else "START STUDYING"
        if (Store.studying) {
            val left = maxOf(0L, (Store.phaseEnd - System.currentTimeMillis()) / 1000)
            studyInfo.text = (if (Store.phase == "work") "Studying  " else "Break  ") + String.format("%02d:%02d", left / 60, left % 60) +
                (if (running) "" else "   (turn the pet on to see it)")
        } else studyInfo.text = "25 min study / 5 min break"
        missionsView.refresh()
    }

    private fun setState(v: TextView, ok: Boolean) {
        v.text = if (ok) "OK" else "GRANT"
        v.setBackgroundColor(Color.parseColor(if (ok) "#2e8b57" else "#c8102e"))
    }

    private fun isA11yEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(packageName) && s.contains("BlockerService")
    }

    private fun togglePet() {
        if (PetService.instance != null) {
            stopService(Intent(this, PetService::class.java))
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Display over other apps' first", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        startForegroundService(Intent(this, PetService::class.java))
    }

    private fun toggleStudy() {
        if (Store.studying) Store.stopStudy() else Store.startStudy()
        if (PetService.instance == null)
            Toast.makeText(this, "Turn the pet on so it can study with you", Toast.LENGTH_SHORT).show()
    }

    private fun claim() {
        val key = Store.claim()
        if (key == null) { missionsView.refresh(); return }
        val svc = PetService.instance
        if (svc != null) svc.playReward(key)
        else {
            Store.pendingReward = key
            Toast.makeText(this, "Reward saved. Turn the pet on to watch it!", Toast.LENGTH_LONG).show()
        }
        missionsView.refresh()
    }

    private fun addDialog() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(10), dp(20), dp(0))
        val title = EditText(this); title.hint = "Mission name (e.g. Study maths)"
        val mins = EditText(this); mins.hint = "Minutes of studying"; mins.setText("45")
        mins.inputType = InputType.TYPE_CLASS_NUMBER
        val sp = Spinner(this)
        val keys = Texts.rewards.keys.toList()
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, keys.map { Texts.rewards[it]!!.name })
        box.addView(title); box.addView(mins); box.addView(sp)
        AlertDialog.Builder(this)
            .setTitle("New mission")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val t = title.text.toString().trim().ifEmpty { "New mission" }
                val m = (mins.text.toString().toIntOrNull() ?: 30).coerceIn(1, 600)
                Store.missions.add(Mission(t, m, keys[sp.selectedItemPosition]))
                Store.save(); missionsView.refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ------------------------------------------------------------ small UI helpers
    private fun label(t: String, sizeSp: Float, color: String, bold: Boolean): TextView {
        val tv = TextView(this)
        tv.text = t; tv.textSize = sizeSp; tv.setTextColor(Color.parseColor(color))
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD)
        tv.setPadding(0, dp(4), 0, dp(4))
        return tv
    }

    private fun card(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(Color.parseColor("#1a1f36")); bg.cornerRadius = dp(10).toFloat()
        bg.setStroke(dp(2), Color.parseColor("#0b0e1c"))
        l.background = bg
        l.setPadding(dp(14), dp(12), dp(14), dp(14))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(12)
        l.layoutParams = lp
        return l
    }

    private fun actionRow(parent: LinearLayout, text: String, onClick: () -> Unit): TextView {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val t = label(text, 13f, "#d6defa", false)
        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val b = TextView(this)
        b.textSize = 12f; b.setTextColor(Color.WHITE); b.setTypeface(Typeface.DEFAULT_BOLD)
        b.gravity = Gravity.CENTER
        b.setPadding(dp(14), dp(7), dp(14), dp(7))
        b.setOnClickListener { onClick() }
        row.addView(b)
        parent.addView(row)
        return b
    }

    private fun bigButton(text: String, color: String, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = text; b.textSize = 15f; b.setTextColor(Color.WHITE); b.setTypeface(Typeface.DEFAULT_BOLD)
        b.gravity = Gravity.CENTER
        b.setBackgroundColor(Color.parseColor(color))
        b.setPadding(dp(10), dp(13), dp(10), dp(13))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10); lp.bottomMargin = dp(4)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    private fun switchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit): View {
        val sw = Switch(this)
        sw.text = text; sw.textSize = 14f; sw.setTextColor(Color.parseColor("#d6defa"))
        sw.isChecked = on
        sw.setPadding(0, dp(6), 0, dp(6))
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        return sw
    }
}
