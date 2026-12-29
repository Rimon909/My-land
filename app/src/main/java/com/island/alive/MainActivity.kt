package com.island.alive

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 120, 48, 48) }
        val prefs = getSharedPreferences("island", MODE_PRIVATE)
        fun label(t: String) = box.addView(TextView(this).apply { text = t; textSize = 16f; setPadding(0, 32, 0, 8) })
        fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        label("1. Turn the island on")
        button("Accessibility (shows the island)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("Notification access (alerts and music)") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        label("2. Timer (long-press the island to cancel)")
        for (m in listOf(1, 5, 10, 25)) button("$m min") {
            prefs.edit().putLong("timerEnd", SystemClock.elapsedRealtime() + m * 60000L).apply()
            IslandService.instance?.measureNotch()
        }
        for ((key, name) in listOf("dw" to "Width", "dh" to "Height")) {
            label("Fit to your notch: $name")
            box.addView(SeekBar(this).apply {
                max = 80; progress = prefs.getInt(key, 0) + 40
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                        if (user) { prefs.edit().putInt(key, v - 40).apply(); IslandService.instance?.measureNotch() }
                    }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            })
        }
        setContentView(ScrollView(this).apply { addView(box) })
    }
}
