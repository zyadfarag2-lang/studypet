package com.studypet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/** The touchable overlay that draws the pet sprite. Drag it, throw it, tap it, long-press to open the app. */
class PetView(ctx: Context, private val svc: PetService) : View(ctx) {
    private val paint = Paint().apply { isFilterBitmap = false; isAntiAlias = false; isDither = false }
    private val src = Rect()
    private val dst = Rect()
    private var downX = 0f
    private var downY = 0f
    private var offX = 0f
    private var offY = 0f
    private var dragging = false
    private var longFired = false
    private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop * 2
    private val longRun = Runnable { if (!dragging) { longFired = true; svc.openApp() } }

    override fun onDraw(c: Canvas) {
        val e = svc.engine
        val bmp = Atlas.bitmap(e.jersey)
        val i = e.frame
        val col = i % Atlas.cols
        val row = i / Atlas.cols
        src.set(col * Atlas.cw, row * Atlas.ch, (col + 1) * Atlas.cw, (row + 1) * Atlas.ch)
        dst.set(0, 0, width, height)
        c.drawBitmap(bmp, src, dst, paint)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val e = svc.engine
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX; downY = ev.rawY
                offX = ev.rawX - e.x; offY = ev.rawY - e.y
                dragging = false; longFired = false
                vt?.recycle()
                vt = VelocityTracker.obtain().also { it.addMovement(ev) }
                postDelayed(longRun, 700)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(ev)
                if (!dragging && hypot(ev.rawX - downX, ev.rawY - downY) > slop) {
                    dragging = true
                    removeCallbacks(longRun)
                    e.onDragStart()
                }
                if (dragging) {
                    e.onDrag(ev.rawX - offX, ev.rawY - offY)
                    svc.applyPetPosition()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longRun)
                val t = vt
                if (dragging) {
                    var vx = 0f
                    var vy = 0f
                    if (t != null) {
                        t.addMovement(ev)
                        t.computeCurrentVelocity(1000)
                        vx = t.xVelocity * 0.9f
                        vy = t.yVelocity * 0.9f
                    }
                    val lim = 2f * e.screenH
                    e.onRelease(vx.coerceIn(-lim, lim), vy.coerceIn(-lim, lim))
                } else if (!longFired && ev.actionMasked == MotionEvent.ACTION_UP) {
                    e.onTap()
                }
                t?.recycle()
                vt = null
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(ev)
    }
}
