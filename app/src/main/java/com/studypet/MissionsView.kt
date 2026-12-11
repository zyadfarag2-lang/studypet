package com.studypet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/** The pixel-art Missions panel (same design as the desktop version). */
class MissionsView(ctx: Context) : View(ctx) {
    var onClaim: (() -> Unit)? = null
    var onAdd: (() -> Unit)? = null
    var onDelete: ((Int) -> Unit)? = null
    var onToggle: (() -> Unit)? = null

    private val u = ctx.resources.displayMetrics.density
    private val fill = Paint().apply { isAntiAlias = false }
    private val tp = Paint().apply { isAntiAlias = true }
    private val path = Path()
    private class Hit(val r: RectF, val act: String, val arg: Int)
    private val hits = ArrayList<Hit>()
    private var lastH = 0

    private val BG = 0xFF1A1F36.toInt()
    private val BORDER = 0xFF0B0E1C.toInt()
    private val GOLD = 0xFFFFCC33.toInt()
    private val GOLD2 = 0xFFFF9F1C.toInt()
    private val GREEN = 0xFF6FE08C.toInt()
    private val DIM = 0xFF9FB0E8.toInt()
    private val WHITE = 0xFFFFFFFF.toInt()

    private fun wantedHeight(): Int {
        if (!Store.panelOpen) return (54 * u).toInt()
        val n = Store.missions.size
        var h = 50 * u + 8 * u + n * (78 * u + 8 * u) + 4 * u
        if (Store.idx >= n) h += 58 * u
        return h.toInt()
    }

    fun refresh() {
        if (wantedHeight() != lastH) requestLayout()
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        lastH = wantedHeight()
        setMeasuredDimension(MeasureSpec.getSize(w), lastH)
    }

    private fun poly(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, col: Int, cc: Float) {
        path.reset()
        path.moveTo(x0 + cc, y0); path.lineTo(x1 - cc, y0); path.lineTo(x1, y0 + cc); path.lineTo(x1, y1 - cc)
        path.lineTo(x1 - cc, y1); path.lineTo(x0 + cc, y1); path.lineTo(x0, y1 - cc); path.lineTo(x0, y0 + cc)
        path.close()
        fill.color = col
        c.drawPath(path, fill)
    }

    private fun pbox(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, f: Int, b: Int, cc: Float, bw: Float) {
        poly(c, x0, y0, x1, y1, b, cc)
        poly(c, x0 + bw, y0 + bw, x1 - bw, y1 - bw, f, maxOf(cc - 2 * u, 1f * u))
    }

    private fun rect(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, col: Int) {
        fill.color = col
        c.drawRect(x0, y0, x1, y1, fill)
    }

    private fun icon(c: Canvas, name: String, x: Float, y: Float, sc: Float) {
        val d = Sprites.icons[name] ?: Sprites.icons["star"] ?: return
        Sprites.draw(c, d, x, y, sc * u, fill)
    }

