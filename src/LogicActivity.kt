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

abstract class LogicActivity : BaseActivity() {
    protected fun enable(launch: Boolean = false) {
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
    protected fun restore() {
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
}
