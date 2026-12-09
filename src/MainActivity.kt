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
        text = t; textSize = 17f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(20), 0, dp(4))
    }

    private fun muted(t: String) = TextView(this).apply {
        text = t; textSize = 12f; setTextColor(Color.parseColor("#8B93A5"))
    }

    private fun page(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(36), dp(16), dp(28))
        }
        root.removeAllViews()
        root.addView(col, ViewGroup.LayoutParams(-1, -2))
        root.scrollTo(0, 0)
        return col
    }

    // карточка-раздел: заголовок + короткое пояснение
    private fun card(head: String?, hint: String?): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor("#151922"), 18, Color.parseColor("#222834"))
            setPadding(dp(16), dp(14), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        }
        if (head != null) c.addView(TextView(this).apply {
            text = head; textSize = 16f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
        })
        if (hint != null) c.addView(muted(hint).apply { setPadding(0, dp(3), 0, dp(6)) })
        return c
    }

    private fun appRow(icon: android.graphics.drawable.Drawable, name: String, sub: String?, chevron: Boolean) =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.parseColor("#151922"), 16, Color.parseColor("#222834"))
            addView(ImageView(context).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(dp(46), dp(46)))
            val tx = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
            tx.addView(TextView(context).apply {
                text = name; textSize = 16f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
            })
            if (sub != null) tx.addView(TextView(context).apply {
                text = sub; textSize = 11f; setTextColor(Color.parseColor("#8B93A5"))
            })
            addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
            if (chevron) addView(TextView(context).apply {
                text = "›"; textSize = 28f; setTextColor(Color.parseColor("#8B93A5"))
            })
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }

    // ---------- главный экран ----------
    private fun showHome() {
        screen = 0; current = null
        val col = page()
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = "⚡"; textSize = 26f; gravity = Gravity.CENTER; setTextColor(green)
            background = rounded(Color.parseColor("#12301F"), 16)
        }, LinearLayout.LayoutParams(dp(52), dp(52)))
        val ht = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        ht.addView(TextView(this).apply {
            text = "ZeroGame"; textSize = 26f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
        })
        ht.addView(muted("Игровой режим для Android"))
        head.addView(ht)
        col.addView(head)
        put(col, status)

        val sc = card("Shizuku", "Без root недоступны: смена разрешения игры и счётчик FPS. Остальное применяется с проверкой, результат пишется в журнал.")
        val row = LinearLayout(this)
        row.addView(btn("Открыть", neutral) {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i) else log("Shizuku не установлен")
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6); topMargin = dp(8) })
        row.addView(btn("Дать доступ", neutral) {
            if (!Shizuku.pingBinder()) log("Сначала запусти Shizuku")
            else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) log("Доступ уже есть")
            else Shizuku.requestPermission(1)
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6); topMargin = dp(8) })
        sc.addView(row)
        col.addView(sc)
        col.addView(btn("ВЕРНУТЬ ВСЁ", red) { restore() })

        col.addView(title("Игры"))
        if (apps.isEmpty()) col.addView(muted("Установленных игр и приложений не найдено"))
        apps.forEach { a ->
            val r = appRow(a.icon, a.label, null, true)
            r.setOnClickListener { showGame(a.pkg) }
            col.addView(r)
        }

        val lc = card("Журнал", null)
        put(lc, logScroll)
        col.addView(lc)
        col.addView(btn("Состояние телефона (ОЗУ, температура)", neutral) { phoneState() })
        col.addView(btn("Диагностика (копирует в буфер)", neutral) { diag() })
        refresh()
        blurIn()
    }

    // ---------- меню игры ----------
    private fun showGame(pkg: String) {
        screen = 1; current = pkg
        val a = apps.first { it.pkg == pkg }
        val col = page()
        col.addView(btn("‹  Назад к списку игр", neutral) { showHome() })
        col.addView(appRow(a.icon, a.label, a.pkg, false))
        put(col, status)
        col.addView(btn("▶  ВКЛЮЧИТЬ РЕЖИМ И ЗАПУСТИТЬ", green) { enable(true) })

        val c1 = card("1 · Игровой режим", "Профиль производительности, фон, сеть и защита игры от ограничений системы.")
        listOf(cbGm, cbKill, cbBg, cbDnd, cbScan, cbDex, cb90, cbIdle, cbLat, cbDs).forEach { put(c1, it) }
        c1.addView(btn("Только включить режим", blue) { enable(false) })
        col.addView(c1)

        val c2 = card("2 · Графический драйвер", "ANGLE работает, только если он есть в системе. После применения игру нужно перезапустить, затем нажми «Проверить»: приложение покажет, что система записала в лог.")
        put(c2, spDrv)
        put(c2, cbDrv)
        c2.addView(btn("Применить драйвер", blue) { driver() })
        c2.addView(btn("Проверить драйвер (после запуска игры)", neutral) { checkDriver() })
        col.addView(c2)

        val c3 = card("3 · Визуальная плавность", "Шкала анимаций, размытие окон и фиксированный режим производительности.")
        put(c3, spAnim)
        put(c3, cbBlur)
        put(c3, cbFpm)
        c3.addView(btn("Применить плавность", blue) { smooth() })
        col.addView(c3)

        val c4 = card("4 · Тени и текстуры", "Тени и текстуры игры снаружи изменить нельзя. Кнопка включает игровой профиль, режет фоновую нагрузку и чистит кэш. Тени, текстуры и сглаживание поставь в настройках игры: тени — выкл, текстуры — низкие, лимит FPS — 30 или 60.")
        c4.addView(btn("Снизить нагрузку на графику", blue) { graphics() })
        col.addView(c4)

        col.addView(btn("Состояние телефона (ОЗУ, температура)", neutral) { phoneState() })
        col.addView(btn("ВЕРНУТЬ ВСЁ", red) { restore() })
        val lc = card("Журнал", null)
        put(lc, logScroll)
        col.addView(lc)
        refresh()
        blurIn()
    }

    private lateinit var busyView: FrameLayout
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val autoHide = Runnable { busy(false) }

    // затемнение + размытие всего экрана, пока идёт применение настроек
    override fun busy(on: Boolean) {
        if (!::busyView.isInitialized) return
        handler.removeCallbacks(autoHide)
        busyView.visibility = if (on) View.VISIBLE else View.GONE
        if (Build.VERSION.SDK_INT >= 31) {
            root.setRenderEffect(
                if (on) android.graphics.RenderEffect.createBlurEffect(18f, 18f, android.graphics.Shader.TileMode.CLAMP)
                else null
            )
        }
        if (on) handler.postDelayed(autoHide, 120000)
    }

    // мягкое «проявление» экрана из размытия при переходах
    private fun blurIn() {
        if (Build.VERSION.SDK_INT < 31) return
        val an = android.animation.ValueAnimator.ofFloat(22f, 0.5f)
        an.duration = 260
        an.addUpdateListener {
            val v = it.animatedValue as Float
            root.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(v, v, android.graphics.Shader.TileMode.CLAMP))
        }
        an.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) { root.setRenderEffect(null) }
        })
        an.start()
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
        status = TextView(this).apply {
            textSize = 14f; gravity = Gravity.CENTER; setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        }
        logView = TextView(this).apply {
            setTextColor(green); typeface = Typeface.MONOSPACE; textSize = 12f; setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        logScroll = ScrollView(this).apply {
            background = rounded(Color.parseColor("#0A0C10"), 12)
            addView(logView)
            layoutParams = LinearLayout.LayoutParams(-1, dp(240))
        }
        root = ScrollView(this).apply { setBackgroundColor(bg) }
        busyView = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            setBackgroundColor(Color.parseColor("#99080A0F"))
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(Color.parseColor("#E61A1F2B"), 22, Color.parseColor("#2A3142"))
                setPadding(dp(32), dp(26), dp(32), dp(26))
                addView(ProgressBar(context))
                addView(TextView(context).apply {
                    text = "Применяю настройки…"
                    gravity = Gravity.CENTER; textSize = 14f; setTextColor(Color.WHITE)
                    setPadding(0, dp(14), 0, 0)
                })
            }
            addView(box, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        val frame = FrameLayout(this).apply {
            setBackgroundColor(bg)
            addView(root, FrameLayout.LayoutParams(-1, -1))
            addView(busyView, FrameLayout.LayoutParams(-1, -1))
        }
        setContentView(frame)
        window.statusBarColor = bg
        window.navigationBarColor = bg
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