    /** Draws text vertically centered on cy. */
    private fun txt(c: Canvas, s: String, x: Float, cy: Float, sp: Float, col: Int,
                    bold: Boolean = false, mono: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        tp.textSize = sp * u
        tp.color = col
        tp.textAlign = align
        tp.typeface = Typeface.create(if (mono) Typeface.MONOSPACE else Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        val fm = tp.fontMetrics
        c.drawText(s, x, cy - (fm.ascent + fm.descent) / 2f, tp)
    }

    private fun fmtHm(secs: Double): String {
        val m = (secs / 60).toInt()
        val h = m / 60
        val mm = m % 60
        return if (h > 0) "${h}h ${mm}m" else "${mm}m"
    }

    override fun onDraw(c: Canvas) {
        hits.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        pbox(c, 0f, 0f, w, h, BG, BORDER, 6 * u, 3 * u)
        rect(c, 10 * u, 4 * u, w - 10 * u, 6 * u, 0xFF2D3560.toInt())
        icon(c, "clip", 16 * u, 13 * u, 4f)
        txt(c, "Missions", 56 * u, 19 * u, 15f, WHITE, bold = true)
        txt(c, "Today: " + fmtHm(Store.total) + " focused", 56 * u, 38 * u, 10f, DIM)
        val opened = Store.panelOpen
        pbox(c, w - 42 * u, 11 * u, w - 14 * u, 39 * u, 0xFF2B3560.toInt(), BORDER, 3 * u, 2 * u)
        path.reset()
        if (opened) { path.moveTo(w - 35 * u, 29 * u); path.lineTo(w - 21 * u, 29 * u); path.lineTo(w - 28 * u, 21 * u) }
        else { path.moveTo(w - 35 * u, 21 * u); path.lineTo(w - 21 * u, 21 * u); path.lineTo(w - 28 * u, 29 * u) }
        path.close(); fill.color = WHITE; c.drawPath(path, fill)
        pbox(c, w - 78 * u, 11 * u, w - 50 * u, 39 * u, 0xFF3A7A4F.toInt(), BORDER, 3 * u, 2 * u)
        icon(c, "plus", w - 70 * u, 19 * u, 3f)
        hits.add(Hit(RectF(w - 46 * u, 7 * u, w, 44 * u), "toggle", 0))
        hits.add(Hit(RectF(w - 82 * u, 7 * u, w - 46 * u, 44 * u), "add", 0))
        val n = Store.missions.size
        if (!opened) {
            if (n > 0 && Store.idx < n) {
                val i = Store.idx
                val frac = minOf(1.0, Store.prog / Store.targetSecs(i)).toFloat()
                rect(c, 12 * u, 44 * u, w - 12 * u, 49 * u, 0xFF2A3155.toInt())
                rect(c, 12 * u, 44 * u, 12 * u + (w - 24 * u) * frac, 49 * u, if (frac < 1f) GOLD else GREEN)
            }
            return
        }
        var y = 58 * u
        for (i in 0 until n) { drawCard(c, i, y, w); y += 86 * u }
        if (Store.idx >= n) {
            pbox(c, 12 * u, y, w - 12 * u, y + 50 * u, 0xFF2A3A2F.toInt(), 0xFF12261A.toInt(), 4 * u, 3 * u)
            icon(c, "star", w - 56 * u, y + 12 * u, 4f)
            icon(c, "star", 22 * u, y + 12 * u, 4f)
            txt(c, "All missions complete! Nice work", w / 2, y + 25 * u, 12f, GREEN, bold = true, align = Paint.Align.CENTER)
        }
    }

    private fun drawCard(c: Canvas, i: Int, y: Float, w: Float) {
        val m = Store.missions[i]
        val st = Store.state(i)
        val x0 = 12 * u
        val x1 = w - 12 * u
        val blink = (System.currentTimeMillis() / 500) % 2L == 0L
        val bg: Int; val stripe: Int; val border: Int
        when (st) {
            "done" -> { bg = 0xFF1E2B2A.toInt(); stripe = 0xFF3FBF6F.toInt(); border = 0xFF12201F.toInt() }
            "ready" -> { bg = 0xFF352F55.toInt(); stripe = if (blink) GOLD else GOLD2; border = stripe }
            "active" -> { bg = 0xFF2A3358.toInt(); stripe = GOLD; border = 0xFF12162A.toInt() }
            else -> { bg = 0xFF1F2338.toInt(); stripe = 0xFF4A5070.toInt(); border = 0xFF12162A.toInt() }
        }
        pbox(c, x0, y, x1, y + 78 * u, bg, border, 4 * u, 3 * u)
        rect(c, x0 + 3 * u, y + 8 * u, x0 + 8 * u, y + 70 * u, stripe)
        val bx = x0 + 16 * u
        val by = y + 16 * u
        pbox(c, bx, by, bx + 44 * u, by + 44 * u, 0xFF151A30.toInt(), BORDER, 3 * u, 2 * u)
        when (st) {
            "locked" -> icon(c, "lock", bx + 8 * u, by + 10 * u, 4f)
            "done" -> icon(c, "check", bx + 8 * u, by + 8 * u, 4f)
            else -> icon(c, m.reward, bx + 8 * u, by + 8 * u, 4f)
        }
        val tcol = when (st) { "done" -> 0xFF8FD6A5.toInt(); "locked" -> 0xFF7C86A8.toInt(); else -> WHITE }
        val tx = x0 + 74 * u
        txt(c, m.title, tx, y + 20 * u, 14f, tcol, bold = true)
        val rname = Texts.rewards[m.reward]?.name ?: "Reward"
        txt(c, "Reward: $rname", tx, y + 38 * u, 10f, if (st == "locked") 0xFF59607F.toInt() else DIM)
        val bx0 = tx
        val bx1 = x1 - 18 * u
        val by0 = y + 54 * u
        val nseg = 20
        val segw = (bx1 - bx0 - (nseg - 1) * 2 * u) / nseg
        val frac = when (st) {
            "done", "ready" -> 1.0
            "active" -> minOf(1.0, Store.prog / Store.targetSecs(i))
            else -> 0.0
        }
        val filled = Math.round(frac * nseg).toInt()
        for (s in 0 until nseg) {
            val sx = bx0 + s * (segw + 2 * u)
            val col = if (s < filled) (if (st == "done" || st == "ready") GREEN else GOLD) else 0xFF3A4068.toInt()
            rect(c, sx, by0, sx + segw, by0 + 10 * u, col)
        }
        when (st) {
            "active" -> txt(c, "${(Store.prog / 60).toInt()} / ${m.minutes} min", x1 - 18 * u, y + 34 * u, 11f, GOLD, bold = true, mono = true, align = Paint.Align.RIGHT)
            "locked" -> txt(c, "${m.minutes} min", x1 - 18 * u, y + 34 * u, 11f, 0xFF59607F.toInt(), bold = true, mono = true, align = Paint.Align.RIGHT)
            "done" -> txt(c, "Done", x1 - 18 * u, y + 34 * u, 10f, 0xFF8FD6A5.toInt(), align = Paint.Align.RIGHT)
            "ready" -> {
                val gx = x1 - 110 * u
                val gy = y + 22 * u
                pbox(c, gx, gy, gx + 92 * u, gy + 28 * u, if (blink) GOLD else GOLD2, 0xFF5A3B00.toInt(), 3 * u, 2 * u)
                txt(c, "Claim!", gx + 46 * u, gy + 14 * u, 13f, 0xFF3A2600.toInt(), bold = true, align = Paint.Align.CENTER)
                val sp = ((System.currentTimeMillis() / 330) % 3).toInt()
                icon(c, "star", gx - 24 * u - sp * 3 * u, gy + 2 * u + sp * 3 * u, 2f)
                icon(c, "star", gx - 14 * u + sp * 2 * u, gy + 16 * u, 2f)
                hits.add(Hit(RectF(gx, gy, gx + 92 * u, gy + 28 * u), "claim", 0))
            }
        }
        if (st != "done") {
            tp.color = 0xFF59607F.toInt(); tp.strokeWidth = 2 * u
            c.drawLine(x1 - 22 * u, y + 10 * u, x1 - 14 * u, y + 18 * u, tp)
            c.drawLine(x1 - 14 * u, y + 10 * u, x1 - 22 * u, y + 18 * u, tp)
            hits.add(Hit(RectF(x1 - 30 * u, y + 4 * u, x1 - 6 * u, y + 26 * u), "del", i))
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) return true
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            for (h in hits) {
                if (h.r.contains(ev.x, ev.y)) {
                    when (h.act) {
                        "toggle" -> onToggle?.invoke()
                        "add" -> onAdd?.invoke()
                        "claim" -> onClaim?.invoke()
                        "del" -> onDelete?.invoke(h.arg)
                    }
                    return true
                }
            }
        }
        return true
    }
}
