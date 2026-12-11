package com.studypet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import kotlin.random.Random

/** Full-screen click-through overlay: speech bubble, thrown items, toast + confetti, dog, snow. */
class FxView(ctx: Context, private val svc: PetService) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint().apply { isAntiAlias = false }
    private val tp = Paint().apply { isAntiAlias = true; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val path = Path()

    var bubble: String? = null
    private var bubbleUntil = 0L
    var timerText: String = ""

    private class Item(var x: Float, var y: Float, var vx: Float, var vy: Float,
                       val def: SpriteDef, val sc: Float, var age: Float)
    private val items = ArrayList<Item>()

    private class Conf(var x: Float, var y: Float, val vy: Float, val c: Int, val s: Float)
    private val conf = ArrayList<Conf>()
    private var toastTitle = ""
    private var toastSub = ""
    private var toastUntil = 0L

    private var dogOn = false
    private var dogX = 0f
    private var dogDir = 1
    private var dogEnd = 0L
    private var dogPause = 0L
    private var dogFr = 0
    private var dogAcc = 0f
    private var dogBark: String? = null
    private var dogBarkUntil = 0L
    private var leaving = false

    private class Flake(var x: Float, var y: Float, val s: Float, val vy: Float, val vx: Float)
    private val flakes = ArrayList<Flake>()
    var snowOn = false
        set(v) {
            field = v
            if (v && flakes.isEmpty()) {
                for (i in 0 until 60) flakes.add(Flake(Random.nextFloat() * 1080f * d, Random.nextFloat() * 2000f,
                    (2 + Random.nextInt(3)) * d, (40 + Random.nextInt(90)) * d, (Random.nextFloat() - 0.5f) * 30f * d))
                snowmanX = (100 + Random.nextInt(600)) * d
            }
        }
    private var snowmanX = 300f

    private val confColors = intArrayOf(0xFFFFCC33.toInt(), 0xFFFF5D8F.toInt(), 0xFF6FE08C.toInt(),
        0xFF5B8CFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF9F1C.toInt())

    fun say(text: String, secs: Float) {
        bubble = text
        bubbleUntil = System.currentTimeMillis() + (secs * 1000).toLong()
    }

    fun spawnItems(n: Int, dir: Int) {
        val e = svc.engine
        val keys = Sprites.items.keys.toList()
        if (keys.isEmpty()) return
        for (i in 0 until n) {
            if (items.size > 18) break
            val def = Sprites.items[keys[Random.nextInt(keys.size)]] ?: continue
            val sc = (4 + Random.nextInt(4)) * d
            items.add(Item(e.centerX + dir * e.petW * 0.3f, e.y + e.petH * 0.45f,
                dir * (0.15f + Random.nextFloat() * 0.8f) * e.screenW,
                -(0.12f + Random.nextFloat() * 0.3f) * e.screenH, def, sc, 0f))
        }
    }

    fun toast(title: String, sub: String, secs: Float) {
        toastTitle = title; toastSub = sub
        toastUntil = System.currentTimeMillis() + (secs * 1000).toLong()
        conf.clear()
        for (i in 0 until 50) conf.add(Conf(Random.nextFloat() * width.coerceAtLeast(1080),
            -Random.nextFloat() * 400f, (120 + Random.nextInt(260)) * d,
            confColors[Random.nextInt(confColors.size)], (3 + Random.nextInt(4)) * d))
    }

    fun spawnDog() {
        if (dogOn) return
        dogOn = true; leaving = false
        dogDir = if (Random.nextBoolean()) 1 else -1
        dogX = if (dogDir == 1) -60f * d else width.toFloat()
        dogEnd = System.currentTimeMillis() + 40000L + Random.nextInt(30000)
        dogPause = 0
    }

    fun dogActive() = dogOn

    /** Advance simulation. Returns true when something is visible (needs redraw). */
    fun step(dts: Float): Boolean {
        val e = svc.engine
        val now = System.currentTimeMillis()
        val g = 1.27f * e.screenH
        val it = items.iterator()
        while (it.hasNext()) {
            val m = it.next()
            m.vy += g * dts; m.x += m.vx * dts; m.y += m.vy * dts; m.age += dts
            val floor = e.groundBottom - m.def.rows.size * m.sc
            if (m.y > floor) { m.y = floor; m.vy *= -0.55f; m.vx *= 0.8f }
            if (m.age > 3.2f || m.x < -300f || m.x > e.screenW + 300f) it.remove()
        }
        if (now > toastUntil) conf.clear()
        else for (c in conf) { c.y += c.vy * dts; if (c.y > e.screenH * 0.5f) c.y = -10f }
        if (bubble != null && now > bubbleUntil) bubble = null
        if (dogOn) stepDog(dts, now)
        if (snowOn) {
            for (f in flakes) {
                f.y += f.vy * dts; f.x += f.vx * dts
                if (f.y > e.screenH) { f.y = -5f; f.x = Random.nextFloat() * e.screenW }
            }
        }
        return bubble != null || items.isNotEmpty() || now < toastUntil || dogOn || snowOn || timerText.isNotEmpty()
    }

    private fun stepDog(dts: Float, now: Long) {
        val e = svc.engine
        dogAcc += dts
        if (dogAcc > 0.11f) { dogAcc = 0f; dogFr = dogFr xor 1 }
        if (now > dogPause) {
            dogX += dogDir * 38f * d * dts * 2f
            if (!leaving) {
                if (dogX < 0) dogDir = 1 else if (dogX > e.screenW - 60 * d) dogDir = -1
                if (now > dogEnd) { leaving = true; dogDir = if (dogX > e.screenW / 2) 1 else -1 }
                else if (Random.nextInt(300) == 0) {
                    dogPause = now + 1500L + Random.nextInt(1500)
                    if (Random.nextInt(10) < 6) { dogBark = Texts.pick("bark"); dogBarkUntil = now + 2500 }
                }
            } else if (dogX < -80 * d || dogX > e.screenW + 20 * d) dogOn = false
        }
        if (dogBark != null && now > dogBarkUntil) dogBark = null
    }

    // ------------------------------------------------------------------ drawing
    private fun wrap(text: String, maxW: Float): List<String> {
        val out = ArrayList<String>()
        var line = ""
        for (w in text.split(" ")) {
            val t = if (line.isEmpty()) w else "$line $w"
            if (tp.measureText(t) > maxW && line.isNotEmpty()) { out.add(line); line = w } else line = t
        }
        if (line.isNotEmpty()) out.add(line)
        return out
    }

    private fun drawBubble(c: Canvas, text: String, cx: Float, bottom: Float, maxW: Float) {
        tp.textSize = 14f * d
        val pad = 8f * d
        val lines = wrap(text, maxW - 2 * pad)
        var w = 0f
        for (l in lines) w = maxOf(w, tp.measureText(l))
        w += 2 * pad
        val lh = tp.fontSpacing
        val h = lines.size * lh + 2 * pad
        val bx = (cx - w / 2).coerceIn(8f * d, maxOf(8f * d, width - w - 8f * d))
        val by = (bottom - h - 8f * d).coerceAtLeast(30f * d)
        p.color = 0xFF111111.toInt()
        c.drawRect(bx - 3 * d, by - 3 * d, bx + w + 3 * d, by + h + 3 * d, p)
        p.color = 0xFFFFFFFF.toInt()
        c.drawRect(bx, by, bx + w, by + h, p)
        val tx = cx.coerceIn(bx + 10 * d, bx + w - 10 * d)
        path.reset()
        path.moveTo(tx - 6 * d, by + h); path.lineTo(tx + 6 * d, by + h); path.lineTo(tx, by + h + 9 * d); path.close()
        p.color = 0xFF111111.toInt(); c.drawPath(path, p)
        tp.color = 0xFF111111.toInt()
        tp.textAlign = Paint.Align.LEFT
        var ty = by + pad - tp.fontMetrics.ascent
        for (l in lines) { c.drawText(l, bx + pad, ty, tp); ty += lh }
    }

    override fun onDraw(c: Canvas) {
        val e = svc.engine
        val now = System.currentTimeMillis()
        if (snowOn) {
            p.color = 0xFFFFFFFF.toInt()
            for (f in flakes) c.drawRect(f.x, f.y, f.x + f.s, f.y + f.s, p)
            Sprites.draw(c, Sprites.snowman, snowmanX, e.groundBottom - 14 * 3.6f * d, 3.6f * d, p)
        }
        for (m in items) Sprites.draw(c, m.def, m.x, m.y, m.sc, p)
        if (dogOn) {
            val sc = 3.6f * d
            val y = e.groundBottom - 9 * sc
            Sprites.draw(c, if (dogFr == 0) Sprites.dogA else Sprites.dogB, Sprites.dogPal, dogX, y, sc, p, dogDir == -1)
            val b = dogBark
            if (b != null) drawBubble(c, b, dogX + 7 * sc, y, 200f * d)
        }
        if (timerText.isNotEmpty()) {
            tp.textSize = 12f * d
            val w = tp.measureText(timerText) + 16 * d
            val x0 = (width - w) / 2
            p.color = 0xFF222222.toInt()
            c.drawRect(x0, 26 * d, x0 + w, 26 * d + 22 * d, p)
            tp.color = 0xFFFFFFFF.toInt(); tp.textAlign = Paint.Align.CENTER
            c.drawText(timerText, width / 2f, 26 * d + 16 * d, tp)
        }
        if (now < toastUntil) {
            val w = minOf(width - 32f * d, 340f * d)
            val x0 = (width - w) / 2
            val y0 = 60f * d
            val h = 64f * d
            p.color = 0xFFFFCC33.toInt(); c.drawRect(x0 - 3 * d, y0 - 3 * d, x0 + w + 3 * d, y0 + h + 3 * d, p)
            p.color = 0xFF1A1F36.toInt(); c.drawRect(x0, y0, x0 + w, y0 + h, p)
            tp.textAlign = Paint.Align.CENTER
            tp.textSize = 17f * d; tp.color = 0xFFFFCC33.toInt()
            c.drawText(toastTitle, width / 2f, y0 + 26 * d, tp)
            tp.textSize = 12f * d; tp.color = 0xFFFFFFFF.toInt()
            c.drawText(toastSub, width / 2f, y0 + 48 * d, tp)
            for (cf in conf) { p.color = cf.c; c.drawRect(cf.x, cf.y, cf.x + cf.s, cf.y + cf.s, p) }
        }
        val b = bubble
        if (b != null) drawBubble(c, b, e.centerX, e.y + 5 * e.scale, minOf(width * 0.75f, 260f * d))
    }
}
