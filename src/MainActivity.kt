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

class MainActivity : Activity() {
    private val bg = Color.parseColor("#0F1115")
    private val green = Color.parseColor("#2ECC71")
    private val red = Color.parseColor("#E74C3C")
    private val blue = Color.parseColor("#2F6FDE")

    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var cb90: CheckBox
    private lateinit var cbAnim: CheckBox
    private lateinit var cbKill: CheckBox
    private lateinit var cbGm: CheckBox
    private lateinit var cbFps: CheckBox
    private lateinit var btnFps: Button
    private lateinit var cbDnd: CheckBox; private lateinit var cbScan: CheckBox
    private lateinit var cbBg: CheckBox; private lateinit var cbDex: CheckBox
    private lateinit var spScale: Spinner
    private lateinit var spDriver: Spinner
    private val games = LinkedHashMap<String, CheckBox>()
    private val prefs by lazy { getSharedPreferences("zg", MODE_PRIVATE) }

    // "пространство ключ" — значения этих настроек сохраняются перед включением и возвращаются после
    private val settingsKeys = listOf(
        "system min_refresh_rate", "system peak_refresh_rate", "system user_refresh_rate",
        "global angle_gl_driver_selection_pkgs", "global angle_gl_driver_selection_values",
        "global window_animation_scale", "global transition_animation_scale",
        "global animator_duration_scale",
        "global zen_mode", "global unisoc.display_refreshrate", "global wifi_scan_always_enabled", "global ble_scan_always_enabled"
    )

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refresh() } }
    private val binderListener = Shizuku.OnBinderReceivedListener { runOnUiThread { refresh() } }

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    // ---------- shell через Shizuku ----------
    private fun sh(cmd: String): String = Shell.run(cmd)

    private fun toggleFps() {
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

    private fun diag() {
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

    private fun diagFps() {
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

    private fun ready(): Boolean {
        if (!Shizuku.pingBinder()) { warn("Shizuku не запущен"); return false }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            warn("Нет доступа: нажми «Дать доступ Shizuku»"); return false
        }
        return true
    }

    private fun warn(s: String) {
        log(s)
        runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }
    }

    private fun log(s: String) = runOnUiThread {
        logView.append("> $s\n")
        logScroll.post { logScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun refresh() {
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
    private fun enable(launch: Boolean = false) {
        if (!ready()) return
        val sel = listOfNotNull(current)
        if (sel.isEmpty()) { log("Выбери хотя бы одну игру"); return }
        if (prefs.contains("saved")) {
            log("Режим уже включён")
            if (launch) packageManager.getLaunchIntentForPackage(sel[0])?.let { startActivity(it) }
            return
        }
        if (cbFps.isChecked && !Settings.canDrawOverlays(this)) {
            log("Разреши «Поверх других окон» для ZeroGame и нажми ВКЛ снова")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val drv = spDriver.selectedItemPosition
        val d90 = cb90.isChecked
        val anim = cbAnim.isChecked
        val kill = cbKill.isChecked
        val gm = cbGm.isChecked
        val fps = cbFps.isChecked
        val dnd = cbDnd.isChecked; val scan = cbScan.isChecked
        val bg = cbBg.isChecked; val dex = cbDex.isChecked
        val scale = listOf("", "0.9", "0.8", "0.7", "0.6")[spScale.selectedItemPosition]
        Thread {
            try {
                val saved = JSONObject()
                settingsKeys.forEach { saved.put(it, sh("settings get $it")) }
                prefs.edit().putString("saved", saved.toString()).putStringSet("games", sel.toSet()).putBoolean("dex", dex).putBoolean("pm", d90).apply()
                log("Старые настройки сохранены")

                if (d90) {
                    listOf("min_refresh_rate", "peak_refresh_rate", "user_refresh_rate").forEach { k ->
                        val r = sh("settings put system $k 90")
                        if (r.isNotEmpty()) log("$k: $r")
                    }
                    log("90 Гц записано: min=" + sh("settings get system min_refresh_rate") +
                        " peak=" + sh("settings get system peak_refresh_rate"))
                    // Unisoc (realme C61 и др.): свой ключ частоты
                    sh("settings put global unisoc.display_refreshrate 90")
                    // Android 14+: предпочитаемый режим экрана
                    val wh = Regex("(\\d+)x(\\d+)").find(sh("wm size"))
                    if (wh != null) {
                        val r = sh("cmd display set-user-preferred-display-mode ${wh.groupValues[1]} ${wh.groupValues[2]} 90")
                        if (r.isNotEmpty()) log("режим экрана: $r")
                    }
                    log("Дисплей: " + sh("dumpsys display | grep -i -E 'mActiveModeId|renderFrameRate' | head -2").replace("\n", " | "))
                }
                if (drv > 0) {
                    val v = if (drv == 1) "angle" else "native"
                    sh("settings put global angle_gl_driver_selection_pkgs ${sel.joinToString(",")}")
                    sh("settings put global angle_gl_driver_selection_values ${sel.joinToString(",") { v }}")
                    log("Драйвер: $v (перезапусти игру)")
                }
                if (anim) {
                    sh("settings put global window_animation_scale 0")
                    sh("settings put global transition_animation_scale 0")
                    sh("settings put global animator_duration_scale 0")
                    log("Анимации выключены")
                }
                if (gm) sel.forEach { log("Game Mode ${it}: " + sh("cmd game mode performance $it").ifEmpty { "ok" }) }
                if (dnd) { sh("settings put global zen_mode 1"); log("Не беспокоить: вкл") }
                if (scan) {
                    sh("settings put global wifi_scan_always_enabled 0")
                    sh("settings put global ble_scan_always_enabled 0")
                    log("Фоновый поиск Wi-Fi/Bluetooth выключен")
                }
                if (scale.isNotEmpty()) sel.forEach {
                    log("Разрешение $it x$scale: " + sh("cmd game set --mode performance --downscale $scale $it").ifEmpty { "ok" })
                }
                if (dex) sel.forEach {
                    log("Компиляция $it (до минуты)...")
                    sh("cmd package compile -m speed-profile -f $it")
                }
                if (kill || bg) {
                    val keep = HashSet<String>(sel)
                    keep += packageName
                    keep += "moe.shizuku.privileged.api"
                    packageManager.resolveActivity(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
                    )?.activityInfo?.packageName?.let { keep += it }
                    sh("settings get secure default_input_method").substringBefore('/').let { keep += it }
                    val targets = packageManager.getInstalledApplications(0)
                        .filter { (it.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0 }
                        .map { it.packageName }.filter { it !in keep }
                    if (bg) {
                        prefs.edit().putStringSet("bg", targets.toSet()).apply()
                        targets.forEach {
                            sh("cmd appops set $it RUN_IN_BACKGROUND ignore; cmd appops set $it RUN_ANY_IN_BACKGROUND ignore")
                        }
                        log("Фон запрещён для приложений: ${targets.size}")
                    }
                    if (kill) {
                        targets.forEach { sh("am force-stop $it") }
                        sh("am kill-all")
                        log("Закрыто фоновых приложений: ${targets.size}")
                    }
                }
                if (fps) runOnUiThread {
                    startForegroundService(Intent(this, FpsService::class.java))
                    log("Счётчик FPS запущен")
                }
                log("ГОТОВО")
                if (launch) runOnUiThread {
                    packageManager.getLaunchIntentForPackage(sel[0])?.let { startActivity(it) }
                }
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
            runOnUiThread { refresh() }
        }.start()
    }

    // ---------- вернуть ----------
    private fun restore() {
        if (!ready()) return
        if (!prefs.contains("saved")) { log("Нечего возвращать"); return }
        Thread {
            try {
                runOnUiThread { stopService(Intent(this, FpsService::class.java)) }
                val saved = JSONObject(prefs.getString("saved", "{}")!!)
                saved.keys().forEach { k ->
                    val v = saved.getString(k)
                    val r = if (v == "null" || v.isEmpty()) sh("settings delete $k") else sh("settings put $k $v")
                    log("$k → $v" + if (r.isNotEmpty()) " [$r]" else "")
                }
                if (prefs.getBoolean("pm", false))
                    log("Режим экрана: " + sh("cmd display clear-user-preferred-display-mode").ifEmpty { "сброшен" })
                val dexed = prefs.getBoolean("dex", false)
                prefs.getStringSet("games", emptySet())!!.forEach {
                    sh("cmd game reset $it"); sh("cmd game mode standard $it")
                    if (dexed) sh("cmd package compile --reset $it")
                }
                prefs.getStringSet("bg", emptySet())!!.forEach {
                    sh("cmd appops set $it RUN_IN_BACKGROUND default; cmd appops set $it RUN_ANY_IN_BACKGROUND default")
                }
                log("Game Mode, разрешение и фон возвращены")
                prefs.edit().clear().apply()
                log("Все настройки возвращены")
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
            runOnUiThread { refresh() }
        }.start()
    }

    // ---------- UI ----------
    private fun btn(text: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        setBackgroundColor(color)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    private fun check(text: String, on: Boolean) = CheckBox(this).apply {
        this.text = text; isChecked = on; setTextColor(Color.WHITE)
    }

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
    private var current: String? = null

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
        col.addView(btn("Открыть Shizuku", Color.DKGRAY) {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i) else log("Shizuku не установлен")
        })
        col.addView(btn("Дать доступ Shizuku", Color.DKGRAY) {
            if (!Shizuku.pingBinder()) log("Сначала запусти Shizuku")
            else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) log("Доступ уже есть")
            else Shizuku.requestPermission(1)
        })
        put(col, btnFps)
        col.addView(btn("ВЕРНУТЬ ВСЁ", red) { restore() })

        col.addView(title("Выбери игру:"))
        apps.forEach { a ->
            val row = appRow(a.icon, a.label, null)
            row.setOnClickListener { showGame(a.pkg) }
            col.addView(row)
        }

        col.addView(title("Журнал:"))
        put(col, logScroll)
        col.addView(btn("ДИАГНОСТИКА (копирует в буфер)", Color.DKGRAY) { diag() })
        col.addView(btn("ДИАГНОСТИКА FPS (открой игру за 10 с)", Color.DKGRAY) { diagFps() })
        refresh()
    }

    // ---------- меню игры ----------
    private fun showGame(pkg: String) {
        screen = 1; current = pkg
        val a = apps.first { it.pkg == pkg }
        val col = page()
        col.addView(btn("◀ Назад к списку игр", Color.DKGRAY) { showHome() })
        val head = appRow(a.icon, a.label, a.pkg)
        col.addView(head)
        put(col, status)
        col.addView(btn("▶ ВКЛЮЧИТЬ РЕЖИМ И ЗАПУСТИТЬ", green) { enable(true) })
        col.addView(btn("Только включить режим", blue) { enable(false) })
        col.addVie
