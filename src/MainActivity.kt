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

class MainActivity : ToolsActivity() {
    private class AppItem(val pkg: String, val label: String, val icon: android.graphics.drawable.Drawable)

    private val apps: List<AppItem> by lazy {
        val pm = packageManager
        pm.getInstalledApplications(0)
            .filter { (it.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0 }
            .filter { it.packageName != packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { AppItem(it.packageName, pm.getApplicationLabel(it).toString(), pm.getApplicationIcon(it)) }
            .sortedBy { it.label.lowercase() }
    }
    private lateinit var root: ScrollView
    private var screen = 0

    private fun put(col: LinearLayout, v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
        col.addView(v)
    }

    private fun title(t: String) = TextView(this).apply {
        text = t; textSize = 16f; setTextColor(Color.WHITE); setPadding(0, dp(16), 0, dp(4))
    }

    private fun page(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(32), dp(16), dp(24))
        }
        root.removeAllViews()
        root.addView(col, ViewGroup.LayoutParams(-1, -2))
        root.scrollTo(0, 0)
        return col
    }

    private fun appRow(icon: android.graphics.drawable.Drawable, name: String, sub: String?) =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.parseColor("#1A1D24"))
            addView(ImageView(context).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(dp(44), dp(44)))
            val tx = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            tx.addView(TextView(context).apply { text = name; textSize = 16f; setTextColor(Color.WHITE) })
            if (sub != null) tx.addView(TextView(context).apply { text = sub; textSize = 11f; setTextColor(Color.GRAY) })
            addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }

    // ---------- главный экран ----------
    private fun showHome() {
        screen = 0; current = null
        val col = page()
        col.addView(TextView(this).apply {
            text = "ZeroGame"; textSize = 28f; setTextColor(green); setTypeface(null, Typeface.BOLD)
        })
        col.addView(TextView(this).apply { text = "Игровой режим для Android"; setTextColor(Color.GRAY) })
        put(col, status)
        col.addView(TextView(this).apply {
            text = "Без root недоступны: смена разрешения игры и счётчик FPS. Остальное применяется с проверкой, результат пишется в журнал."
            textSize = 12f; setTextColor(Color.GRAY)
        })
        col.addView(btn("Открыть Shizuku", Color.DKGRAY) {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i) else log("Shizuku не установлен")
        })
        col.addView(btn("Дать доступ Shizuku", Color.DKGRAY) {
            if (!Shizuku.pingBinder()) log("Сначала запусти Shizuku")
            else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) log("Доступ уже есть")
            else Shizuku.requestPermission(1)
        })
        col.addView(btn("ВЕРНУТЬ ВСЁ", red) { restore() })

        col.addView(title("Выбери игру:"))
        apps.forEach { a ->
            val row = appRow(a.icon, a.label, null)
            row.setOnClickListener { showGame(a.pkg) }
            col.addView(row)
        }
        col.addView(title("Журнал:"))
        put(col, logScroll)
        col.addView(btn("СОСТОЯНИЕ ТЕЛЕФОНА (ОЗУ, температура)", Color.DKGRAY) { phoneState() })
        col.addView(btn("ДИАГНОСТИКА (копирует в буфер)", Color.DKGRAY) { diag() })
        refresh()
    }

    // ---------- меню игры ----------
    private fun showGame(pkg: String) {
        screen = 1; current = pkg
        val a = apps.first { it.pkg == pkg }
        val col = page()
        col.addView(btn("◀ Назад к списку игр", Color.DKGRAY) { showHome() })
        col.addView(appRow(a.icon, a.label, a.pkg))
        put(col, status)
        col.addView(btn("▶ ВКЛЮЧИТЬ РЕЖИМ И ЗАПУСТИТЬ", green) { enable(true) })

        col.addView(title("1. Игровой режим"))
        listOf(cbGm, cbKill, cbBg, cbDnd, cbScan, cbDex, cb90, cbIdle, cbLat, cbDs).forEach { put(col, it) }
        col.addView(btn("Только включить режим", blue) { enable(false) })

        col.addView(title("2. Графический драйвер"))
        put(col, spDrv)
        put(col, cbDrv)
        col.addView(TextView(this).apply {
            text = "ANGLE работает, только если он есть в системе телефона. После применения игру нужно перезапустить, затем нажми «Проверить»: приложение покажет, что система записала в лог."
            textSize = 12f; setTextColor(Color.LTGRAY)
        })
        col.addView(btn("Применить драйвер", blue) { driver() })
        col.addView(btn("Проверить драйвер (после запуска игры)", Color.DKGRAY) { checkDriver() })

        col.addView(title("3. Визуальная плавность"))
        put(col, spAnim)
        put(col, cbBlur)
        put(col, cbFpm)
        col.addView(btn("Применить плавность", blue) { smooth() })

        col.addView(title("4. Тени и текстуры (нагрузка на графику)"))
        col.addView(TextView(this).apply {
            text = "Тени и текстуры игры снаружи изменить нельзя. Кнопка ниже включает игровой профиль, режет фоновую нагрузку и чистит кэш. Сами тени, текстуры и сглаживание поставь в настройках игры: тени — выкл, текстуры — низкие, лимит FPS — 30 или 60."
            textSize = 13f; setTextColor(Color.LTGRAY)
        })
        col.addView(btn("Снизить нагрузку на графику", blue) { graphics() })

        col.addView(btn("Состояние телефона (ОЗУ, температура)", Color.DKGRAY) { phoneState() })
        col.addView(btn("ВЕРНУТЬ ВСЁ", red) { restore() })
        col.addView(title("Журнал:"))
        put(col, logScroll)
        refresh()
    }

    @Deprecated("back")
    override fun onBackPressed() {
        if (screen == 1) showHome() else super.onBackPressed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cbGm = check("Game Mode: профиль производительности", true)
        cbKill = check("Закрыть фоновые приложения", true)
        cbBg = check("Запретить фон приложениям (до отката)", true)
        cbDnd = check("Не беспокоить на время игры", false)
        cbScan = check("Выкл. фоновый поиск Wi-Fi/Bluetooth", true)
        cbDex = check("Оптимизировать код игры (dexopt)", false)
        cbDrv = check("Ещё и Game Driver (нужен обновляемый драйвер GPU)", false)
        cbIdle = check("Защитить игру от ограничений системы (Doze, standby)", true)
        cbLat = check("Wi-Fi: низкая задержка (если разрешит система)", false)
        cbDs = check("Экономия трафика: ограничить фоновую сеть", false)
        cb90 = check("Попытаться включить 90 Гц (с проверкой)", false)
        cbBlur = check("Отключить размытие окон", true)
        cbFpm = check("Фиксированный режим производительности", false)
        spAnim = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Шкала анимаций: выключить (0x)", "Шкала анимаций: быстрее (0.5x)")
            )
        }
        spDrv = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Драйвер OpenGL: ANGLE (через Vulkan)", "Драйвер OpenGL: нативный (системный)", "Драйвер OpenGL: на усмотрение системы")
            )
        }
        status = TextView(this).apply { textSize = 15f; setPadding(0, dp(8), 0, dp(8)) }
        logView = TextView(this).apply {
            setTextColor(green); typeface = Typeface.MONOSPACE; textSize = 12f; setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        logScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#060708"))
            addView(logView)
            layoutParams = LinearLayout.LayoutParams(-1, dp(220))
        }
        root = ScrollView(this).apply { setBackgroundColor(bg) }
        setContentView(root)
        showHome()
        Shizuku.addRequestPermissionResultListener(permListener)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        refresh()
        if (prefs.contains("saved")) log("Есть применённые изменения. «ВЕРНУТЬ ВСЁ» откатит их")
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        Shizuku.removeBinderReceivedListener(binderListener)
        super.onDestroy()
    }
}
