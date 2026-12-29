package com.island.alive

import android.app.PendingIntent
import android.graphics.*
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import android.view.*
import kotlin.math.*

class IslandView(private val s: IslandService) : View(s) {
    var notchW = 100f; var notchH = 80f
    var battery = 100; var plugged = false; var chargeUntil = 0L
    var note: Triple<String, String, PendingIntent?>? = null; var noteUntil = 0L
    var media: MediaController? = null

    private enum class Mode { IDLE, NOTE, CHARGE, TIMER, MUSIC }
    private var mode = Mode.IDLE
    private var w = 0f; private var h = 0f; private var vw = 0f; private var vh = 0f
    private var tw = 0f; private var th = 0f
    private var happyUntil = 0L; private var dizzyUntil = 0L; private var folded = false
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private fun now() = SystemClock.uptimeMillis()
    private fun left() = max(0L, s.prefs().getLong("timerEnd", 0) - SystemClock.elapsedRealtime())

    fun refresh() {
        val t = now()
        mode = when {
            t < noteUntil -> Mode.NOTE
            t < chargeUntil -> Mode.CHARGE
            left() > 0 -> Mode.TIMER
            media != null && !folded -> Mode.MUSIC
            else -> Mode.IDLE
        }
        val wide = min(resources.displayMetrics.widthPixels - 24 * d, 340 * d)
        tw = when (mode) { Mode.IDLE -> notchW + 24 * d; Mode.CHARGE, Mode.TIMER -> notchW + 140 * d; else -> wide }
        th = notchH + d * when (mode) { Mode.IDLE -> 14f; Mode.CHARGE, Mode.TIMER -> 34f; Mode.NOTE -> 58f; Mode.MUSIC -> 96f }
        fit()
        invalidate()
    }

    private fun fit() = s.resize((max(w, tw) + 44 * d).toInt(), (max(h, th) + 10 * d).toInt())

    private fun text(c: Canvas, str: String, x: Float, y: Float, size: Float, color: Int, max: Float, bold: Boolean = false) {
        p.textSize = size * d; p.color = color; p.textAlign = Paint.Align.CENTER
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val n = p.breakText(str, true, max, null)
        c.drawText(if (n < str.length) str.take(maxOf(0, n - 1)) + "…" else str, x, y, p)
    }

