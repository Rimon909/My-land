package com.island.alive

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.*
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent

class IslandService : AccessibilityService() {
    companion object { var instance: IslandService? = null }
    private lateinit var wm: WindowManager
    private var view: IslandView? = null
    private val h = Handler(Looper.getMainLooper())
    private val lp = WindowManager.LayoutParams(
        1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT)

    private val power = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val v = view ?: return
            if (i.action == Intent.ACTION_POWER_CONNECTED) v.chargeUntil = SystemClock.uptimeMillis() + 4000
            if (i.action == Intent.ACTION_BATTERY_CHANGED) {
                v.battery = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                v.plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            }
            v.refresh()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            view?.let { v ->
                v.media = findMedia()
                val end = prefs().getLong("timerEnd", 0)
                if (end != 0L && SystemClock.elapsedRealtime() >= end) {
                    prefs().edit().remove("timerEnd").apply()
                    @Suppress("DEPRECATION")
                    (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
                    showNote("Time’s up!", "Your timer finished", null)
                }
                v.refresh()
            }
            h.postDelayed(this, 1000)
        }
    }

    fun prefs(): SharedPreferences = getSharedPreferences("island", MODE_PRIVATE)

    private fun findMedia(): MediaController? {
        if (!Notes.connected) return null
        return try {
            (getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager)
                .getActiveSessions(ComponentName(this, Notes::class.java))
                .firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING || (it.packageName == view?.media?.packageName && it.playbackState?.state == PlaybackState.STATE_PAUSED) }
        } catch (e: SecurityException) { null }
    }

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        view = IslandView(this)
        measureNotch()
        wm.addView(view, lp)
        registerReceiver(power, IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(Intent.ACTION_POWER_CONNECTED) })
        h.post(tick)
    }

    /** Reads the real cutout from the phone, then applies the user's fine tuning. */
    fun measureNotch() {
        val v = view ?: return
        val d = resources.displayMetrics.density
        val cut = (getSystemService(DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY).cutout
        val r = RectF()
        if (Build.VERSION.SDK_INT >= 31) cut?.cutoutPath?.computeBounds(r, true)
        if (r.isEmpty) cut?.boundingRectTop?.let { r.set(it) }
        val w = if (r.width() > 0) r.width() else 40 * d
        val ht = if (r.height() > 0) r.bottom else 30 * d
        v.notchW = w + prefs().getInt("dw", 0) * d
        v.notchH = ht + prefs().getInt("dh", 0) * d
        v.refresh()
    }

    fun resize(w: Int, ht: Int) {
        if (lp.width == w && lp.height == ht) return
        lp.width = w; lp.height = ht
        view?.let { if (it.isAttachedToWindow) wm.updateViewLayout(it, lp) }
    }

    fun showNote(title: String, text: String, open: PendingIntent?) {
        if ((getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) return
        view?.apply { note = Triple(title, text, open); noteUntil = SystemClock.uptimeMillis() + 5000; refresh() }
    }

    override fun onConfigurationChanged(c: Configuration) {
        view?.visibility = if (c.orientation == Configuration.ORIENTATION_LANDSCAPE) View.GONE else View.VISIBLE
        measureNotch()
    }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() {
        h.removeCallbacks(tick)
        view?.let { unregisterReceiver(power); wm.removeView(it) }
        view = null; instance = null
        super.onDestroy()
    }
}
