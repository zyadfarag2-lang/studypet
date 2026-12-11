package com.studypet

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility service: sees which app is in front, and when it is a blocked app the pet
 * yells and this service sends you to the home screen (and kills the app's process).
 */
class BlockerService : AccessibilityService() {
    companion object { var instance: BlockerService? = null }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Store.init(this)
    }

    override fun onAccessibilityEvent(ev: AccessibilityEvent?) {
        if (ev == null || ev.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = ev.packageName?.toString() ?: return
        val cls = ev.className?.toString() ?: ""
        if (pkg == packageName || pkg.startsWith("com.android.systemui")) return
        if (cls.startsWith("android.inputmethodservice") || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        Bus.foreground = pkg
        val svc = PetService.instance ?: return
        if (svc.shouldBlock(pkg)) svc.onBadApp(pkg)
    }

    fun kickOut(pkg: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        handler.postDelayed({ kill(pkg) }, 700)
        handler.postDelayed({
            if (Bus.foreground == pkg) { performGlobalAction(GLOBAL_ACTION_HOME); kill(pkg) }
        }, 1400)
    }

    private fun kill(pkg: String) {
        try {
            (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg)
        } catch (e: Exception) {}
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }
}
