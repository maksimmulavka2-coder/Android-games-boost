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
    private val k90 = listOf("system min_refresh_rate", "system peak_refresh_rate", "system user_refresh_rate")
    private val kDev = listOf("global unisoc.display_refreshrate", "global vivo_screen_refresh_rate_mode")
    private val kAnim = listOf(
        "global window_animation_scale", "global transition_animation_scale",
        "global animator_duration_scale", "global disable_window_blurs"
    )
    private val kZen = "global zen_mode"
    private val kScan = listOf("global wifi_scan_always_enabled", "global ble_scan_always_enabled")
    private val kDrv = "global game_driver_opt_in_apps"

    // ---------- снимок исходных значений (хранится первым значением, повторно не затирается) ----------
    protected fun saved() = JSONObject(prefs.getString("saved", "{}")!!)

    protected fun snap(keys: List<String>) {
        val s = saved()
        keys.forEach { if (!s.has(it)) s.put(it, sh("settings get $it")) }
        prefs.edit().putString("saved", s.toString()).apply()
    }

    protected fun same(now: String, v: String) =
        now == v || (now.toDoubleOrNull() != null && now.toDoubleOrNull() == v.toDoubleOrNull())

    protected fun setv(k: String, v: String): Boolean {
        sh("settings put $k $v")
        return same(sh("settings get $k"), v)
    }

    protected fun back(keys: List<String>) {
        val s = saved()
        keys.forEach {
            if (s.has(it)) {
                val v = s.getString(it)
                if (v == "null" || v.isEmpty()) sh("settings delete $it") else sh("settings put $it $v")
            }
        }
    }

    protected fun addSet(name: String, items: Collection<String>) {
        prefs.edit().putStringSet(name, prefs.getStringSet(name, emptySet())!! + items).apply()
    }

    protected fun isBad(r: String) = Regex("(?i)exception|error|unknown|not found|denied|usage|invalid").containsMatchIn(r)

    protected open fun extras(pkg: String) {}

    protected fun ramMb(): Long {
        val kb = Regex("(\\d+)").find(sh("grep MemAvailable /proc/meminfo"))?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return kb / 1024
    }

    // ---------- отдельные действия ----------
    private fun gameProfile(pkg: String) {
        val r = sh("cmd game mode performance $pkg")
        if (isBad(r)) log("Game Mode: не поддерживается этой прошивкой ($r)")
        else {
            addSet("games", listOf(pkg))
            log("Game Mode: профиль «производительность» принят системой (ошибок нет, эффект зависит от игры)")
        }
    }

    private fun background(pkg: String, kill: Boolean, bgOff: Boolean) {
        val keep = HashSet<String>()
        keep.add(pkg); keep.add(packageName); keep.add("moe.shizuku.privileged.api")
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName?.let { keep.add(it) }
        keep.add(sh("settings get secure default_input_method").substringBefore('/'))
        val targets = packageManager.getInstalledApplications(0)
            .filter { (it.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0 }
            .map { it.packageName }.filter { it !in keep }
        if (bgOff) {
            addSet("bg", targets)
            targets.forEach {
                sh("cmd appops set $it RUN_IN_BACKGROUND ignore; cmd appops set $it RUN_ANY_IN_BACKGROUND ignore")
            }
            log("Фон запрещён для приложений: ${targets.size} (вернётся кнопкой «Вернуть всё»)")
        }
        if (kill) {
            targets.forEach { sh("am force-stop $it") }
            sh("am kill-all")
            log("Закрыто фоновых приложений: ${targets.size}")
        }
    }

    private fun is90() = sh("dumpsys display | grep mActiveSfDisplayMode").contains("peakRefreshRate=90")

    private fun try90() {
        val dev = kDev.filter { sh("settings get $it") != "null" }
        val keys = k90 + dev
        snap(keys)
        keys.forEach { if (it.startsWith("system") || it.contains("unisoc")) setv(it, "90") }
        Thread.sleep(1500)
        var ok = is90()
        val vk = "global vivo_screen_refresh_rate_mode"
        if (!ok && vk in dev) for (v in listOf("2", "0", "3")) {
            setv(vk, v)
            Thread.sleep(1500)
            if (is90()) { ok = true; break }
        }
        if (ok) log("90 Гц: включена, подтверждено системой")
        else {
            back(keys)
            log("90 Гц: НЕ СРАБОТАЛО. Прошивка не даёт сменить частоту без root/спец. средств, значения возвращены.")
        }
    }

    // ---------- инструмент 1: игровой режим ----------
    protected fun enable(launch: Boolean) {
        if (!ready()) return
        val pkg = current ?: return
        val gm = cbGm.isChecked; val kill = cbKill.isChecked; val bgOff = cbBg.isChecked
        val dnd = cbDnd.isChecked; val scan = cbScan.isChecked; val dex = cbDex.isChecked
        val d90 = cb90.isChecked
        busy(true)
        Thread {
            try {
                snap(listOf())
                val ram0 = ramMb()
                log("— Игровой режим —")
                if (gm) gameProfile(pkg)
                if (kill || bgOff) background(pkg, kill, bgOff)
                if (dnd) {
                    snap(listOf(kZen))
                    log(if (setv(kZen, "1")) "Не беспокоить: включено" else "Не беспокоить: не применилось")
                }
                if (scan) {
                    snap(kScan)
                    val a = setv(kScan[0], "0"); val b = setv(kScan[1], "0")
                    log(if (a && b) "Фоновый поиск Wi-Fi/Bluetooth: выключен" else "Фоновый поиск: не применился (прошивка не разрешает)")
                }
                if (dex) {
                    prefs.edit().putBoolean("dex", true).apply()
                    addSet("games", listOf(pkg))
                    log("Компиляция кода игры (до минуты)...")
                    val r = sh("cmd package compile -m speed-profile -f $pkg")
                    log(if (isBad(r)) "dexopt: не удалось ($r)" else "dexopt: готово")
                }
                if (d90) try90()
                extras(pkg)
                Thread.sleep(1500)
                log("ОЗУ доступно: было $ram0 МБ, стало ${ramMb()} МБ")
                log("ℹ Недоступно без root и пропущено: смена разрешения игры и счётчик FPS.")
                log("ГОТОВО")
                if (launch) {
                    if (prefs.getBoolean("drv", false)) sh("am force-stop $pkg")
                    runOnUiThread { packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }
                }
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
            runOnUiThread { refresh() }
        }.start()
    }

    // ---------- инструмент 2: визуальная плавность ----------
    protected fun smooth() {
        if (!ready()) return
        val sc = if (spAnim.selectedItemPosition == 0) "0" else "0.5"
        val blur = cbBlur.isChecked; val fpm = cbFpm.isChecked
        busy(true)
        Thread {
            try {
                snap(kAnim)
                log("— Визуальная плавность —")
                val ok = kAnim.take(3).map { setv(it, sc) }.all { it }
                log(if (ok) "Анимации: шкала x$sc, значения проверены" else "Анимации: часть значений не применилась")
                if (blur) log(
                    if (setv("global disable_window_blurs", "1")) "Размытие окон: выключено"
                    else "Размытие окон: не поддерживается этой прошивкой"
                )
                if (fpm) {
                    val r = sh("cmd power set-fixed-performance-mode-enabled true")
                    if (isBad(r)) log("Фиксированный режим производительности: не поддерживается ($r)")
                    else {
                        prefs.edit().putBoolean("fpm", true).apply()
                        log("Фиксированный режим производительности: команда принята (проверить эффект нельзя)")
                    }
                }
                log("ГОТОВО")
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
            runOnUiThread { refresh() }
        }.start()
    }

    // ---------- инструмент 3: нагрузка на графику ----------
    protected fun graphics() {
        if (!ready()) return
        val pkg = current ?: return
        busy(true)
        Thread {
            try {
                snap(listOf())
                log("— Снижение нагрузки на графику —")
                gameProfile(pkg)
                background(pkg, true, true)
                val r = sh("pm trim-caches 4G")
                log(if (isBad(r)) "Очистка кэша: не поддерживается ($r)" else "Очистка кэша приложений: команда выполнена")
                log("ℹ Тени и текстуры игры снаружи изменить нельзя. Поставь в самой игре: тени — выкл, текстуры — низкие, сглаживание — выкл, лимит FPS — 30 или 60.")
                log("ГОТОВО")
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
            runOnUiThread { refresh() }
        }.start()
    }

    // ---------- вернуть всё ----------
    protected fun restore() {
        if (!ready()) return
        if (!prefs.contains("saved")) { log("Нечего возвращать"); return }
        busy(true)
        Thread {
            try {
                log("— Возврат —")
                val s = saved()
                var bad = 0
                s.keys().forEach { k ->
                    val v = s.getString(k)
                    if (v == "null" || v.isEmpty()) sh("settings delete $k") else sh("settings put $k $v")
                    val now = sh("settings get $k")
                    if (same(now, v)) log("✓ $k = $v") else { bad++; log("✗ $k: сейчас $now, было $v") }
                }
                val dexed = prefs.getBoolean("dex", false)
                prefs.getStringSet("games", emptySet())!!.forEach {
                    sh("cmd game reset $it"); sh("cmd game mode standard $it")
                    if (dexed) sh("cmd package compile --reset $it")
                }
                val bgs = prefs.getStringSet("bg", emptySet())!!
                bgs.forEach {
                    sh("cmd appops set $it RUN_IN_BACKGROUND default; cmd appops set $it RUN_ANY_IN_BACKGROUND default")
                }
                if (bgs.isNotEmpty()) log("✓ Фон разрешён обратно: ${bgs.size} приложений")
                if (prefs.getBoolean("fpm", false)) {
                    sh("cmd power set-fixed-performance-mode-enabled false")
                    log("✓ Фиксированный режим производительности выключен")
                }
                if (prefs.getBoolean("lat", false)) {
                    sh("cmd wifi force-low-latency-mode disabled")
                    log("✓ Wi-Fi: низкая задержка выключена")
                }
                prefs.getStringSet("idle", emptySet())!!.forEach { sh("cmd deviceidle whitelist -$it") }
                prefs.all.keys.filter { it.startsWith("bucket_") }.forEach { k ->
                    sh("am set-standby-bucket ${k.removePrefix("bucket_")} ${prefs.getString(k, "working_set")}")
                }
                if (prefs.getString("ds_prev", "") == "off") {
                    sh("cmd netpolicy set restrict-background false")
                    log("✓ Экономия трафика выключена")
                }
                val keep = prefs.getString("saved", "{}")
                prefs.edit().clear().apply()
                if (bad > 0) {
                    prefs.edit().putString("saved", keep).apply()
                    log("Не вернулось параметров: $bad. Нажми «Вернуть всё» ещё раз или проверь вручную.")
                } else log("ВСЁ ВОЗВРАЩЕНО")
            } catch (e: Exception) {
                log("Ошибка: ${e.message}")
            }
            runOnUiThread { refresh() }
        }.start()
    }
}
