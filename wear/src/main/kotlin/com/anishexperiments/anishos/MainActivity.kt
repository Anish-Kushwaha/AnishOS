package com.anishexperiments.anishos

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anishexperiments.anishos.kernel.CalcEngine
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RunLevel
import com.anishexperiments.anishos.secops.CryptoToolkit
import com.anishexperiments.anishos.secops.LocalPostureInput
import com.anishexperiments.anishos.secops.NetProbeEngine
import com.anishexperiments.anishos.secops.SecurityReference
import com.anishexperiments.anishos.secops.VulnAuditEngine
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * AnishOS v2.1 Watch OS — Minimalist Kali-Dark Wearable UI.
 * Clean sans-serif chrome, flat vector WatchIconView icons, rounded matte slate cards,
 * smooth WatchBarView gauges, and monospace strictly inside Terminal / Editor / logs.
 */
class MainActivity : Activity(), WatchOsEngine.UiObserver {
    private val danger = Color.parseColor("#E05252")
    private val warn = Color.parseColor("#E2A84B")

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val btPermReq = 41
    private var focusTimer: CountDownTimer? = null
    private var tickRunnable: Runnable? = null
    private var pinBuffer = ""
    private var fmDir = "/home/anish"
    private var editorPath = "/home/anish/Notes/checklist.md"
    private var netOut = "Enter an authorized host or IP and run probe."
    private var vulnOut = "Check local device posture or scan an authorized host."
    private var cryptoOut = "Offline SHA-256, Base64, JWT, entropy, TOTP & CSPRNG."
    private var activePlaybook = "owasp"
    private var calcExpr = "0xFF * 4"
    private var calcOut = "DEC: 1020  ·  HEX: 0x3FC"
    private var activeScroll: ScrollView? = null
    private var pendingTermScroll = false
    private val termCmdHistory = ArrayList<String>()
    private var termHistIdx = -1
    private val shellLog = ArrayList<String>().apply {
        add("┌──(anish㉿watch)-[~]")
        add("└─$ Type 'help' to begin.")
    }

    private lateinit var rootFrame: FrameLayout
    private lateinit var hudRing: HudRingView
    private lateinit var mount: FrameLayout
    private lateinit var toastBar: TextView
    private val hideToast = Runnable { toastBar.visibility = View.GONE }

    private val engine get() = WatchOsEngine
    private val isLight get() = engine.kernel.theme == OsTheme.MINIMAL_LIGHT
    private val bg get() = if (isLight) Color.parseColor("#F1F5F8") else Color.BLACK
    private val cardBg get() = if (isLight) Color.WHITE else Color.parseColor("#12181F")
    private val surfaceBg get() = if (isLight) Color.parseColor("#E6EEF2") else Color.parseColor("#182028")
    private val borderCol get() = if (isLight) Color.parseColor("#CFD9DF") else Color.parseColor("#26353D")
    private val fg get() = if (isLight) Color.parseColor("#11191E") else Color.parseColor("#EDF4F7")
    private val muted get() = if (isLight) Color.parseColor("#5A6B75") else Color.parseColor("#8A99A4")
    private val accent get() = Color.parseColor(engine.kernel.theme.accentHex)
    private val accentText get() = if (isLight) Color.WHITE else Color.parseColor("#081416")
    private val accentSoft get() = Color.argb(38, Color.red(accent), Color.green(accent), Color.blue(accent))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine.ensureStarted(this)
        engine.addObserver(this)
        engine.kernel.onFocusAction = { cmd -> runOnUiThread { handleFocusCmd(cmd) } }

        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.setBackgroundColor(bg)

        rootFrame = FrameLayout(this).apply { setBackgroundColor(bg) }
        hudRing = HudRingView(this)
        rootFrame.addView(hudRing, FrameLayout.LayoutParams(-1, -1))
        mount = FrameLayout(this)
        rootFrame.addView(mount, FrameLayout.LayoutParams(-1, -1))

