package com.zerogame

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import rikka.shizuku.Shizuku

abstract class BaseActivity : Activity() {
    protected val bg = Color.parseColor("#0F1115")
    protected val green = Color.parseColor("#2ECC71")
    protected val red = Color.parseColor("#E74C3C")
    protected val blue = Color.parseColor("#2F6FDE")

    protected lateinit var status: TextView
    protected lateinit var logView: TextView
    protected lateinit var logScroll: ScrollView
    protected lateinit var cb90: CheckBox
    protected lateinit var cbAnim: CheckBox
    protected lateinit var cbKill: CheckBox
    protected lateinit var cbGm: CheckBox
    protected lateinit var cbFps: CheckBox
    protected lateinit var btnFps: Button
    protected lateinit var cbDnd: CheckBox; protected lateinit var cbScan: CheckBox
    protected lateinit var cbBg: CheckBox; protected lateinit var cbDex: CheckBox
    protected lateinit var spScale: Spinner
    protected lateinit var spDriver: Spinner
    protected val games = LinkedHashMap<String, CheckBox>()
    protected val prefs by lazy { getSharedPreferences("zg", MODE_PRIVATE) }

    // "пространство ключ" — значения этих настроек сохраняются перед включением и возвращаются после
    protected val settingsKeys = listOf(
        "system min_refresh_rate", "system peak_refresh_rate", "system user_refresh_rate",
        "global angle_gl_driver_selection_pkgs", "global angle_gl_driver_selection_values",
        "global window_animation_scale", "global transition_animation_scale",
        "global animator_duration_scale",
        "global zen_mode", "global unisoc.display_refreshrate", "global wifi_scan_always_enabled", "global ble_scan_always_enabled"
    )

    protected val permListener = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refresh() } }
    protected val binderListener = Shizuku.OnBinderReceivedListener { runOnUiThread { refresh() } }

    protected fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    // ---------- shell через Shizuku ----------
    protected fun sh(cmd: String): String = Shell.run(cmd)

    protected fun toggleFps() {
        if (FpsService.active) {
            stopService(Intent(this, FpsService::class.java))
            btnFps.text = "СЧЁТЧИК FPS: ВКЛЮЧИТЬ"
            log("Счётчик FPS выключен")
            return
        }
        if (!ready()) return
        if (!Settings.canDrawOverlays(this)) {
            log("Разреши «Поверх других окон» для ZeroGame и нажми снова")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        startForegroundService(Intent(this, FpsService::class.java))
        btnFps.text = "СЧЁТЧИК FPS: ВЫКЛЮЧИТЬ"
        log("Счётчик FPS включён: открой любую игру или приложение")
    }

    protected fun diag() {
        if (!ready()) return
        log("Собираю диагностику...")
        Thread {
            try {
                val f = "grep -i -E 'refresh|fps|hz|frame|smooth|screen_rate'"
                val sb = StringBuilder()
                sb.append("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
                sb.append("${Build.DISPLAY}\n")
                for (ns in listOf("system", "global", "secure"))
                    sb.append("--- settings $ns\n").append(sh("settings list $ns | $f | head -40")).append("\n")
                sb.append("--- dumpsys display\n")
                    .append(sh("dumpsys display | grep -i -E 'fps|refreshrate|supportedmodes|mode' | head -50")).append("\n")
                sb.append("--- prop\n").append(sh("getprop | $f | head -30")).append("\n")
                val t = sb.toString()
                runOnUiThread {
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("zerogame", t))
                    logView.append(t + "\n")
                    Toast.makeText(this, "Скопировано в буфер: вставь в чат", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                log("Ошибка диагностики: ${e.message}")
            }
        }.start()
    }

    protected fun diagFps() {
        if (!ready()) return
        warn("Через 10 секунд соберу данные. Открой игру!")
        Thread {
            try {
                Thread.sleep(10000)
                val sb = StringBuilder()
                val top = sh("dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity' | head -3")
                sb.append("--- top\n").append(top).append("\n")
                val pkg = Regex("u\\d+ ([\\w.]+)/").find(top)?.groupValues?.get(1)
                sb.append("pkg=$pkg\n--- layers\n")
                if (pkg != null) {
                    val layers = sh("dumpsys SurfaceFlinger --list | grep '$pkg'")
                    sb.append(layers).append("\n")
                    layers.lines().take(4).forEach { l ->
                        sb.append("--- latency $l\n")
                            .append(sh("dumpsys SurfaceFlinger --latency '${l.trim()}' | head -6")).append("\n")
                    }
                }
                sb.append("--- SF list head\n").append(sh("dumpsys SurfaceFlinger --list | head -5")).append("\n")
                val t = sb.toString()
                runOnUiThread {
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("zerogame", t))
                    logView.append(t + "\n")
                    Toast.makeText(this, "Скопировано в буфер: вставь в чат", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                log("Ошибка диагностики FPS: ${e.message}")
            }
        }.start()
    }

    protected fun ready(): Boolean {
        if (!Shizuku.pingBinder()) { warn("Shizuku не запущен"); return false }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            warn("Нет доступа: нажми «Дать доступ Shizuku»"); return false
        }
        return true
    }

    protected fun warn(s: String) {
        log(s)
        runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }
    }

    protected fun log(s: String) = runOnUiThread {
        logView.append("> $s\n")
        logScroll.post { logScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    protected fun refresh() {
        if (!::status.isInitialized) return
        val on = prefs.contains("saved")
        status.text = when {
            !Shizuku.pingBinder() -> "Shizuku не запущен"
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> "Нет доступа к Shizuku"
            on -> "Игровой режим: ВКЛ"
            else -> "Готово · режим выключен"
        }
        status.setTextColor(if (on) green else Color.LTGRAY)
    }

    // ---------- включить ----------
    protected fun btn(text: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        setBackgroundColor(color)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    protected fun check(text: String, on: Boolean) = CheckBox(this).apply {
        this.text = text; isChecked = on; setTextColor(Color.WHITE)
    }
    protected var current: String? = null
}
