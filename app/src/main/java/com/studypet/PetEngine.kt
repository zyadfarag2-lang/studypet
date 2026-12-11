package com.studypet

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

enum class Mode { LIFE, STUDY, ANGRY, REWARD }

/** Animation state machine + physics for the pet (ported from the desktop version). */
class PetEngine(private val svc: PetService) {
    var x = 0f
    var y = 0f
    var scale = 10f
    var petW = 0
    var petH = 0
    var screenW = 1080
    var screenH = 2000
    var groundBottom = 1900f
    var mode = Mode.LIFE
    var face = 1
    var jersey = false
    var held = false
    var frame = 0
    var air = false
        private set

    private var vxA = 0f
    private var vyA = 0f
    private var fallY0 = 0f
    private var clip: Clip? = null
    private var fi = 0
    private var acc = 0L
    private var repeatLeft = 1
    private var loopTimes = 0
    private var until: (() -> Boolean)? = null
    private var onEnd: (() -> Unit)? = null
    private var forced: String? = null
    private var writesSincePage = 0
    private var fatigue = 0
    private val abuse = ArrayList<Long>()
    private var rewardKey: String? = null
    private var rewardEnd = 0L

    private val g: Float get() = 1.27f * screenH
    private val walkSpeed: Float get() = 18f * scale
    val centerX: Float get() = x + petW / 2f
    val feetY: Float get() = y + petH

    // ------------------------------------------------------------ player
    private fun start(c: Clip, repeat: Int = 1, loops: Int = 0, until: (() -> Boolean)? = null,
                      then: (() -> Unit)? = null) {
        clip = c; fi = 0; acc = 0; repeatLeft = repeat; loopTimes = loops
        this.until = until; onEnd = then; forced = null
        frame = c.f[0]
        fire(0)
    }

    private fun fire(at: Int) {
        val c = clip ?: return
        for (s in c.says) if (s.at == at) svc.say(s.text, s.secs)
    }

    private fun force(name: String) {
        if (forced == name) return
        val c = Atlas.get(name) ?: return
        start(c, repeat = Int.MAX_VALUE / 2)
        forced = name
    }

    private fun advance() {
        val c = clip ?: return
        var n = fi + 1
        if (c.loopS >= 0 && fi == c.loopE) {
            if (loopTimes > 0) { loopTimes--; n = c.loopS }
            else if (until?.invoke() == true) n = c.loopS
        }
        if (n >= c.size) {
            if (repeatLeft > 1) { repeatLeft--; n = 0 }
            else { finish(); return }
        }
        fi = n; frame = c.f[n]; fire(n)
    }

    private fun finish() {
        val cb = onEnd
        onEnd = null; clip = null; until = null
        if (cb != null) cb()
        if (clip == null && !held && !air) nextAct()
    }

    private fun tickClip(dt: Long) {
        val c = clip ?: return
        acc += dt
        var guard = 0
        while (clip === c && acc >= c.ms[fi] && guard++ < 10) {
            acc -= c.ms[fi]
            advance()
        }
    }

    // ------------------------------------------------------------ activities
    private fun weighted(items: List<Pair<String, Int>>): String {
        var total = 0
        for (i in items) total += i.second
        var r = Random.nextInt(maxOf(1, total))
        for (i in items) { r -= i.second; if (r < 0) return i.first }
        return items.last().first
    }

    private fun faceTag() = if (face >= 0) "R" else "L"

    private fun startWalk(repeat: Int) {
        Atlas.get("walk#" + faceTag())?.let { start(it, repeat = repeat) }
    }

    private fun nextAct() {
        when (mode) {
            Mode.LIFE -> nextLife()
            Mode.STUDY -> nextStudy()
            Mode.ANGRY -> Atlas.get("angry")?.let { start(it, repeat = 6) } ?: nextLife()
            Mode.REWARD -> {
                val k = rewardKey
                val left = rewardEnd - System.currentTimeMillis()
                if (k != null && left > 0) playReward(k, left) else endReward()
            }
        }
    }

    private fun nextLife() {
        val a = weighted(listOf(
            "walk" to 34, "idle" to 18, "look" to 8, "sit" to 8, "sleep" to 5, "dance" to 6,
            "jump" to 6, "wave" to 6, "stretch" to 5, "eat" to 6, "talk" to 5, "laptop" to 6))
        if (a == "walk") {
            if (Random.nextInt(2) == 0) face = -face
            startWalk(4 + Random.nextInt(8))
            return
        }
        val c = Atlas.pick(a)
        if (c != null) start(c) else Atlas.get("stand")?.let { start(it) }
    }

    private fun nextStudy() {
        if (writesSincePage >= 2) {
            writesSincePage = 0
            val pd = Atlas.pick("s_pagedone")
            if (pd != null) { start(pd); return }
        }
        val a = weighted(listOf(
            "s_write" to 30, "s_read" to 24, "s_think" to 12, "s_sip" to 5, "s_scratch" to 5,
            "s_bite" to 5, "s_yawn" to 3 + fatigue / 10, "s_stretch" to 2 + fatigue / 15,
            "s_nod" to 1 + fatigue / 12))
        fatigue = minOf(100, fatigue + 4 + Random.nextInt(6))
        when (a) {
            "s_write" -> writesSincePage++
            "s_sip" -> fatigue = maxOf(0, fatigue - 30)
            "s_nod" -> fatigue = maxOf(0, fatigue - 40)
            "s_stretch" -> fatigue = maxOf(0, fatigue - 20)
        }
        val c = Atlas.pick(a)
        if (c != null) start(c) else nextLife()
    }