    override fun onDraw(c: Canvas) {
        // spring towards the target size
        vw = (vw + (tw - w) * 0.16f) * 0.72f; vh = (vh + (th - h) * 0.16f) * 0.72f
        w += vw; h += vh
        val moving = abs(vw) + abs(vh) + abs(tw - w) + abs(th - h) > 1f
        if (!moving) { w = tw; h = th; fit() }

        val cx = width / 2f
        val l = cx - w / 2; val r = cx + w / 2
        val f = 14 * d                       // curved shoulders, like a water drop
        val rad = min(26 * d, max(1f, h / 2))
        path.reset()
        path.moveTo(l - f, 0f)
        path.cubicTo(l - f * .3f, 0f, l, f * .3f, l, f)
        path.lineTo(l, h - rad)
        path.quadTo(l, h, l + rad, h)
        path.lineTo(r - rad, h)
        path.quadTo(r, h, r, h - rad)
        path.lineTo(r, f)
        path.cubicTo(r, f * .3f, r + f * .3f, 0f, r + f, 0f)
        path.close()
        p.style = Paint.Style.FILL; p.color = Color.BLACK
        c.drawPath(path, p)

        val top = notchH
        val max = w - 32 * d
        val grey = 0xFFAAAAAA.toInt()
        if (!moving) when (mode) {
            Mode.NOTE -> note?.let {
                text(c, it.first, cx, top + 30 * d, 15f, Color.WHITE, max, true)
                text(c, it.second, cx, top + 48 * d, 13f, grey, max)
            }
            Mode.CHARGE -> text(c, "⚡ $battery%", cx, top + 27 * d, 15f, 0xFF4ADE80.toInt(), max, true)
            Mode.TIMER -> {
                val sec = (left() + 999) / 1000
                text(c, "%d:%02d".format(sec / 60, sec % 60), cx, top + 27 * d, 17f, if (sec <= 10) 0xFFFF5A5A.toInt() else 0xFFFFB347.toInt(), max, true)
            }
            Mode.MUSIC -> media?.let { m ->
                text(c, m.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Playing", cx, top + 30 * d, 15f, Color.WHITE, max, true)
                text(c, m.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "", cx, top + 48 * d, 12f, grey, max)
                val playing = m.playbackState?.state == PlaybackState.STATE_PLAYING
                listOf("⏮", if (playing) "⏸" else "▶", "⏭").forEachIndexed { i, g ->
                    text(c, g, cx + (i - 1) * 70 * d, top + 82 * d, 24f, Color.WHITE, max)
                }
            }
            else -> {}
        }
        drawCreature(c, cx)
        if (moving) postInvalidateOnAnimation() else postInvalidateDelayed(if (mode == Mode.MUSIC) 40 else 120)
    }

    /** Two eyes peeking out under the camera. */
    private fun drawCreature(c: Canvas, cx: Float) {
        val t = now()
        val playing = media?.playbackState?.state == PlaybackState.STATE_PLAYING
        val bob = if (playing) (sin(t / 160.0) * 2 * d).toFloat() else 0f
        val y = notchH + 6 * d + bob
        val sleepy = battery <= 15 && !plugged
        val nervous = mode == Mode.TIMER && left() <= 10000
        val look = when {
            nervous -> (sin(t / 50.0) * 2 * d).toFloat()
            mode == Mode.IDLE -> (sin(t / 1700.0).pow(5) * 3 * d).toFloat()
            else -> 0f
        }
        for (side in intArrayOf(-1, 1)) {
            val x = cx + side * 9 * d
            p.color = Color.WHITE; p.strokeWidth = 2 * d; p.strokeCap = Paint.Cap.ROUND
            when {
                t < dizzyUntil -> { p.style = Paint.Style.STROKE
                    c.drawLine(x - 3 * d, y - 3 * d, x + 3 * d, y + 3 * d, p); c.drawLine(x - 3 * d, y + 3 * d, x + 3 * d, y - 3 * d, p) }
                t < happyUntil || mode == Mode.CHARGE -> { p.style = Paint.Style.STROKE
                    c.drawArc(x - 4 * d, y - 2 * d, x + 4 * d, y + 5 * d, 200f, 140f, false, p) }
                else -> { p.style = Paint.Style.FILL
                    val open = if (t % 4000 < 140) .5f else if (sleepy) 1.2f else if (nervous) 4.5f else 3.5f
                    c.drawOval(x + look - 3 * d, y - open * d, x + look + 3 * d, y + open * d, p) }
            }
        }
        p.style = Paint.Style.FILL
    }

    private val gestures = GestureDetector(s, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val y = e.y - notchH
            val m = media
            if (mode == Mode.MUSIC && m != null && y > 58 * d) {
                val x = e.x - width / 2f
                if (x < -35 * d) m.transportControls.skipToPrevious()
                else if (x > 35 * d) m.transportControls.skipToNext()
                else if (m.playbackState?.state == PlaybackState.STATE_PLAYING) m.transportControls.pause()
                else m.transportControls.play()
            } else if (mode == Mode.NOTE) {
                try { note?.third?.send() } catch (x: PendingIntent.CanceledException) {}
                noteUntil = 0
            } else { happyUntil = now() + 1500; folded = false }
            refresh(); return true
        }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
            if (abs(vx) > abs(vy)) dizzyUntil = now() + 1800 else { noteUntil = 0; folded = vy < 0 }
            refresh(); return true
        }
        override fun onLongPress(e: MotionEvent) { s.prefs().edit().remove("timerEnd").apply(); refresh() }
    })

    override fun onTouchEvent(e: MotionEvent) = gestures.onTouchEvent(e)
}