        toastBar = tv("", 8.5f, fg, medium = true).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = box(cardBg, accent, 14)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        rootFrame.addView(toastBar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(18) })
        setContentView(rootFrame)
        syncRing()

        tickRunnable = object : Runnable {
            override fun run() {
                syncRing()
                if (engine.kernel.activeView == "home") render()
                engine.publishTelemetry()
                handler.postDelayed(this, 15_000L)
            }
        }.also { handler.postDelayed(it, 15_000L) }

        if (savedInstanceState == null && engine.kernel.uptimeSec() < 4L) renderBoot() else render()
    }

    override fun onPause() {
        tickRunnable?.let { handler.removeCallbacks(it) }
        engine.persistVfs()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        tickRunnable?.let {
            handler.removeCallbacks(it)
            handler.postDelayed(it, 15_000L)
        }
    }

    override fun onDestroy() {
        tickRunnable?.let { handler.removeCallbacks(it) }
        handler.removeCallbacks(hideToast)
        focusTimer?.cancel()
        worker.shutdown()
        engine.persistVfs()
        engine.removeObserver(this)
        super.onDestroy()
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            activeScroll?.smoothScrollBy(0, (-event.getAxisValue(MotionEvent.AXIS_SCROLL) * dp(28)).toInt())
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == btPermReq) openView("phone")
    }

    override fun onKernelStateChanged() = runOnUiThread { syncRing() }
    override fun onKernelNavigate(viewId: String) = runOnUiThread { render() }
    override fun onKernelAlert(level: String, message: String) = runOnUiThread { toast(message) }
    override fun onKernelAod(enabled: Boolean) = runOnUiThread {
        window.attributes = window.attributes.apply {
            screenBrightness = if (enabled) 0.14f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        syncRing()
    }

    private fun syncRing() {
        val m = engine.hal.readMetrics()
        rootFrame.setBackgroundColor(bg)
        hudRing.accentColor = accent
        hudRing.batteryPct = m.batteryPct.coerceAtLeast(0)
        hudRing.ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        hudRing.aodDim = engine.kernel.aodEnabled
    }

    private fun toast(msg: String) {
        toastBar.text = msg.take(36)
        toastBar.setTextColor(fg)
        toastBar.background = box(cardBg, accent, 14)
        toastBar.visibility = View.VISIBLE
        handler.removeCallbacks(hideToast)
        handler.postDelayed(hideToast, 3000L)
    }

    private fun openView(view: String) {
        if (engine.kernel.locked && view != "lock" && view != "boot") engine.kernel.activeView = "lock"
        else {
            engine.kernel.activeView = view
            if (view == "terminal" || view == "shell") pendingTermScroll = true
            if (engine.kernel.getPackage(view) != null) engine.kernel.spawnProcess(view, "ui")
        }
        render()
        engine.publishTelemetry()
    }

    private fun render() {
        syncRing()
        when (val v = if (engine.kernel.locked && engine.kernel.activeView != "boot") "lock" else engine.kernel.activeView) {
            "boot" -> renderBoot()
            "lock" -> renderLock()
            "home" -> renderHome()
            "terminal", "shell" -> renderTerminal()
            "sysmon", "proc", "switcher" -> renderSysMon()
            "files" -> renderFiles()
            "trash" -> renderTrash()
            "gallery" -> renderGallery()
            "browser" -> renderBrowser()
            "editor" -> renderEditor(editorPath)
            "notes" -> renderNotes()
            "calc" -> renderCalc()
            "clock", "focus" -> renderClock()
            "netprobe" -> renderNetProbe()
            "vulnaudit" -> renderVulnAudit()
            "cryptolab" -> renderCryptoLab()
            "auditlog", "secops" -> renderAuditLog()
            "apkg" -> renderPackages()
            "phone" -> renderPhoneLink()
            "settings", "sys" -> renderSettings()
            else -> renderCustomScript(v)
        }
    }

    // ---- Modern UI helpers ----
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun safePad(): Int =
        if (resources.configuration.isScreenRound) (resources.displayMetrics.widthPixels * 0.13f).toInt().coerceAtLeast(dp(18))
        else dp(12)

    private fun box(fill: Int, stroke: Int = borderCol, radius: Int = 12) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
    }

    private fun tv(s: String, size: Float, color: Int = fg, medium: Boolean = false, mono: Boolean = false) =
        TextView(this).apply {
            text = s; textSize = size; setTextColor(color)
            typeface = when {
                mono && medium -> Typeface.create("monospace", Typeface.BOLD)
                mono -> Typeface.MONOSPACE
                medium -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
                else -> Typeface.create("sans-serif", Typeface.NORMAL)
            }
            includeFontPadding = false
        }

    private fun vcol() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun gap(p: LinearLayout, h: Int) = p.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))

    private fun page(title: String): LinearLayout {
        val pad = safePad()
        val scroll = ScrollView(this).apply {
            isFillViewport = true; isVerticalScrollBarEnabled = false
            setBackgroundColor(bg); setPadding(pad, dp(22), pad, dp(32))
        }
        activeScroll = scroll
        val col = vcol()
        val bar = hrow()
        bar.addView(tv("‹", 15f, accent, true).apply {
            setPadding(dp(2), 0, dp(6), 0); setOnClickListener { openView("home") }
        })
        bar.addView(tv(title, 10.5f, fg, true), LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(bar)
        gap(col, 6)
        scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
        mount.removeAllViews()
        mount.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        scroll.requestFocus()
        return col
    }

    private fun btn(p: LinearLayout, label: String, primary: Boolean = false, dangerBtn: Boolean = false, onClick: () -> Unit) {
        val fill = when { primary -> accent; else -> surfaceBg }
        val stroke = when { primary -> accent; dangerBtn -> danger; else -> borderCol }
        val tc = when { primary -> accentText; dangerBtn -> danger; else -> fg }
        val b = tv(label, 8.8f, tc, true).apply {
            gravity = Gravity.CENTER
            background = box(fill, stroke, 16)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setOnClickListener { engine.hal.vibrateHaptic("TICK"); onClick() }
        }
        p.addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
    }

    private fun cardText(p: LinearLayout, text: String, mono: Boolean = false) {
        p.addView(tv(text, if (mono) 7.4f else 8.2f, fg, mono = mono).apply {
            background = box(cardBg, borderCol, 12)
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setTextIsSelectable(true)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
    }

    private fun input(p: LinearLayout, hint: String, value: String = ""): EditText {
        val e = EditText(this).apply {
            this.hint = hint; setText(value)
            setHintTextColor(muted); setTextColor(fg)
            textSize = 8.8f; setSingleLine(true)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            background = box(cardBg, borderCol, 10)
            setPadding(dp(9), dp(6), dp(9), dp(6))
        }
        p.addView(e, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        return e
    }

    private fun gauge(p: LinearLayout, label: String, pct: Int, barCol: Int = accent) {
        val row = hrow()
        row.addView(tv(label, 7.5f, muted, true), LinearLayout.LayoutParams(dp(30), -2))
        val bar = WatchBarView(this).apply {
            percent = pct; barColor = barCol
            trackColor = if (isLight) Color.parseColor("#DDE3EC") else Color.parseColor("#2A2F3A")
        }
        row.addView(bar, LinearLayout.LayoutParams(0, dp(5), 1f))
        row.addView(tv(" $pct%", 7.5f, fg, true), LinearLayout.LayoutParams(-2, -2))
        p.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
    }

    private fun iconColorFor(category: String): Int = when (category) {
        "SECOPS" -> Color.parseColor("#4C3A63")
        "MEDIA" -> Color.parseColor("#2C4959")
        "NET" -> Color.parseColor("#2C4261")
        "APPS" -> Color.parseColor("#2E3543")
        else -> Color.parseColor("#253042")
    }

    // ---- Screens ----
    private fun renderBoot() {
        engine.kernel.activeView = "boot"
        activeScroll = null
        val col = vcol().apply { gravity = Gravity.CENTER; setBackgroundColor(bg); setPadding(safePad(), dp(16), safePad(), dp(16)) }
        col.addView(WatchIconView(this, "vulnaudit", accent, Color.WHITE), LinearLayout.LayoutParams(dp(34), dp(34)))
        gap(col, 8)
        col.addView(tv("AnishOS", 13f, fg, true))
        col.addView(tv("${AnishProtocol.OS_VERSION} · Starting", 8f, muted))
        mount.removeAllViews()
        mount.addView(col, FrameLayout.LayoutParams(-1, -1))
        handler.postDelayed({ if (engine.kernel.activeView == "boot") openView("home") }, 700L)
    }

    private fun renderLock() {
        activeScroll = null
        val col = vcol().apply { gravity = Gravity.CENTER; setBackgroundColor(bg); setPadding(safePad(), dp(14), safePad(), dp(14)) }
        col.addView(tv(if (engine.kernel.runLevel == RunLevel.LOCKDOWN) "Locked" else "Enter PIN", 10.5f, if (engine.kernel.runLevel == RunLevel.LOCKDOWN) danger else fg, true))
        col.addView(tv("•".repeat(pinBuffer.length).padEnd(4, '◦'), 14f, accent, true))
        gap(col, 6)
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "OK")).forEach { row ->
            val r = hrow()
            row.forEach { k ->
                val b = tv(k, 9.5f, if (k == "OK") accentText else fg, true).apply {
                    gravity = Gravity.CENTER
                    background = box(if (k == "OK") accent else surfaceBg, if (k == "OK") accent else borderCol, 16)
                    setPadding(0, dp(5), 0, dp(5))
                    setOnClickListener {
                        when (k) {
                            "C" -> pinBuffer = ""
                            "OK" -> {
                                val rem = engine.kernel.pinLockoutRemainingSec()
                                if (rem > 0L) {
                                    pinBuffer = ""; toast("Locked ${rem}s")
                                } else if (engine.kernel.unlockWithPin(pinBuffer)) {
                                    pinBuffer = ""; toast("Unlocked")
                                } else {
                                    val newRem = engine.kernel.pinLockoutRemainingSec()
                                    pinBuffer = ""
                                    toast(if (newRem > 0L) "Locked ${newRem}s" else "Wrong PIN")
                                }
                            }
                            else -> if (pinBuffer.length < 8) pinBuffer += k
                        }
                        render()
                    }
                }
                r.addView(b, LinearLayout.LayoutParams(dp(34), -2).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
            }
            col.addView(r)
        }
        mount.removeAllViews()
        mount.addView(col, FrameLayout.LayoutParams(-1, -1))
    }

    private fun renderHome() {
        val m = engine.hal.readMetrics()
        val ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        val hhmm = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
        val linked = getSharedPreferences(WearDataLayerService.PREFS, MODE_PRIVATE).getBoolean(WearDataLayerService.KEY_LINKED, false)
        val mission = engine.kernel.sovereign.getDailyMission()
        val col = page("ANISH_OS")

        val hero = vcol().apply {
            gravity = Gravity.CENTER
            background = box(cardBg, borderCol, 14)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val brandRow = hrow()
        brandRow.addView(tv("A", 10f, fg, true).apply {
            gravity = Gravity.CENTER; background = box(accentSoft, accent, 6)
        }, LinearLayout.LayoutParams(dp(19), dp(19)).apply { rightMargin = dp(5) })
        brandRow.addView(tv("Welcome, Anish.", 10.5f, accent, true))
        hero.addView(brandRow)
        gap(hero, 3)
        hero.addView(tv(hhmm, 24f, fg, true))
        hero.addView(tv("● Optimal  ·  ${if (linked) "Watch linked" else "Local"}", 7.2f, muted))
        gap(hero, 6)
        gauge(hero, "BAT", m.batteryPct.coerceAtLeast(0), accent)
        gauge(hero, "RAM", ramPct, if (ramPct > 85) danger else muted)
        col.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })

        val missionCard = vcol().apply {
            background = box(cardBg, accent, 12)
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setOnClickListener { openView("clock") }
        }
        missionCard.addView(tv("DAILY MISSION", 7f, accent, true))
        missionCard.addView(tv(if (mission.isEmpty()) "No mission defined yet." else mission, 8.2f, fg, true))
        col.addView(missionCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })

        val goals = engine.kernel.sovereign.getGoals()
        if (goals.isNotEmpty()) {
            val gCard = vcol().apply { background = box(cardBg, borderCol, 12); setPadding(dp(9), dp(7), dp(9), dp(7)) }
            gCard.addView(tv("ACTIVE GOALS", 7f, muted, true))
            gap(gCard, 3)
            goals.take(2).forEach { g ->
                gauge(gCard, g.title.take(5), g.progress, accent)
            }
            col.addView(gCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        }

        col.addView(tv("SOVEREIGN & SYSTEM", 7.2f, muted, true))
        gap(col, 4)
        engine.kernel.listPackages().forEach { pkg ->
            val r = hrow().apply {
                background = box(cardBg, borderCol, 12)
                setPadding(dp(7), dp(6), dp(8), dp(6))
                setOnClickListener { openView(pkg.id) }
            }
            r.addView(WatchIconView(this, pkg.id, if (isLight) Color.parseColor("#E3EAF0") else accentSoft, if (isLight) accent else accent), LinearLayout.LayoutParams(dp(22), dp(22)))
            val copy = vcol().apply { setPadding(dp(8), 0, 0, 0) }
            copy.addView(tv(pkg.name, 9f, fg, true))
            copy.addView(tv(pkg.category.lowercase().replaceFirstChar { it.uppercase() }, 6.9f, muted))
            r.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(tv("›", 12f, muted))
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }
        gap(col, 3)
        btn(col, "Phone Link", primary = true) { openView("phone") }
        btn(col, "Lock Watch", dangerBtn = true) { engine.kernel.lock("watch") }
        gap(col, 4)
        col.addView(tv("ID: 09-BX-BH", 6.8f, muted, mono = true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun scrollActiveToBottom() {
        val sv = activeScroll ?: return
        val child = sv.getChildAt(0) ?: return
        fun applyScroll() {
            val maxY = (child.bottom + sv.paddingBottom - sv.height).coerceAtLeast(0)
            sv.scrollTo(0, maxY)
        }
        if (sv.height == 0 || child.isLayoutRequested) {
            sv.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (sv.viewTreeObserver.isAlive) {
                        sv.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    }
                    sv.post { applyScroll() }
                }
            })
        } else {
            sv.post { applyScroll() }
        }
    }

    private fun formatWatchTerminalText(entries: List<String>): CharSequence {
        val ssb = SpannableStringBuilder()
        val errCol = Color.parseColor("#E06C4A")
        entries.flatMap { it.lines() }.forEachIndexed { idx, line ->
            if (idx > 0) ssb.append('\n')
            val start = ssb.length
            ssb.append(line)
            val low = line.lowercase()
            val col = when {
                line.startsWith("┌──(") || line.startsWith("└─$") || line.startsWith("$ ") -> accent
                low.contains("not found") || low.contains("error") || low.contains("denied") ||
                    low.contains("tampered") || low.contains("invalid") || low.startsWith("usage:") -> errCol
                low.contains("audit ok") || low.contains("-> wrote") -> accent
                else -> fg
            }
            ssb.setSpan(ForegroundColorSpan(col), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return ssb
    }

    private fun renderTerminal() {
        val col = page("Terminal")
        val termOut = tv("", 7.4f, fg, mono = true).apply {
            background = box(cardBg, borderCol, 12)
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setTextIsSelectable(true)
            setText(formatWatchTerminalText(shellLog.takeLast(16)), TextView.BufferType.SPANNABLE)
        }
        col.addView(termOut, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })

        val cmdIn = input(col, "cmd (help, neofetch, ls -l)").apply {
            imeOptions = EditorInfo.IME_ACTION_SEND
        }

        fun updateOut() {
            termOut.setText(formatWatchTerminalText(shellLog.takeLast(16)), TextView.BufferType.SPANNABLE)
        }

        fun exec(rawInput: String, clearField: Boolean = false) {
            val raw = rawInput.trim()
            if (raw.isBlank()) return
            if (termCmdHistory.lastOrNull() != raw) {
                termCmdHistory.add(raw)
                if (termCmdHistory.size > 40) termCmdHistory.removeAt(0)
            }
            termHistIdx = -1
            val out = engine.kernel.shellExecutor?.invoke(raw) ?: engine.shell.execute(raw)
            if (out == "__CLEAR__") shellLog.clear()
            else {
                shellLog.add("┌──(anish㉿watch)-[${engine.shell.shortCwd()}]\n└─$ $raw")
                if (out.isNotBlank()) shellLog.add(out.take(480))
            }
            while (shellLog.size > 40) shellLog.removeAt(0)
            updateOut()
            if (clearField) cmdIn.text.clear()
            scrollActiveToBottom()
        }

        cmdIn.setOnEditorActionListener { _, actionId, event ->
            val isSend = actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE
            val isEnter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (isSend || isEnter) {
                exec(cmdIn.text.toString(), clearField = true)
                true
            } else {
                false
            }
        }
        cmdIn.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN) {
                exec(cmdIn.text.toString(), clearField = true)
                true
            } else {
                false
            }
        }

        btn(col, "Run", primary = true) { exec(cmdIn.text.toString(), clearField = true) }

        val ctrl = hrow()
        fun miniBtn(label: String, onClick: () -> Unit): TextView = tv(label, 7.8f, fg, true).apply {
            gravity = Gravity.CENTER; background = box(surfaceBg, borderCol, 10)
            setPadding(dp(4), dp(5), dp(4), dp(5)); setOnClickListener { engine.hal.vibrateHaptic("TICK"); onClick() }
        }
        ctrl.addView(miniBtn("↑") {
            if (termCmdHistory.isNotEmpty()) {
                termHistIdx = if (termHistIdx == -1) termCmdHistory.lastIndex else (termHistIdx - 1).coerceAtLeast(0)
                val v = termCmdHistory[termHistIdx]
                cmdIn.setText(v); cmdIn.setSelection(v.length)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) })
        ctrl.addView(miniBtn("↓") {
            if (termHistIdx != -1) {
                termHistIdx += 1
                if (termHistIdx > termCmdHistory.lastIndex) { termHistIdx = -1; cmdIn.text.clear() }
                else { val v = termCmdHistory[termHistIdx]; cmdIn.setText(v); cmdIn.setSelection(v.length) }
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) })
        ctrl.addView(miniBtn("End") { scrollActiveToBottom() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) })
        ctrl.addView(miniBtn("Clr") {
            shellLog.clear(); updateOut(); activeScroll?.scrollTo(0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(ctrl, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })

        val qScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val qRow = hrow()
        listOf("help", "neofetch", "ps", "free", "ls -l", "tree", "df", "cal", "sec help", "clear").forEach { c ->
            val label = c.substringBefore(" ")
            val chip = tv(label, 7.6f, accent, true).apply {
                gravity = Gravity.CENTER; background = box(cardBg, borderCol, 12)
                setPadding(dp(8), dp(5), dp(8), dp(5)); setOnClickListener { exec(c) }
            }
            qRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        }
        qScroll.addView(qRow)
        col.addView(qScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })

        if (pendingTermScroll) {
            pendingTermScroll = false
            scrollActiveToBottom()
        }
    }

    private fun renderSysMon() {
        val m = engine.hal.readMetrics()
        val ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        val diskPct = (((m.storageTotalMb - m.storageFreeMb) * 100L) / m.storageTotalMb.coerceAtLeast(1L)).toInt().coerceIn(0, 100)
        val col = page("Monitor")
        val card = vcol().apply { background = box(cardBg, borderCol, 12); setPadding(dp(9), dp(8), dp(9), dp(8)) }
        gauge(card, "BAT", m.batteryPct.coerceAtLeast(0), accent)
        gauge(card, "RAM", ramPct, if (ramPct > 85) danger else accent)
        gauge(card, "DSK", diskPct, warn)
        card.addView(tv("${m.deviceModel} · API ${m.androidApi}", 7.3f, muted))
        col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        engine.kernel.listProcesses().forEach { p ->
            val r = hrow().apply { background = box(cardBg, borderCol, 10); setPadding(dp(8), dp(5), dp(8), dp(5)) }
            r.addView(tv("${p.name} · ${p.ramMb} MB", 8f, fg), LinearLayout.LayoutParams(0, -2, 1f))
            if (p.protected) r.addView(tv("Core", 7f, muted))
            else r.addView(tv("Stop", 7.4f, danger, true).apply { setOnClickListener { engine.kernel.killProcess(p.pid, "sysmon"); render() } })
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }
    }

    private fun renderFiles() {
        val col = page("Files")
        cardText(col, fmDir, mono = true)
        if (fmDir != "/") btn(col, "Up to parent") { fmDir = engine.kernel.vfs.normalize("$fmDir/.."); render() }
        val newIn = input(col, "New file name")
        btn(col, "Create file", primary = true) {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) {
                val target = engine.kernel.vfs.normalize("$fmDir/$n")
                engine.kernel.vfs.write(target, ""); engine.persistVfs(); editorPath = target; openView("editor")
            }
        }
        engine.kernel.vfs.ls(fmDir).forEach { entry ->
            val full = engine.kernel.vfs.normalize(if (fmDir == "/") "/$entry" else "$fmDir/$entry")
            val r = hrow().apply { background = box(cardBg, borderCol, 10); setPadding(dp(8), dp(6), dp(8), dp(6)) }
            r.addView(tv(entry, 8.2f, if (entry.endsWith("/")) accent else fg, entry.endsWith("/")).apply {
                setOnClickListener {
                    if (entry.endsWith("/")) { fmDir = full; render() } else { editorPath = full; openView("editor") }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!entry.endsWith("/")) {
                r.addView(tv("Trash", 7.2f, danger, true).apply {
                    setOnClickListener {
                        engine.kernel.vfs.trash(full).onSuccess { toast("Moved to Trash"); engine.persistVfs() }.onFailure { toast(it.message ?: "Read-only") }
                        render()
                    }
                })
            }
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
        }
    }

    private fun renderTrash() {
        val items = engine.kernel.vfs.listTrash()
        val col = page("Trash (${items.size})")
        if (items.isEmpty()) cardText(col, "Recycle bin is empty.")
        else {
            items.forEach { entry ->
                cardText(col, "${entry.originalPath}\n${entry.sizeBytes} bytes")
                val r = hrow()
                r.addView(tv("Restore", 7.8f, accent, true).apply {
                    gravity = Gravity.CENTER; background = box(surfaceBg, accent, 12); setPadding(dp(6), dp(5), dp(6), dp(5))
                    setOnClickListener { engine.kernel.vfs.restoreFromTrash(entry.id); engine.persistVfs(); render() }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) })
                r.addView(tv("Delete", 7.8f, danger, true).apply {
                    gravity = Gravity.CENTER; background = box(surfaceBg, danger, 12); setPadding(dp(6), dp(5), dp(6), dp(5))
                    setOnClickListener { engine.kernel.vfs.deleteTrashItem(entry.id); engine.persistVfs(); render() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            }
            btn(col, "Empty Trash", dangerBtn = true) { engine.kernel.vfs.emptyTrash(); engine.persistVfs(); render() }
        }
    }

    private fun renderGallery() {
        val col = page("Gallery")
        val picDir = File(filesDir, "pictures").apply { mkdirs() }
        val files = picDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (files.isEmpty()) {
            val bmp = Bitmap.createBitmap(180, 110, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.parseColor("#181B22"))
            val p = Paint().apply { color = accent; textSize = 18f; isAntiAlias = true; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
            c.drawText("AnishOS", 16f, 44f, p)
            p.color = fg; p.textSize = 11f
            c.drawText("No photos yet", 16f, 70f, p)
            col.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        } else {
            files.take(6).forEach { f ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, opts)
                val maxDim = maxOf(opts.outWidth, opts.outHeight)
                val sample = if (maxDim > 360) (maxDim / 360).coerceAtLeast(1) else 1
                BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.let { bmp ->
                    col.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
                    cardText(col, "${f.name} · ${opts.outWidth}×${opts.outHeight}")
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun renderBrowser() {
        val col = page("Browser")
        val urlIn = input(col, "https://...", "https://anishkushwaha.co.in")
        val web = WebView(this).apply {
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                    return scheme != "https" && scheme != "http"
                }
            }
            setBackgroundColor(cardBg)
        }
        btn(col, "Open", primary = true) {
            val raw = urlIn.text.toString().trim()
            if (raw.isNotEmpty()) {
                val safeUrl = if (raw.startsWith("https://") || raw.startsWith("http://")) raw else "https://$raw"
                web.loadUrl(safeUrl)
            }
        }
        col.addView(web, LinearLayout.LayoutParams(-1, dp(160)).apply { bottomMargin = dp(6) })
        runCatching { web.loadUrl("https://anishkushwaha.co.in") }
    }

    private fun renderEditor(path: String) {
        val col = page(path.substringAfterLast('/'))
        val edit = EditText(this).apply {
            setText(engine.kernel.vfs.read(path).getOrElse { "" })
            setTextColor(fg); textSize = 8f; typeface = Typeface.MONOSPACE; minLines = 5; gravity = Gravity.TOP
            background = box(cardBg, borderCol, 10); setPadding(dp(8), dp(7), dp(8), dp(7))
        }
        col.addView(edit, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        btn(col, "Save", primary = true) {
            engine.kernel.vfs.write(path, edit.text.toString()).onSuccess { engine.persistVfs(); toast("Saved") }.onFailure { toast(it.message ?: "Read-only") }
        }
        if (path.endsWith(".sh")) btn(col, "Run Script") { shellLog.add(engine.shell.execute("sh $path").take(360)); openView("terminal") }
        btn(col, "Back to Files") { openView("files") }
    }

    private fun renderNotes() {
        val col = page("Notes")
        val noteIn = input(col, "Note title")
        btn(col, "New Note", primary = true) {
            val n = noteIn.text.toString().trim().ifEmpty { "note_${System.currentTimeMillis() % 999}" }
            editorPath = "/home/anish/Notes/${n.removeSuffix(".md")}.md"
            engine.kernel.vfs.write(editorPath, "# $n\n"); engine.persistVfs(); openView("editor")
        }
        engine.kernel.vfs.ls("/home/anish/Notes").forEach { f ->
            btn(col, f) { editorPath = "/home/anish/Notes/$f"; openView("editor") }
        }
    }

    private fun renderCalc() {
        val col = page("Calculator")
        val exprIn = input(col, "e.g. 0xFF * 4", calcExpr)
        btn(col, "Calculate", primary = true) {
            calcExpr = exprIn.text.toString()
            calcOut = CalcEngine.evaluate(calcExpr).fold({ CalcEngine.formatProgrammer(it) }, { "Error: ${it.message}" })
            render()
        }
        cardText(col, calcOut, mono = true)
    }

    private fun renderClock() {
        val col = page("Clock")
        val hhmm = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        cardText(col, "$hhmm\nTimer: ${fmtFocus()}")
        btn(col, if (engine.kernel.focusRunning) "Pause" else "Start 25m", primary = true) {
            handleFocusCmd(if (engine.kernel.focusRunning) "PAUSE" else "START:25")
        }
        btn(col, "Reset") { handleFocusCmd("RESET") }
    }

    private fun handleFocusCmd(cmd: String) {
        when {
            cmd.startsWith("START:") -> {
                cmd.removePrefix("START:").toLongOrNull()?.takeIf { it > 0 }?.let { engine.kernel.focusRemainingSec = it * 60L }
                if (!engine.kernel.focusRunning) {
                    engine.kernel.focusRunning = true; focusTimer?.cancel()
                    focusTimer = object : CountDownTimer(engine.kernel.focusRemainingSec * 1000L, 1000L) {
                        override fun onTick(ms: Long) { engine.kernel.focusRemainingSec = (ms / 1000L).coerceAtLeast(0L); if (engine.kernel.activeView == "clock") render() }
                        override fun onFinish() { engine.kernel.focusRunning = false; engine.kernel.focusRemainingSec = 0L; engine.hal.vibrateHaptic("ALERT"); toast("Timer done"); render() }
                    }.start()
                }
            }
            cmd == "PAUSE" -> { focusTimer?.cancel(); engine.kernel.focusRunning = false }
            cmd == "RESET" -> { focusTimer?.cancel(); engine.kernel.focusRunning = false; engine.kernel.focusRemainingSec = 25 * 60L }
        }
        if (engine.kernel.activeView == "clock") render()
    }

    private fun fmtFocus() = "%02d:%02d".format(Locale.ROOT, engine.kernel.focusRemainingSec / 60, engine.kernel.focusRemainingSec % 60)

    private fun renderNetProbe() {
        val col = page("NetProbe")
        val hostIn = input(col, "Host or IP", "anishkushwaha.co.in")
        val portIn = input(col, "common | 22,80,443", "common")
        btn(col, "Run Probe", primary = true) {
            netOut = "Probing…"; render()
            worker.execute {
                val res = NetProbeEngine.probeHost(hostIn.text.toString(), portIn.text.toString())
                engine.kernel.audit.record("netprobe", "probe", hostIn.text.toString())
                runOnUiThread { netOut = res; if (engine.kernel.activeView == "netprobe") render() }
            }
        }
        cardText(col, netOut, mono = true)
    }

    private fun renderVulnAudit() {
        val col = page("VulnAudit")
        val targetIn = input(col, "URL or host", "anishkushwaha.co.in")
        btn(col, "Device Posture", primary = true) {
            val vr = engine.kernel.audit.verify()
            val dbg = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            vulnOut = VulnAuditEngine.auditLocalHost(
                LocalPostureInput(Build.VERSION.SDK_INT, Build.VERSION.SECURITY_PATCH, dbg, engine.kernel.locked, engine.hasPairingSecret(), vr.valid, vr.entries, engine.hal.readMetrics().localIp)
            )
            render()
        }
        btn(col, "Audit Target") {
            vulnOut = "Scanning…"; render()
            worker.execute {
                val res = VulnAuditEngine.auditRemote(targetIn.text.toString())
                engine.kernel.audit.record("vulnaudit", "audit", targetIn.text.toString())
                runOnUiThread { vulnOut = res; if (engine.kernel.activeView == "vulnaudit") render() }
            }
        }
        cardText(col, vulnOut, mono = true)
    }

    private fun renderCryptoLab() {
        val col = page("CryptoLab")
        val inTxt = input(col, "Text, JWT, Hex or Base32")
        fun runOp(op: (String) -> String) {
            cryptoOut = runCatching { op(inTxt.text.toString()) }.getOrElse { "Error: ${it.message}" }
            render()
        }
        btn(col, "SHA-256", primary = true) { runOp { CryptoToolkit.hash("sha256", it) } }
        btn(col, "Gen 20-char Password") {
            val pw = CryptoToolkit.generatePassword(20, symbols = true)
            cryptoOut = "$pw\n${CryptoToolkit.estimateEntropy(pw)}"
            render()
        }
        btn(col, "TOTP 2FA") { runOp { val (c, r) = CryptoToolkit.generateTotp(it); "TOTP: $c (${r}s)" } }
        btn(col, "Base64 Enc") { runOp { CryptoToolkit.b64Encode(it) } }
        btn(col, "Base64 Dec") { runOp { CryptoToolkit.b64Decode(it) } }
        btn(col, "ROT13") { runOp { CryptoToolkit.rot13(it) } }
        btn(col, "Hex Enc") { runOp { CryptoToolkit.hexEncode(it) } }
        btn(col, "JWT Inspect") { runOp { CryptoToolkit.inspectJwt(it) } }
        btn(col, "Entropy") { runOp { CryptoToolkit.estimateEntropy(it) } }
        cardText(col, cryptoOut, mono = true)
    }

    private fun renderAuditLog() {
        val col = page("Audit & Playbooks")
        val vr = engine.kernel.audit.verify()
        cardText(col, "${if (vr.valid) "Integrity OK" else "Tampered"} · ${vr.entries} entries\nHead: ${vr.headHash}\n\n${engine.kernel.audit.recent(6).joinToString("\n")}", mono = true)
        btn(col, "Verify Chain", primary = true) { toast(if (engine.kernel.audit.verify().valid) "Verified" else "Tampered!") }
        gap(col, 4)
        col.addView(tv("Offline Playbooks", 8.5f, accent, true))
        gap(col, 3)
        val pScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val pRow = hrow()
        SecurityReference.TOPICS.forEach { t ->
            val chip = tv(t.uppercase(), 7.4f, if (activePlaybook == t) accentText else fg, true).apply {
                background = box(if (activePlaybook == t) accent else cardBg, if (activePlaybook == t) accent else borderCol, 10)
                setPadding(dp(7), dp(4), dp(7), dp(4))
                setOnClickListener { activePlaybook = t; render() }
            }
            pRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        }
        pScroll.addView(pRow)
        col.addView(pScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        cardText(col, SecurityReference.lookup(activePlaybook), mono = true)
    }

    private fun renderPackages() {
        val col = page("Packages")
        engine.kernel.listPackages().forEach { p -> cardText(col, "${p.name} v${p.version}\n${p.description}") }
    }

    private fun renderPhoneLink() {
        val col = page("Phone Link")
        val prefs = getSharedPreferences(WearDataLayerService.PREFS, MODE_PRIVATE)
        val linked = prefs.getBoolean(WearDataLayerService.KEY_LINKED, false)
        val btOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) false else runCatching { (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true }.getOrDefault(false)
        cardText(col, "Status: ${if (linked) "Paired" else "Not paired"}\nEncryption: ${if (engine.hasPairingSecret()) "HMAC Active" else "Pending"}\nBluetooth: ${if (btOk) "On" else "Check"}")
        btn(col, if (linked) "Sync Now" else "Request Pair", primary = true) {
            if (linked) { engine.publishTelemetry(); toast("Synced") }
            else Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) toast("No phone found")
                else nodes.forEach { n ->
                    Wearable.getMessageClient(this).sendMessage(n.id, WearDataLayerService.REQUEST_PATH, byteArrayOf())
                    toast("Confirm on phone")
                }
            }
        }
        if (linked) btn(col, "Unpair", dangerBtn = true) {
            prefs.getString(WearDataLayerService.KEY_LINKED_NODE, null)?.let {
                Wearable.getMessageClient(this).sendMessage(it, WearDataLayerService.LINK_REVOKED_PATH, byteArrayOf())
            }
            prefs.edit().remove(WearDataLayerService.KEY_LINKED_NODE).putBoolean(WearDataLayerService.KEY_LINKED, false).apply()
            engine.clearPairingSecret(); render()
        }
        btn(col, "Bluetooth Settings") { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }

    private fun renderSettings() {
        val col = page("Settings")
        cardText(col, "ANISH_OS v${AnishProtocol.OS_VERSION}\nRunLevel: ${engine.kernel.runLevel.label}")
        val pinIn = input(col, "New PIN (4-8 digits)")
        btn(col, "Update PIN", primary = true) {
            engine.kernel.changePin(pinIn.text.toString().trim())
                .onSuccess { engine.persistVfs(); toast("PIN saved") }
                .onFailure { toast(it.message ?: "Error") }
        }
        listOf(RunLevel.NORMAL, RunLevel.FOCUS, RunLevel.STEALTH).forEach { rl ->
            btn(col, "Mode: ${rl.label}", primary = engine.kernel.runLevel == rl) {
                engine.kernel.setRunLevel(rl, "watch"); render()
            }
        }
        btn(col, "Always-On Dim: ${if (engine.kernel.aodEnabled) "On" else "Off"}") {
            engine.kernel.setAod(!engine.kernel.aodEnabled, "watch"); render()
        }
        OsTheme.entries.forEach { th ->
            btn(col, "Theme: ${th.displayName}", primary = engine.kernel.theme == th) {
                engine.kernel.setTheme(th, "watch"); render()
            }
        }
        btn(col, "Restart OS") { engine.kernel.boot(engine.kernel.vfs.exportPersistableSnapshot()); renderBoot() }
        btn(col, "Lockdown", dangerBtn = true) { engine.kernel.setRunLevel(RunLevel.LOCKDOWN, "watch") }
    }

    private fun renderCustomScript(id: String) {
        val pkg = engine.kernel.getPackage(id)
        val col = page(pkg?.name ?: id)
        cardText(col, if (pkg?.entryType == "SCRIPT" && pkg.scriptBody.isNotBlank()) engine.shell.execute(pkg.scriptBody) else pkg?.description ?: "Running.", mono = true)
    }

}
