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
        "global zen_mode", "global wifi_scan_always_enabled", "global ble_scan_always_enabled"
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
    private fun enable() {
        if (!ready()) return
        val sel = games.filter { it.value.isChecked }.keys.toList()
        if (sel.isEmpty()) { log("Выбери хотя бы одну игру"); return }
        if (prefs.contains("saved")) { log("Режим уже включён"); return }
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
                prefs.edit().putString("saved", saved.toString()).putStringSet("games", sel.toSet()).putBoolean("dex", dex).apply()
                log("Старые настройки сохранены")

                if (d90) {
                    listOf("min_refresh_rate", "peak_refresh_rate", "user_refresh_rate").forEach { k ->
                        val r = sh("settings put system $k 90")
                        if (r.isNotEmpty()) log("$k: $r")
                    }
                    log("90 Гц записано: min=" + sh("settings get system min_refresh_rate") +
                        " peak=" + sh("settings get system peak_refresh_rate"))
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
                log("ГОТОВО. Запускай игру")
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(32), dp(16), dp(24))
        }
        col.addView(TextView(this).apply {
            text = "ZeroGame"; textSize = 26f; setTextColor(green); setTypeface(null, Typeface.BOLD)
        })
        status = TextView(this).apply { textSize = 15f; setPadding(0, dp(4), 0, dp(8)) }
        col.addView(status)

        col.addView(btn("Открыть Shizuku", Color.DKGRAY) {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i) else log("Shizuku не установлен")
        })
        col.addView(btn("Дать доступ Shizuku", Color.DKGRAY) {
            if (!Shizuku.pingBinder()) log("Сначала запусти Shizuku")
            else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) log("Доступ уже есть")
            else Shizuku.requestPermission(1)
        })

        cb90 = check("Постоянные 90 Гц", true)
        cbAnim = check("Выключить анимации", true)
        cbGm = check("Game Mode: производительность (Android 12+)", true)
        cbKill = check("Закрыть фоновые приложения", true)
        cbFps = check("Счётчик FPS поверх игры", true)
        cbBg = check("Запретить фон приложениям (до отката)", true)
        cbDnd = check("Не беспокоить на время игры", false)
        cbScan = check("Выкл. фоновый поиск Wi-Fi/Bluetooth", true)
        cbDex = check("Оптимизировать код игр (dexopt)", false)
        listOf(cb90, cbAnim, cbGm, cbKill, cbBg, cbDnd, cbScan, cbDex, cbFps).forEach { col.addView(it) }

        spDriver = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Драйвер: не менять", "Драйвер: ANGLE (через Vulkan)", "Драйвер: нативный GLES")
            )
        }
        col.addView(spDriver)
        spScale = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Разрешение игры: не менять", "Разрешение игры: 0.9x", "Разрешение игры: 0.8x",
                    "Разрешение игры: 0.7x", "Разрешение игры: 0.6x")
            )
        }
        col.addView(spScale)

        btnFps = btn(if (FpsService.active) "СЧЁТЧИК FPS: ВЫКЛЮЧИТЬ" else "СЧЁТЧИК FPS: ВКЛЮЧИТЬ", blue) { toggleFps() }
        col.addView(btnFps)
        col.addView(btn("ИГРОВОЙ РЕЖИМ ВКЛ", green) { enable() })
        col.addView(btn("ВЕРНУТЬ ВСЁ", red) { restore() })
        col.addView(btn("ДИАГНОСТИКА (копирует в буфер)", Color.DKGRAY) { diag() })

        col.addView(TextView(this).apply {
            text = "Игры:"; textSize = 16f; setTextColor(Color.WHITE); setPadding(0, dp(16), 0, 0)
        })
        val pm = packageManager
        pm.getInstalledApplications(0)
            .filter { (it.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0 }
            .filter { it.packageName != packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
            .forEach { app ->
                val cb = check(pm.getApplicationLabel(app).toString(), false)
                games[app.packageName] = cb
                val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                row.addView(cb, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(Button(this).apply {
                    text = "▶"
                    setOnClickListener { pm.getLaunchIntentForPackage(app.packageName)?.let { startActivity(it) } }
                }, LinearLayout.LayoutParams(dp(56), -2))
                col.addView(row)
            }

        col.addView(TextView(this).apply {
            text = "Журнал:"; textSize = 16f; setTextColor(Color.WHITE); setPadding(0, dp(16), 0, 0)
        })
        logView = TextView(this).apply {
            setTextColor(green); typeface = Typeface.MONOSPACE; textSize = 12f; setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        logScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#060708"))
            addView(logView)
        }
        col.addView(logScroll, LinearLayout.LayoutParams(-1, dp(180)))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(col, ViewGroup.LayoutParams(-1, -2))
        })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2)
        Shizuku.addRequestPermissionResultListener(permListener)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        refresh()
        if (prefs.contains("saved")) log("Режим был включён. Нажми «ВЕРНУТЬ ВСЁ», чтобы откатить")
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        Shizuku.removeBinderReceivedListener(binderListener)
        super.onDestroy()
    }
}
