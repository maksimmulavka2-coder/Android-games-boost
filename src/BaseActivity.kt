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
    protected val bg = Color.parseColor("#0B0D12")
    protected val green = Color.parseColor("#2ECC71")
    protected val red = Color.parseColor("#EF4444")
    protected val blue = Color.parseColor("#3B82F6")
    protected val neutral = Color.parseColor("#262C3A")

    protected lateinit var status: TextView
    protected lateinit var logView: TextView
    protected lateinit var logScroll: ScrollView
    protected lateinit var cbGm: CheckBox
    protected lateinit var cbKill: CheckBox
    protected lateinit var cbBg: CheckBox
    protected lateinit var cbDnd: CheckBox
    protected lateinit var cbScan: CheckBox
    protected lateinit var cbDex: CheckBox
    protected lateinit var cbDrv: CheckBox
    protected lateinit var cb90: CheckBox
    protected lateinit var cbBlur: CheckBox
    protected lateinit var cbFpm: CheckBox
    protected lateinit var spAnim: Spinner
    protected lateinit var spDrv: Spinner
    protected lateinit var cbIdle: CheckBox
    protected lateinit var cbLat: CheckBox
    protected lateinit var cbDs: CheckBox
    protected var current: String? = null
    protected val prefs by lazy { getSharedPreferences("zg", MODE_PRIVATE) }

    protected val permListener = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refresh() } }
    protected val binderListener = Shizuku.OnBinderReceivedListener { runOnUiThread { refresh() } }

    protected fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()
    protected fun sh(cmd: String): String = Shell.run(cmd)

    protected fun log(s: String) = runOnUiThread {
        logView.append("> $s\n")
        logScroll.post { logScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    protected fun warn(s: String) {
        log(s)
        runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }
    }

    protected open fun busy(on: Boolean) {}

    protected fun refresh() {
        busy(false)
        if (!::status.isInitialized) return
        val on = prefs.contains("saved")
        status.text = when {
            !Shizuku.pingBinder() -> "Shizuku не запущен"
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> "Нет доступа к Shizuku"
            on -> "Изменения применены (откат: «Вернуть всё»)"
            else -> "Готово · ничего не изменено"
        }
        status.setTextColor(if (on) green else Color.parseColor("#C9CEDA"))
        status.background = rounded(Color.parseColor(if (on) "#12301F" else "#1B2130"), 14)
    }

    protected fun ready(): Boolean {
        if (!Shizuku.pingBinder()) { warn("Shizuku не запущен"); return false }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            warn("Нет доступа: нажми «Дать доступ Shizuku»"); return false
        }
        return true
    }

    protected fun diag() {
        if (!ready()) return
        log("Собираю диагностику...")
        Thread {
            try {
                val f = "grep -i -E 'refresh|fps|hz|frame|smooth|screen_rate'"
                val sb = StringBuilder()
                sb.append("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
                for (ns in listOf("system", "global", "secure"))
                    sb.append("--- settings $ns\n").append(sh("settings list $ns | $f | head -40")).append("\n")
                sb.append("--- dumpsys display\n")
                    .append(sh("dumpsys display | grep -i -E 'mActiveSfDisplayMode|mActiveModeId|supportedModes' | head -20")).append("\n")
                val t = sb.toString()
                runOnUiThread {
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("zerogame", t))
                    logView.append(t + "\n")
                    Toast.makeText(this, "Скопировано в буфер", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                log("Ошибка диагностики: ${e.message}")
            }
        }.start()
    }

    protected fun rounded(color: Int, r: Int, stroke: Int = 0) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    protected fun btn(text: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.WHITE)
        background = rounded(color, 26)
        minHeight = dp(52)
        minimumHeight = dp(52)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
    }

    protected fun check(text: String, on: Boolean) = CheckBox(this).apply {
        this.text = text
        isChecked = on
        textSize = 14f
        setTextColor(Color.parseColor("#E8EAF0"))
        buttonTintList = android.content.res.ColorStateList.valueOf(green)
        setPadding(dp(4), dp(6), dp(4), dp(6))
    }
}
