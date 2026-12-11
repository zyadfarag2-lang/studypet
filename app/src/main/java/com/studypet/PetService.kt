package com.studypet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import kotlin.math.sqrt
import kotlin.random.Random

object Bus {
    @Volatile var foreground: String = ""
}

/** Foreground service that owns the overlay windows and runs the pet. */
class PetService : Service() {
    companion object {
        var instance: PetService? = null
        const val CHANNEL = "studypet"
        const val STUDY_MIN = 25L
        const val BREAK_MIN = 5L
    }

    lateinit var engine: PetEngine
    private lateinit var wm: WindowManager
    private var petView: PetView? = null
    private var fx: FxView? = null
    private lateinit var petLp: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var lastT = 0L
    private var lastSec = 0L
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var angryUntil = 0L
    private var lastBlock = 0L
    private var readyFor = -1
    private var asking = false
    private var choiceView: View? = null
    private var jerseyUntil = 0L
    private var nextAsk = 0L
    private var nextDog = 0L
    private var nextNight = 0L
    private var lastSave = 0L
    private var lastShake = 0L
    private var fxWasActive = false
    private var shakeCount = 0
    private var shakeWindow = 0L
    private var rewardActive: String? = null
    private lateinit var sm: SensorManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startFg()
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Display over other apps' first", Toast.LENGTH_LONG).show()
            stopSelf(); return
        }
        Store.init(this); Atlas.load(this); Sprites.load(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = resources.displayMetrics.density
        engine = PetEngine(this)
        measureScreen()
        engine.scale = Math.round(3.6f * d).coerceAtLeast(3).toFloat()
        engine.petW = (Atlas.cw * engine.scale).toInt()
        engine.petH = (Atlas.ch * engine.scale).toInt()
        engine.x = engine.screenW * 0.55f
        engine.y = engine.groundBottom - engine.petH

        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val fxLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        fxLp.gravity = Gravity.TOP or Gravity.START
        fx = FxView(this, this)
        fx!!.snowOn = Store.snow
        wm.addView(fx, fxLp)

        petLp = WindowManager.LayoutParams(
            engine.petW, engine.petH, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        petLp.gravity = Gravity.TOP or Gravity.START
        petLp.x = engine.x.toInt(); petLp.y = engine.y.toInt()
        petView = PetView(this, this)
        wm.addView(petView, petLp)

        val now = System.currentTimeMillis()
        nextAsk = now + 15 * 60000L
        nextDog = now + 2 * 60000L
        nextNight = now + 10 * 60000L
        if (Store.studying && Store.phaseEnd < now) Store.phaseEnd = now + STUDY_MIN * 60000L
        instance = this
        registerReceivers()
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(shakeListener, it, SensorManager.SENSOR_DELAY_UI) }
        say(greeting(), 6f)
        Store.pendingReward?.let { Store.pendingReward = null; playReward(it) }
        lastT = SystemClock.uptimeMillis()
        handler.post(loop)
    }

    private fun measureScreen() {
        val dm = resources.displayMetrics
        var w = dm.widthPixels
        var h = dm.heightPixels
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            w = b.width(); h = b.height()
        } else {
            @Suppress("DEPRECATION")
            val dd = wm.defaultDisplay
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            dd.getRealMetrics(m)
            w = m.widthPixels; h = m.heightPixels
        }
        var nav = 0
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        if (id > 0) nav = resources.getDimensionPixelSize(id)
        engine.screenW = w; engine.screenH = h
        engine.groundBottom = (h - nav - 4 * dm.density)
    }

    private fun startFg() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Study Pet", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("Study Pet is running")
            .setContentText("Tap to open missions")
            .setSmallIcon(android.R.drawable.star_on)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, 0x40000000) else startForeground(1, n)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(receiver) } catch (e: Exception) {}
        try { sm.unregisterListener(shakeListener) } catch (e: Exception) {}
        try { petView?.let { wm.removeView(it) } } catch (e: Exception) {}
        try { fx?.let { wm.removeView(it) } } catch (e: Exception) {}
        try { choiceView?.let { wm.removeView(it) } } catch (e: Exception) {}
        Store.save()
        instance = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ main loop
    private val loop = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val dt = minOf(100L, now - lastT)
            lastT = now
            engine.update(dt)
            applyPetPosition()
            petView?.invalidate()
            fx?.let { val act = it.step(dt / 1000f); if (act || fxWasActive) it.invalidate(); fxWasActive = act }
            if (now - lastSec >= 1000) { lastSec = now; secondTick() }
            handler.postDelayed(this, 33)
        }
    }

    fun applyPetPosition() {
        val ix = engine.x.toInt()
        val iy = engine.y.toInt()
        if (ix != lastX || iy != lastY) {
            lastX = ix; lastY = iy
            petLp.x = ix; petLp.y = iy
            try { petView?.let { wm.updateViewLayout(it, petLp) } } catch (e: Exception) {}
        }
    }

    fun say(text: String, secs: Float) { fx?.say(text, secs) }

    fun openApp() {
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        startActivity(i)
    }

    // ------------------------------------------------------------------ modes
    fun desiredMode(): Mode {
        val now = System.currentTimeMillis()
        if (now < angryUntil) return Mode.ANGRY
        if (Store.studying && Store.phase == "work") return Mode.STUDY
        return Mode.LIFE
    }

    fun isBad(pkg: String): Boolean = pkg.isNotEmpty() && Store.blocked.contains(pkg)

    fun shouldBlock(pkg: String): Boolean {
        val now = System.currentTimeMillis()
        if (!isBad(pkg)) return false
        if (Store.blockOnlyStudying && !Store.studying) return false
        if (now < Store.freeUntil || rewardActive != null) return false
        if (Store.studying && Store.phase == "break") return false
        return true
    }

    fun onBadApp(pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastBlock < 2500) return
        lastBlock = now
        angryUntil = now + 4500
        engine.cancelReward()
        val dir = if (engine.centerX < engine.screenW / 2f) 1 else -1
        engine.startAngry(dir)
        say(Texts.pick("angry"), 3.5f)
        fx?.spawnItems(6, dir)
        handler.postDelayed({
            say("Out you go!", 2f)
            fx?.spawnItems(4, dir)
            BlockerService.instance?.kickOut(pkg)
        }, 1400)
    }

    // ------------------------------------------------------------------ study / rewards
    fun playReward(key: String) {
        val def = Texts.rewards[key] ?: return
        Store.studying = false
        rewardActive = key
        val dur = def.mins * 60000L
        Store.freeUntil = System.currentTimeMillis() + dur
        engine.playReward(key, dur)
        fx?.toast("Reward unlocked!", def.name, 4f)
        if (dur == 0L) handler.postDelayed({ if (rewardActive == key) rewardActive = null }, 40000)
        else handler.postDelayed({ if (rewardActive == key) rewardActive = null }, dur + 15000)
    }

    fun studyStarted() {
        rewardActive = null
        engine.cancelReward()
        say("Let's study! Getting my desk", 5f)
    }

    fun studyStopped() { say("Okay, well done", 4f) }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            h in 5..11 -> "Good morning! Ready to study?"
            h in 12..17 -> "Hey! Ready to study?"
            h in 18..23 -> "Good evening! I'm here"
            else -> "Still awake?! Let's study a bit"
        }
    }

    private fun secondTick() {
        val now = System.currentTimeMillis()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val screenOn = pm.isInteractive
        Store.checkDay()
        if (Store.studying && now >= Store.phaseEnd) {
            if (Store.phase == "work") {
                Store.phase = "break"; Store.phaseEnd = now + BREAK_MIN * 60000L
                say("Done! Take a $BREAK_MIN-minute break", 8f)
            } else {
                Store.phase = "work"; Store.phaseEnd = now + STUDY_MIN * 60000L
                say("Break's over, back to studying", 8f)
            }
        }
        val working = Store.studying && Store.phase == "work"
        val bad = isBad(Bus.foreground)
        if (working && !bad && screenOn) {
            Store.prog += 1.0; Store.total += 1.0
            val idx = Store.idx
            if (idx < Store.missions.size && Store.prog >= Store.targetSecs(idx) && readyFor != idx) {
                readyFor = idx
                fx?.toast("Mission complete!", Store.missions[idx].title + "  ->  claim in the app", 5f)
                say("Mission done! Claim your reward", 5f)
                engine.cheer()
            }
        }
        // timer chip
        val fxv = fx
        if (fxv != null) {
            fxv.timerText = when {
                Store.studying -> {
                    val left = maxOf(0L, (Store.phaseEnd - now) / 1000)
                    (if (Store.phase == "work") "STUDY " else "BREAK ") + String.format("%02d:%02d", left / 60, left % 60)
                }
                rewardActive == "break" || rewardActive == "game" -> {
                    val left = maxOf(0L, (Store.freeUntil - now) / 1000)
                    rewardActive!!.uppercase() + " " + String.format("%02d:%02d", left / 60, left % 60)
                }
                else -> ""
            }
        }
        if (engine.mode != Mode.REWARD) engine.switchMode(desiredMode())
        if (engine.jersey && now > jerseyUntil) engine.jersey = false
        if (!Store.studying && !asking && rewardActive == null && engine.mode == Mode.LIFE && now > nextAsk) {
            nextAsk = now + (30 + Random.nextInt(20)) * 60000L
            askMatch()
        }
        if (engine.mode == Mode.LIFE && now > nextDog && fx?.dogActive() == false) {
            nextDog = now + (5 + Random.nextInt(8)) * 60000L
            fx?.spawnDog()
        }
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (engine.mode == Mode.LIFE && now > nextNight && hr in 1..4) {
            nextNight = now + 30 * 60000L
            say(Texts.pick("night_lines"), 6f)
        }
        if (now - lastSave > 30000) { lastSave = now; Store.save() }
    }

    // ------------------------------------------------------------------ match question
    fun askMatch() {
        if (asking || Store.studying) return
        asking = true
        say("Is there a match today?", 20f)
        val d = resources.displayMetrics.density
        val ll = LinearLayout(this)
        ll.setBackgroundColor(Color.parseColor("#111111"))
        ll.setPadding((3 * d).toInt(), (3 * d).toInt(), (3 * d).toInt(), (3 * d).toInt())
        fun btn(t: String, bg: String, yes: Boolean): TextView {
            val tv = TextView(this)
            tv.text = t; tv.setTextColor(Color.parseColor("#111111")); tv.setBackgroundColor(Color.parseColor(bg))
            tv.setPadding((18 * d).toInt(), (8 * d).toInt(), (18 * d).toInt(), (8 * d).toInt())
            tv.textSize = 14f; tv.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            tv.setOnClickListener { answerMatch(yes) }
            return tv
        }
        ll.addView(btn("Yes", "#ffe27a", true))
        val gap = View(this); gap.layoutParams = LinearLayout.LayoutParams((3 * d).toInt(), 1)
        ll.addView(gap)
        ll.addView(btn("No", "#ff9fb0", false))
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = (engine.centerX - 60 * d).toInt().coerceAtLeast(4)
        lp.y = (engine.y - 20 * d).toInt().coerceAtLeast(60)
        try { wm.addView(ll, lp); choiceView = ll } catch (e: Exception) { asking = false }
        handler.postDelayed({ if (asking) answerMatch(null) }, 20000)
    }

    private fun answerMatch(yes: Boolean?) {
        if (!asking) return
        asking = false
        try { choiceView?.let { wm.removeView(it) } } catch (e: Exception) {}
        choiceView = null
        when (yes) {
            true -> {
                engine.jersey = true
                jerseyUntil = System.currentTimeMillis() + 90 * 60000L
                say("Jersey on. Yalla! Let's go Egypt!", 5f)
                engine.cheer()
            }
            false -> say("Okay then...", 3f)
            null -> {}
        }
    }

    // ------------------------------------------------------------------ extras
    fun setSnow(on: Boolean) { Store.snow = on; fx?.snowOn = on }
    fun callDog() { fx?.spawnDog() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_BATTERY_LOW -> say("Battery low! Feed me power!", 6f)
                Intent.ACTION_POWER_CONNECTED -> say("Mmm, energy!", 4f)
                Intent.ACTION_USER_PRESENT -> say(greeting(), 5f)
            }
        }
    }

    private fun registerReceivers() {
        val f = IntentFilter()
        f.addAction(Intent.ACTION_BATTERY_LOW)
        f.addAction(Intent.ACTION_POWER_CONNECTED)
        f.addAction(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, f)
    }

    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(ev: SensorEvent) {
            val gx = ev.values[0]; val gy = ev.values[1]; val gz = ev.values[2]
            val g = sqrt(gx * gx + gy * gy + gz * gz) / SensorManager.GRAVITY_EARTH
            val now = System.currentTimeMillis()
            if (g > 2.6f) {
                if (now - shakeWindow > 1000) { shakeWindow = now; shakeCount = 0 }
                shakeCount++
                if (shakeCount >= 4 && now - lastShake > 6000) {
                    lastShake = now; shakeCount = 0
                    say("Whoa! Earthquake?!", 3f)
                    engine.reactNamed("stumble")
                }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
}
