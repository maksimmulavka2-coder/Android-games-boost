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

abstract class ToolsActivity : LogicActivity() {
    private val kPkgs = "global angle_gl_driver_selection_pkgs"
    private val kVals = "global angle_gl_driver_selection_values"
    private val kGd = "global game_driver_opt_in_apps"

    // ---------- графический драйвер ----------
    protected fun driver() {
        if (!ready()) return
        val pkg = current ?: return
        val choice = listOf("angle", "native", "default")[spDrv.selectedItemPosition]
        val gd = cbDrv.isChecked
        busy(true)
        Thread {
            try {
                snap(listOf())
                log("— Графический драйвер —")
                val prop = sh("getprop ro.gfx.angle.supported")
                val lib = !sh("ls /system/lib64/libGLESv2_angle.so 2>&1").contains("No such")
                val pk = sh("pm path com.android.angle").startsWith("package:") ||
                    sh("pm path org.chromium.angle").startsWith("package:")
                log("ANGLE на телефоне: флаг=${prop.ifEmpty { "нет" }}, системная библиотека=${if (lib) "есть" else "нет"}, пакет=${if (pk) "есть" else "нет"}")
                if (!lib && !pk && prop != "true")
                    log("⚠ ANGLE не найден: выбор драйвера, скорее всего, ничего не изменит")
                snap(listOf(kPkgs, kVals))
                val oldP = sh("settings get global angle_gl_driver_selection_pkgs")
                    .let { if (it == "null" || it.isEmpty()) emptyList<String>() else it.split(",") }
                val oldV = sh("settings get global angle_gl_driver_selection_values")
                    .let { if (it == "null" || it.isEmpty()) emptyList<String>() else it.split(",") }
                val ps = ArrayList<String>()
                val vs = ArrayList<String>()
                oldP.forEachIndexed { i, p ->
                    if (p != pkg && i < oldV.size) { ps.add(p); vs.add(oldV[i]) }
                }
                ps.add(pkg); vs.add(choice)
                val a = setv(kPkgs, ps.joinToString(","))
                val b = setv(kVals, vs.joinToString(","))
                log(if (a && b) "Драйвер OpenGL: $pkg = $choice (записано, проверено чтением)" else "Драйвер OpenGL: настройка не записалась")
                if (gd) {
                    snap(listOf(kGd))
                    log(
                        if (setv(kGd, pkg)) "Game Driver: записано. Сработает, только если на телефоне есть обновляемый драйвер GPU (на Mali/Helio обычно нет)"
                        else "Game Driver: не записалось"
                    )
                }
                prefs.edit().putBoolean("drv", true).apply()
                log("Игру нужно перезапустить (кнопка ▶ сделает это сама), потом нажми «Проверить драйвер».")
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
            runOnUiThread { refresh() }
        }.start()
    }

    protected fun checkDriver() {
        if (!ready()) return
        Thread {
            try {
                log("— Проверка драйвера —")
                val out = sh("logcat -d | grep -i -E 'ANGLE|GraphicsEnvironment' | tail -10")
                if (out.isEmpty()) log("В логе системы нет записей про ANGLE: игра не запускалась после смены или драйвер не подхватился.")
                else {
                    out.lines().forEach { log(it.take(150)) }
                    when {
                        out.contains("Failed to find ANGLE package") ->
                            log("Итог: ANGLE-пакет не найден. На этом телефоне драйвер без root не подключается.")
                        out.contains("Version (") || out.contains("ANGLE package enabled") ->
                            log("Итог: ANGLE загружен.")
                        else -> log("Итог: чёткого подтверждения загрузки ANGLE нет.")
                    }
                }
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
        }.start()
    }

    // ---------- состояние телефона ----------
    protected fun phoneState() {
        if (!ready()) return
        Thread {
            try {
                log("— Состояние телефона —")
                val t = Regex("temperature: (\\d+)").find(sh("dumpsys battery"))?.groupValues?.get(1)?.toIntOrNull()
                log("Температура батареи: " + (if (t != null) "${t / 10.0} °C" else "нет данных"))
                log("Тепловой статус: " + sh("dumpsys thermalservice | grep -i 'Thermal Status'").ifEmpty { "нет данных" })
                log("ОЗУ доступно: ${ramMb()} МБ")
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
        }.start()
    }

    // ---------- дополнительные действия для игрового режима ----------
    override fun extras(pkg: String) {
        if (cbIdle.isChecked) {
            val r = sh("cmd deviceidle whitelist +$pkg")
            if (sh("cmd deviceidle whitelist").contains(pkg)) {
                addSet("idle", listOf(pkg))
                log("Doze: игра в белом списке (проверено)")
            } else log("Doze: белый список не применился ($r)")
            if (!prefs.contains("bucket_$pkg")) {
                val prev = sh("am get-standby-bucket $pkg").trim().lowercase()
                if (prev.isNotEmpty() && !isBad(prev)) prefs.edit().putString("bucket_$pkg", prev).apply()
            }
            sh("am set-standby-bucket $pkg active")
            val now = sh("am get-standby-bucket $pkg").trim().lowercase()
            log(
                if (now == "10" || now.contains("active")) "Приоритет приложения: «активное» (проверено)"
                else "Приоритет приложения: не изменился (сейчас: $now)"
            )
        }
        if (cbLat.isChecked) {
            val r = sh("cmd wifi force-low-latency-mode enabled")
            if (isBad(r)) log("Wi-Fi низкая задержка: не поддерживается без root ($r)")
            else {
                prefs.edit().putBoolean("lat", true).apply()
                log("Wi-Fi низкая задержка: команда принята (эффект проверить нельзя, зависит от Wi-Fi чипа)")
            }
        }
        if (cbDs.isChecked) {
            val before = sh("cmd netpolicy get restrict-background")
            if (isBad(before)) log("Экономия трафика: не поддерживается ($before)")
            else {
                if (!prefs.contains("ds_prev")) {
                    prefs.edit().putString("ds_prev", if (before.contains("enabled", true)) "on" else "off").apply()
                }
                sh("cmd netpolicy set restrict-background true")
                val now = sh("cmd netpolicy get restrict-background")
                log(if (now.contains("enabled", true)) "Экономия трафика: включена (проверено)" else "Экономия трафика: не включилась ($now)")
            }
        }
    }
}
