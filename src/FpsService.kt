package com.zerogame

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import rikka.shizuku.Shizuku

object Shell {
    fun run(cmd: String): String {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val out = p.inputStream.bufferedReader().readText() + p.errorStream.bufferedReader().readText()
        p.waitFor()
        return out.trim()
    }
}

class FpsService : Service() {
    private var tv: TextView? = null
    private var wm: WindowManager? = null
    @Volatile private var running = false
    private var layer: String? = null
    private var layerPkg: String? = null
    private var sum = 0L
    private var cnt = 0
    private var avgPkg: String? = null

    companion object { @Volatile var active = false }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        if (!running) {
            running = true
            active = true
            addOverlay()
            Thread { loop() }.start()
        }
        return START_NOT_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("fps", "FPS", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "fps")
            .setContentTitle("ZeroGame: счётчик FPS")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    private fun addOverlay() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        tv = TextView(this).apply {
            text = "FPS --"
            setTextColor(Color.GREEN)
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setBackgroundColor(0x99000000.toInt())
            setPadding(16, 8, 16, 8)
        }
        val lp = WindowManager.LayoutParams(
            -2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 24; y = 48 }
        wm!!.addView(tv, lp)
    }

    private fun loop() {
        val h = Handler(Looper.getMainLooper())
        while (running) {
            var text: String
            try {
                val top = Shell.run("dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity' | head -1")
                val pkg = Regex("u\\d+ ([\\w.]+)/").find(top)?.groupValues?.get(1)
                if (pkg == null) text = "FPS -- (нет окна)"
                else if (pkg == packageName) text = "FPS --"
                else {
                    if (avgPkg != pkg) { avgPkg = pkg; sum = 0; cnt = 0; layer = null }
                    var fps = layer?.let { measure(it) } ?: -1
                    if (fps <= 0) {
                        var best = fps
                        for (c in candidates(pkg)) {
                            val f = measure(c)
                            if (f > best) { best = f; layer = c }
                        }
                        fps = best
                    }
                    if (fps < 0) text = "FPS -- (нет слоя)\n$pkg"
                    else {
                        if (fps > 0) { sum += fps; cnt++ }
                        text = "FPS $fps" + if (cnt > 0) " · ср. ${sum / cnt}" else ""
                    }
                }
            } catch (e: Exception) {
                text = "FPS: нет Shizuku"
            }
            h.post { tv?.text = text }
            Thread.sleep(1000)
        }
    }

    private fun candidates(pkg: String): List<String> =
        Shell.run("dumpsys SurfaceFlinger --list").lines().map { it.trim() }
            .filter { it.contains(pkg) && !it.startsWith("Background") }.take(8)

    // Кадры за последнюю секунду. -1 = слой не найден, 0 = кадров нет.
    private fun measure(layer: String): Int {
        val lines = Shell.run("dumpsys SurfaceFlinger --latency '$layer'").lines()
        if (lines.size < 3) return -1
        val rows = lines.drop(1).map { it.trim().split(Regex("\\s+")) }
        for (col in intArrayOf(1, 2, 0)) {
            val ts = rows.mapNotNull { it.getOrNull(col)?.toLongOrNull() }.filter { it > 0 && it != Long.MAX_VALUE }
            if (ts.size < 2) continue
            val last = ts.max()
            if (System.nanoTime() - last > 2_000_000_000L) return 0
            return ts.count { it >= last - 1_000_000_000L }
        }
        return 0
    }

    override fun onDestroy() {
        running = false
        active = false
        try { wm?.removeView(tv) } catch (_: Exception) {}
        super.onDestroy()
    }
}