    fun switchMode(m: Mode) {
        if (m == mode) return
        val prev = mode
        mode = m
        forced = null
        if (held || air) { clip = null; return }
        clip = null
        when (m) {
            Mode.STUDY -> Atlas.get("desk_enter")?.let { start(it) }
            else -> if (prev == Mode.STUDY) Atlas.get("desk_leave")?.let { start(it) }
        }
    }

    fun startAngry(dir: Int) {
        face = if (dir >= 0) 1 else -1
        switchMode(Mode.ANGRY)
        if (mode == Mode.ANGRY && clip == null && !held && !air) nextAct()
    }

    fun playReward(key: String, durationMs: Long) {
        val c = Atlas.get("reward_$key") ?: return
        mode = Mode.REWARD
        rewardKey = key
        rewardEnd = if (durationMs > 0) System.currentTimeMillis() + durationMs else 0L
        if (held || air) { clip = null; return }
        if (durationMs > 0) {
            val end = System.currentTimeMillis() + durationMs
            start(c, until = { System.currentTimeMillis() < end }, then = { endReward() })
        } else {
            start(c, then = { endReward() })
        }
    }

    fun cancelReward() { if (mode == Mode.REWARD) { mode = Mode.LIFE; clip = null }; rewardKey = null; rewardEnd = 0L }

    private fun endReward() {
        mode = Mode.LIFE
        rewardKey = null; rewardEnd = 0L
        val want = svc.desiredMode()
        if (want != Mode.LIFE) switchMode(want) else nextLife()
    }

    private fun react(c: Clip?) { if (c != null) start(c) else nextAct() }
    fun reactNamed(prefix: String) = react(Atlas.pick(prefix))
    fun onTap() { if (!held && !air) reactNamed("poke") }
    fun cheer() { if (!held && !air) reactNamed("cheer") }
    fun scare() {
        if (held || air) return
        react(Atlas.get("scared#" + faceTag()))
    }

    // ------------------------------------------------------------ drag / throw
    fun onDragStart() {
        held = true; air = false; vxA = 0f; vyA = 0f
        svc.say("I'm up! I'm up!", 2f)
    }

    fun onDrag(nx: Float, ny: Float) {
        x = nx
        y = maxOf(ny, -petH * 0.5f)
    }

    fun onRelease(vx: Float, vy: Float) {
        held = false; air = true
        vxA = vx; vyA = vy; fallY0 = feetY
        forced = null
    }

    private fun land() {
        air = false; forced = null; clip = null
        val v = vyA
        vxA = 0f; vyA = 0f
        val hurtV = sqrt(2f * g * 0.17f * screenH)
        val stumbleV = sqrt(2f * g * 0.055f * screenH)
        val softV = sqrt(2f * g * 0.012f * screenH)
        val now = System.currentTimeMillis()
        when {
            v >= hurtV -> {
                abuse.removeAll { now - it > 60000 }
                abuse.add(now)
                val many = abuse.size >= 3
                val name = (if (many) "hurtmany#" else "hurt#") + faceTag()
                react(Atlas.get(name))
            }
            v >= stumbleV -> reactNamed("stumble")
            v >= softV -> reactNamed("land_soft")
            else -> nextAct()
        }
    }

    // ------------------------------------------------------------ main update
    fun update(dt: Long) {
        val dts = dt / 1000f
        if (held) { force("held"); tickClip(dt); return }
        if (air) {
            vyA += g * dts
            x += vxA * dts
            y += vyA * dts
            val cx = centerX
            val m = petW * 0.2f
            if (cx < m) { x = m - petW / 2f; vxA = abs(vxA) * 0.6f }
            else if (cx > screenW - m) { x = screenW - m - petW / 2f; vxA = -abs(vxA) * 0.6f }
            if (y < -petH * 0.6f) { y = -petH * 0.6f; vyA = abs(vyA) * 0.3f }
            val fast = abs(vyA) > 0.5f * screenH || abs(vxA) > 0.5f * screenW
            force(if (fast) "fall_tumble" else "fall_flail")
            tickClip(dt)
            if (y + petH >= groundBottom) { y = groundBottom - petH; land() }
            return
        }
        y = groundBottom - petH
        if (clip == null) nextAct()
        tickClip(dt)
        val c = clip
        if (c != null && c.mvFrom >= 0 && fi >= c.mvFrom) {
            val tag = c.name.substringAfter('#', "R")
            val dir = if (tag.startsWith("L")) -1 else 1
            x += dir * walkSpeed * c.mvSpeed * dts
            val cx = centerX
            val m = petW * 0.3f
            val isWalk = c.name.startsWith("walk")
            if (cx < m && dir < 0) {
                x = m - petW / 2f
                if (isWalk) { face = 1; startWalk(maxOf(1, repeatLeft)) }
            } else if (cx > screenW - m && dir > 0) {
                x = screenW - m - petW / 2f
                if (isWalk) { face = -1; startWalk(maxOf(1, repeatLeft)) }
            }
        }
    }
}
