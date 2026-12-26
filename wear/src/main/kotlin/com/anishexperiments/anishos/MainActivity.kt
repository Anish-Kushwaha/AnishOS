package com.anishexperiments.anishos

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RunLevel
import com.anishexperiments.anishos.secops.CryptoToolkit
import com.google.android.gms.wearable.Wearable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AnishOS v1.0 Watch Guest OS Window Manager & Shell.
 * Round-screen safe layout, orbital Canvas HUD ring, rotary bezel/crown support,
 * real bootloader, PIN vault gate, PID task switcher, AnishFS, AnishShell, and SecOps.
 */
class MainActivity : Activity(), WatchOsEngine.UiObserver {
    private val black = Color.BLACK
    private val surface = Color.rgb(7, 13, 21)
    private val surfaceAlt = Color.rgb(12, 22, 36)
    private val white = Color.rgb(239, 248, 255)
    private val muted = Color.rgb(130, 158, 180)
    private val green = Color.rgb(34, 229, 139)
    private val red = Color.rgb(239, 68, 68)
    private val amber = Color.rgb(245, 158, 11)

    private val handler = Handler(Looper.getMainLooper())
    private val bluetoothPermissionRequest = 41
    private var focusTimer: CountDownTimer? = null
    private var clockRunnable: Runnable? = null
    private var pinBuffer = ""
    private var currentDir = "/"
    private var activeScroll: ScrollView? = null
    private var shellTranscript = ArrayList<String>().apply {
        add("AnishShell v${AnishProtocol.OS_VERSION} (${AnishProtocol.OS_CODENAME})")
        add("Tap chips or enter command. Try: help")
    }

    private lateinit var frame: FrameLayout
    private lateinit var hudRing: HudRingView
    private lateinit var contentMount: FrameLayout
    private lateinit var toastOverlay: LinearLayout
    private lateinit var toastTag: TextView
    private lateinit var toastMsg: TextView
    private val hideToastRunnable = Runnable { toastOverlay.visibility = View.GONE }

    private val engine get() = WatchOsEngine
    private val accent get() = Color.parseColor(engine.kernel.theme.accentHex)
    private val glow get() = Color.parseColor(engine.kernel.theme.glowHex)
    private val borderColor get() = Color.argb(110, Color.red(accent), Color.green(accent), Color.blue(accent))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine.ensureStarted(this)
        engine.addObserver(this)
        engine.kernel.onFocusAction = { action -> runOnUiThread { handleFocusAction(action) } }

        window.statusBarColor = black
        window.navigationBarColor = black
        window.decorView.setBackgroundColor(black)

        frame = FrameLayout(this).apply { setBackgroundColor(black) }
        hudRing = HudRingView(this)
        frame.addView(hudRing, FrameLayout.LayoutParams(-1, -1))
        contentMount = FrameLayout(this)
        frame.addView(contentMount, FrameLayout.LayoutParams(-1, -1))

        toastOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = pill(Color.argb(240, 8, 16, 28), accent, 16)
        }
        toastTag = tv("OPS", 8f, glow, bold = true, mono = true)
        toastMsg = tv("", 9f, white, bold = false).apply { gravity = Gravity.CENTER }
        toastOverlay.addView(toastTag)
        toastOverlay.addView(toastMsg)
        frame.addView(
            toastOverlay,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(20)
            }
        )

        setContentView(frame)
        syncHudRing()

        // Start clock + telemetry pulse
        clockRunnable = object : Runnable {
            override fun run() {
                syncHudRing()
                if (engine.kernel.activeView == "home") renderCurrentView()
                engine.publishTelemetry()
                handler.postDelayed(this, 15_000L)
            }
        }.also { handler.postDelayed(it, 15_000L) }

        if (savedInstanceState == null && engine.kernel.uptimeSec() < 4L) {
            showBootSequence()
        } else {
            renderCurrentView()
        }
    }

    override fun onDestroy() {
        clockRunnable?.let { handler.removeCallbacks(it) }
        handler.removeCallbacks(hideToastRunnable)
        focusTimer?.cancel()
        engine.removeObserver(this)
        super.onDestroy()
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL &&
            event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)
        ) {
            val delta = -event.getAxisValue(MotionEvent.AXIS_SCROLL) * dp(28)
            activeScroll?.smoothScrollBy(0, delta.toInt())
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == bluetoothPermissionRequest) navigate("phone")
    }

    // ---- WatchOsEngine.UiObserver ----
    override fun onKernelStateChanged() = runOnUiThread { syncHudRing() }
    override fun onKernelNavigate(viewId: String) = runOnUiThread { renderCurrentView() }
    override fun onKernelAlert(level: String, message: String) = runOnUiThread { showToast(level, message) }
    override fun onKernelAod(enabled: Boolean) = runOnUiThread {
        val attrs = window.attributes
        attrs.screenBrightness = if (enabled) 0.12f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = attrs
        syncHudRing()
    }

    private fun syncHudRing() {
        val m = engine.hal.readMetrics()
        hudRing.accentColor = accent
        hudRing.batteryPct = m.batteryPct.coerceAtLeast(0)
        hudRing.ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        hudRing.focusPct = if (engine.kernel.focusRunning || engine.kernel.focusRemainingSec < 25 * 60L) {
            (((25 * 60L - engine.kernel.focusRemainingSec) * 100L) / (25 * 60L)).toInt().coerceIn(0, 100)
        } else 0
        hudRing.aodDim = engine.kernel.aodEnabled
    }

    private fun showToast(level: String, message: String) {
        val color = when (level.uppercase()) {
            "CRITICAL" -> red
            "SEC" -> amber
            else -> accent
        }
        toastOverlay.background = pill(Color.argb(242, 8, 16, 28), color, 16)
        toastTag.text = level.uppercase()
        toastTag.setTextColor(color)
        toastMsg.text = message.take(44)
        toastOverlay.visibility = View.VISIBLE
        handler.removeCallbacks(hideToastRunnable)
        handler.postDelayed(hideToastRunnable, 3400L)
    }

    private fun navigate(view: String) {
        if (engine.kernel.locked && view != "lock" && view != "boot") {
            engine.kernel.activeView = "lock"
        } else {
            engine.kernel.activeView = view
            if (engine.kernel.getPackage(view) != null) engine.kernel.spawnProcess(view, "ui")
        }
        renderCurrentView()
        engine.publishTelemetry()
    }

    private fun renderCurrentView() {
        syncHudRing()
        when (val v = if (engine.kernel.locked && engine.kernel.activeView != "boot") "lock" else engine.kernel.activeView) {
            "boot" -> showBootSequence()
            "lock" -> showLockScreen()
            "home" -> showHome()
            "shade" -> showQuickShade()
            "launcher" -> showLauncher()
            "switcher" -> showProcessSwitcher()
            "shell" -> showShell()
            "files" -> showFiles()
            "proc" -> showProcessSwitcher()
            "secops" -> showSecOps()
            "focus" -> showFocus()
            "health" -> showHealth()
            "jarvis" -> showJarvis()
            "phone" -> showPhoneLink()
            "sys" -> showSystemConfig()
            else -> showScriptOrCustomApp(v)
        }
    }

    // ---- Layout helpers with round-display safe insets ----
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun roundPad(): Int {
        val w = resources.displayMetrics.widthPixels
        return if (resources.configuration.isScreenRound) (w * 0.14f).toInt().coerceAtLeast(dp(20)) else dp(14)
    }

    private fun pill(fill: Int, stroke: Int = Color.TRANSPARENT, radius: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun tv(value: String, size: Float, color: Int = white, bold: Boolean = false, mono: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = when {
                mono && bold -> Typeface.create("monospace", Typeface.BOLD)
                mono -> Typeface.MONOSPACE
                bold -> Typeface.create("sans-serif-black", Typeface.BOLD)
                else -> Typeface.create("sans-serif", Typeface.NORMAL)
            }
            includeFontPadding = false
        }

    private fun vcol(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    private fun gap(parent: LinearLayout, h: Int) = parent.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))

    private fun mountScrollPage(title: String, kicker: String? = null): LinearLayout {
        val pad = roundPad()
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(pad, dp(22), pad, dp(32))
        }
        activeScroll = scroll
        val col = vcol().apply { gravity = Gravity.CENTER_HORIZONTAL }
        kicker?.let {
            col.addView(tv(it.uppercase(Locale.ROOT), 7.5f, muted, true, true).apply { gravity = Gravity.CENTER })
            gap(col, 2)
        }
        col.addView(tv(title.uppercase(Locale.ROOT), 12.5f, glow, true, true).apply { gravity = Gravity.CENTER })
        gap(col, 8)
        scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
        contentMount.removeAllViews()
        contentMount.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        scroll.requestFocus()
        return col
    }

    private fun btnPrimary(parent: LinearLayout, label: String, onClick: () -> Unit) {
        val b = tv(label.uppercase(Locale.ROOT), 9f, black, true, true).apply {
            gravity = Gravity.CENTER
            background = pill(accent, accent, 20)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { engine.hal.vibrateHaptic("TICK"); onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(4) })
    }

    private fun btnGhost(parent: LinearLayout, label: String, stroke: Int = borderColor, textCol: Int = white, onClick: () -> Unit) {
        val b = tv(label.uppercase(Locale.ROOT), 8.5f, textCol, true, true).apply {
            gravity = Gravity.CENTER
            background = pill(surfaceAlt, stroke, 18)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setOnClickListener { engine.hal.vibrateHaptic("TICK"); onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3); bottomMargin = dp(3) })
    }

    private fun chip(label: String, bg: Int = surfaceAlt, fg: Int = glow, onClick: () -> Unit): TextView =
        tv(label, 8f, fg, true, true).apply {
            gravity = Gravity.CENTER
            background = pill(bg, borderColor, 14)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            setOnClickListener { engine.hal.vibrateHaptic("TICK"); onClick() }
        }

    private fun panel(parent: LinearLayout, header: String, body: String) {
        val card = vcol().apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = pill(surface, borderColor, 14)
        }
        card.addView(tv(header, 8f, glow, true, true))
        gap(card, 3)
        card.addView(tv(body, 8.5f, white, mono = true))
        parent.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }

    // ---- OS Screens ----
    private fun showBootSequence() {
        engine.kernel.activeView = "boot"
        val pad = roundPad()
        activeScroll = null
        val wrap = vcol().apply {
            gravity = Gravity.CENTER
            setPadding(pad, dp(18), pad, dp(18))
        }
        wrap.addView(tv("⚚ ANISH OS ⚚", 14f, glow, true, true).apply { gravity = Gravity.CENTER })
        wrap.addView(tv("${AnishProtocol.OS_CODENAME} · v${AnishProtocol.OS_VERSION}", 8f, muted, true, true).apply { gravity = Gravity.CENTER })
        gap(wrap, 10)
        val logView = tv("", 7.2f, white, mono = true).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        wrap.addView(logView, LinearLayout.LayoutParams(-1, -2))
        contentMount.removeAllViews()
        contentMount.addView(wrap, FrameLayout.LayoutParams(-1, -1))

        val lines = engine.kernel.bootLogs.toList()
        var idx = 0
        val step = object : Runnable {
            override fun run() {
                if (engine.kernel.activeView != "boot") return
                if (idx < lines.size) {
                    logView.text = lines.take(idx + 1).joinToString("\n")
                    idx++
                    handler.postDelayed(this, 240L)
                } else {
                    handler.postDelayed({ navigate("home") }, 420L)
                }
            }
        }
        handler.post(step)
    }

    private fun showLockScreen() {
        activeScroll = null
        val pad = roundPad()
        val wrap = vcol().apply {
            gravity = Gravity.CENTER
            setPadding(pad, dp(14), pad, dp(14))
        }
        val isLockdown = engine.kernel.runLevel == RunLevel.LOCKDOWN
        wrap.addView(tv(if (isLockdown) "LOCKDOWN" else "VAULT LOCKED", 11f, if (isLockdown) red else glow, true, true))
        wrap.addView(tv("ENTER PIN", 7.5f, muted, true, true))
        gap(wrap, 4)
        val dots = tv("•".repeat(pinBuffer.length).padEnd(4, '◦'), 14f, accent, true, true).apply {
            letterSpacing = 0.25f
        }
        wrap.addView(dots)
        gap(wrap, 6)
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "OK"))
        rows.forEach { keys ->
            val r = hrow()
            keys.forEach { k ->
                val b = tv(k, 9.5f, if (k == "OK") black else white, true, true).apply {
                    gravity = Gravity.CENTER
                    background = pill(if (k == "OK") accent else surfaceAlt, borderColor, 16)
                    setPadding(0, dp(6), 0, dp(6))
                    setOnClickListener {
                        when (k) {
                            "C" -> pinBuffer = ""
                            "OK" -> {
                                if (engine.kernel.unlockWithPin(pinBuffer)) {
                                    pinBuffer = ""
                                    showToast("SEC", "Vault unlocked")
                                } else {
                                    pinBuffer = ""
                                    showToast("SEC", "Invalid PIN")
                                }
                            }
                            else -> if (pinBuffer.length < 4) pinBuffer += k
                        }
                        renderCurrentView()
                    }
                }
                r.addView(b, LinearLayout.LayoutParams(dp(38), -2).apply { setMargins(dp(3), dp(2), dp(3), dp(2)) })
            }
            wrap.addView(r)
        }
        contentMount.removeAllViews()
        contentMount.addView(wrap, FrameLayout.LayoutParams(-1, -1))
    }

    private fun showHome() {
        activeScroll = null
        val m = engine.hal.readMetrics()
        val pad = roundPad()
        val wrap = vcol().apply {
            gravity = Gravity.CENTER
            setPadding(pad, dp(16), pad, dp(14))
        }
        val hhmm = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
        val dateStr = SimpleDateFormat("EEE · dd MMM", Locale.ROOT).format(Date()).uppercase(Locale.ROOT)
        val linked = getSharedPreferences(WearDataLayerService.PREFS, MODE_PRIVATE)
            .getBoolean(WearDataLayerService.KEY_LINKED, false)

        wrap.addView(tv("⚚A⚚ ANISHOS", 9f, glow, true, true))
        gap(wrap, 2)
        wrap.addView(tv(dateStr, 7.5f, muted, true, true))
        wrap.addView(tv(hhmm, 34f, white, true, true))
        wrap.addView(
            tv(
                "${engine.kernel.runLevel.label} · ${if (linked) "LINK" else "LOCAL"} · ${m.batteryPct}%",
                7.5f,
                if (engine.kernel.runLevel == RunLevel.FOCUS) amber else glow,
                true,
                true
            )
        )
        gap(wrap, 3)
        wrap.addView(tv("PID ${engine.kernel.listProcesses().size} · ${engine.kernel.totalRamUsedMb()}M · ${m.kernelRelease.take(10)}", 6.8f, muted, mono = true))
        gap(wrap, 8)

        val navRow1 = hrow()
        navRow1.addView(chip("APPS", accent, black) { navigate("launcher") }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        navRow1.addView(chip("SHELL") { navigate("shell") }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        navRow1.addView(chip("SHADE") { navigate("shade") })
        wrap.addView(navRow1)
        gap(wrap, 4)
        val navRow2 = hrow()
        navRow2.addView(chip("SEC") { navigate("secops") }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        navRow2.addView(chip("PIDs") { navigate("switcher") }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        navRow2.addView(chip(if (engine.kernel.focusRunning) fmtFocus() else "FOCUS") { navigate("focus") })
        wrap.addView(navRow2)

        contentMount.removeAllViews()
        contentMount.addView(wrap, FrameLayout.LayoutParams(-1, -1))
    }

    private fun showQuickShade() {
        val col = mountScrollPage("Quick Shade", "SYSTEM CONTROL")
        val row1 = hrow()
        row1.addView(chip(if (engine.kernel.aodEnabled) "AOD: ON" else "AOD: OFF") {
            engine.kernel.setAod(!engine.kernel.aodEnabled, "watch")
            renderCurrentView()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        row1.addView(chip("LOCK") { engine.kernel.lock("watch") }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(row1, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })

        val row2 = hrow()
        row2.addView(chip("FOCUS") {
            engine.kernel.setRunLevel(RunLevel.FOCUS, "watch")
            renderCurrentView()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        row2.addView(chip("STEALTH") {
            engine.kernel.setRunLevel(RunLevel.STEALTH, "watch")
            engine.kernel.setTheme(OsTheme.STEALTH_RED, "watch")
            renderCurrentView()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(row2, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })

        btnGhost(col, "Phone Link") { navigate("phone") }
        btnGhost(col, "Reboot OS") {
            engine.kernel.boot(engine.kernel.vfs.exportPersistableSnapshot())
            showBootSequence()
        }
        btnGhost(col, "PANIC LOCKDOWN", red, red) { engine.kernel.setRunLevel(RunLevel.LOCKDOWN, "watch") }
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showLauncher() {
        val col = mountScrollPage("Apps (${engine.kernel.listPackages().size})", "USERSPACE .AAPP")
        engine.kernel.listPackages().forEach { pkg ->
            val card = hrow().apply {
                setPadding(dp(8), dp(7), dp(8), dp(7))
                background = pill(surface, borderColor, 14)
                setOnClickListener { navigate(pkg.id) }
            }
            val icon = tv(pkg.iconGlyph, 9f, glow, true, true).apply {
                gravity = Gravity.CENTER
                background = pill(surfaceAlt, borderColor, 12)
            }
            card.addView(icon, LinearLayout.LayoutParams(dp(28), dp(28)))
            val copy = vcol().apply { setPadding(dp(8), 0, 0, 0) }
            copy.addView(tv("${pkg.name} v${pkg.version}", 9f, white, true))
            copy.addView(tv(if (pkg.entryType == "SCRIPT") "OTA Script" else pkg.category, 7f, muted, mono = true))
            card.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(tv("›", 14f, accent, true))
            col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        }
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showProcessSwitcher() {
        val col = mountScrollPage("Processes (${engine.kernel.listProcesses().size})", "ANISHSCHEDULER")
        engine.kernel.listProcesses().forEach { p ->
            val row = hrow().apply {
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = pill(surface, borderColor, 12)
            }
            val info = vcol()
            info.addView(tv("${p.pid} · ${p.name}", 8.5f, white, true, true))
            info.addView(tv("${p.state} · ${p.ramMb} MB", 7f, if (p.protected) glow else green, mono = true))
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            if (p.protected) {
                row.addView(tv("SYS", 7f, muted, true, true))
            } else {
                row.addView(chip("KILL", Color.rgb(48, 12, 16), red) {
                    engine.kernel.killProcess(p.pid, "switcher")
                    renderCurrentView()
                })
            }
            col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showShell() {
        val col = mountScrollPage("root@anish:~$", "ANISHSHELL")
        val console = tv(shellTranscript.takeLast(14).joinToString("\n"), 7.2f, white, mono = true).apply {
            setPadding(dp(8), dp(7), dp(8), dp(7))
            background = pill(Color.rgb(4, 9, 15), borderColor, 12)
            setTextIsSelectable(true)
        }
        col.addView(console, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        val input = EditText(this).apply {
            hint = "command…"
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 9f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = pill(surfaceAlt, borderColor, 12)
        }
        col.addView(input, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })

        fun runCmd(raw: String) {
            if (raw.isBlank()) return
            val out = engine.kernel.shellExecutor?.invoke(raw) ?: engine.shell.execute(raw)
            if (out == "__CLEAR__") {
                shellTranscript.clear()
                shellTranscript.add("Cleared.")
            } else {
                shellTranscript.add("$ $raw")
                if (out.isNotBlank()) shellTranscript.add(out.take(360))
            }
            while (shellTranscript.size > 30) shellTranscript.removeAt(0)
            renderCurrentView()
        }

        btnPrimary(col, "Exec") { runCmd(input.text.toString()) }
        val chips = hrow()
        listOf("ps", "free", "uname -a").forEach { c ->
            chips.addView(chip(c.substringBefore(" ")) { runCmd(c) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(2) })
        }
        col.addView(chips, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        val chips2 = hrow()
        listOf("audit verify", "net info", "ls /").forEach { c ->
            chips2.addView(chip(c.substringBefore(" ")) { runCmd(c) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(2) })
        }
        col.addView(chips2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3); bottomMargin = dp(4) })
        btnGhost(col, "Home") { navigate("home") }
    }

    private fun showFiles() {
        val col = mountScrollPage("AnishFS", currentDir)
        if (currentDir != "/") {
            btnGhost(col, ".. (parent)") {
                currentDir = engine.kernel.vfs.normalize("$currentDir/..")
                renderCurrentView()
            }
        }
        val items = engine.kernel.vfs.ls(currentDir)
        if (items.isEmpty()) panel(col, "EMPTY", "No entries in $currentDir")
        items.forEach { entry ->
            val target = engine.kernel.vfs.normalize(if (currentDir == "/") "/$entry" else "$currentDir/$entry")
            btnGhost(col, entry) {
                if (entry.endsWith("/")) {
                    currentDir = target
                    renderCurrentView()
                } else {
                    val content = engine.kernel.vfs.read(target).getOrElse { it.message ?: "error" }
                    showFileReader(target, content)
                }
            }
        }
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showFileReader(path: String, content: String) {
        val col = mountScrollPage(path.substringAfterLast("/"), path)
        panel(col, "CONTENT", content.take(900))
        btnGhost(col, "Back to AnishFS") { navigate("files") }
    }

    private fun showSecOps() {
        val col = mountScrollPage("SecOps Suite", "AUTHORIZED DEFENSIVE")
        val vr = engine.kernel.audit.verify()
        panel(
            col,
            if (vr.valid) "● AUDIT CHAIN INTACT" else "▲ AUDIT TAMPERED",
            "Entries: ${vr.entries}\nHead: ${vr.headHash}\nHMAC: ${if (engine.hasPairingSecret()) "ARMED" else "UNPAIRED"}"
        )
        val totpSecret = engine.getTotpSecret()
        if (!totpSecret.isNullOrBlank()) {
            val res = runCatching { CryptoToolkit.generateTotp(totpSecret) }.getOrNull()
            if (res != null) panel(col, "2FA TOTP VAULT", "${res.first}  (${res.second}s)")
        }
        btnGhost(col, "Verify Audit Chain") {
            val check = engine.kernel.audit.verify()
            showToast("SEC", if (check.valid) "Chain OK (${check.entries})" else "TAMPER DETECTED!")
        }
        btnGhost(col, "CIDR 192.168.1.0/24") {
            val out = engine.shell.execute("sec cidr 192.168.1.0/24")
            showFileReader("CIDR", out)
        }
        btnGhost(col, "OWASP Top 10 Ref") {
            showFileReader("OWASP", engine.shell.execute("sec ref owasp"))
        }
        btnGhost(col, "Linux Hardening Ref") {
            showFileReader("LINUX", engine.shell.execute("sec ref linux"))
        }
        btnGhost(col, "Open Shell (sec)") { navigate("shell") }
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showFocus() {
        val col = mountScrollPage("FocusRoom", "DEEP WORK DAEMON")
        val timerText = tv(fmtFocus(), 28f, glow, true, true).apply { gravity = Gravity.CENTER }
        col.addView(timerText)
        gap(col, 6)
        btnPrimary(col, if (engine.kernel.focusRunning) "Pause" else "Start 25m") {
            handleFocusAction(if (engine.kernel.focusRunning) "PAUSE" else "START:")
        }
        btnGhost(col, "Reset") { handleFocusAction("RESET") }
        btnGhost(col, "Home") { navigate("home") }
    }

    private fun handleFocusAction(cmd: String) {
        when {
            cmd.startsWith("START:") -> {
                val mins = cmd.removePrefix("START:").toLongOrNull()
                if (mins != null && mins > 0) engine.kernel.focusRemainingSec = mins * 60L
                if (!engine.kernel.focusRunning) {
                    engine.kernel.focusRunning = true
                    focusTimer?.cancel()
                    focusTimer = object : CountDownTimer(engine.kernel.focusRemainingSec * 1000L, 1000L) {
                        override fun onTick(ms: Long) {
                            engine.kernel.focusRemainingSec = (ms / 1000L).coerceAtLeast(0L)
                            syncHudRing()
                            if (engine.kernel.activeView == "focus") renderCurrentView()
                        }
                        override fun onFinish() {
                            engine.kernel.focusRunning = false
                            engine.kernel.focusRemainingSec = 0L
                            engine.hal.vibrateHaptic("ALERT")
                            showToast("OPS", "Focus complete")
                            renderCurrentView()
                        }
                    }.start()
                }
            }
            cmd == "PAUSE" -> {
                focusTimer?.cancel()
                engine.kernel.focusRunning = false
            }
            cmd == "RESET" -> {
                focusTimer?.cancel()
                engine.kernel.focusRunning = false
                engine.kernel.focusRemainingSec = 25 * 60L
            }
        }
        syncHudRing()
        if (engine.kernel.activeView == "focus") renderCurrentView()
    }

    private fun fmtFocus(): String {
        val s = engine.kernel.focusRemainingSec.coerceAtLeast(0L)
        return "%02d:%02d".format(Locale.ROOT, s / 60, s % 60)
    }

    private fun showHealth() {
        val col = mountScrollPage("BioHAL", "OPT-IN SENSORS")
        panel(col, "STATUS", "Passive Health Services stays OFF until granted & opted in from Mother Phone.")
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showJarvis() {
        val col = mountScrollPage("JARVIS Core", "PHONE AI BRIDGE")
        panel(col, "STANDBY", "Secrets stay off the wrist. Prompts route through the paired Mother Phone gateway.")
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showPhoneLink() {
        val col = mountScrollPage("Phone Link", "MOTHER CONTROL PLANE")
        val prefs = getSharedPreferences(WearDataLayerService.PREFS, MODE_PRIVATE)
        val linked = prefs.getBoolean(WearDataLayerService.KEY_LINKED, false)
        val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        val btOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) false else runCatching { manager.adapter?.isEnabled == true }.getOrDefault(false)

        panel(
            col,
            if (linked) "● LINKED" else "○ NOT LINKED",
            "BT Radio: ${if (btOk) "ON" else "CHECK"}\nHMAC Key: ${if (engine.hasPairingSecret()) "ARMED" else "MISSING"}"
        )
        btnPrimary(col, if (linked) "Send Heartbeat" else "Request Link") {
            if (linked) {
                engine.publishTelemetry()
                showToast("OPS", "Telemetry sent")
            } else requestPhoneLink()
        }
        if (linked) {
            btnGhost(col, "Revoke Link", red, red) { revokePhoneLink() }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            btnGhost(col, "Allow BT Status") {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), bluetoothPermissionRequest)
            }
        }
        btnGhost(col, "BT Settings") { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        btnGhost(col, "Home") { navigate("home") }
    }

    private fun requestPhoneLink() {
        showToast("OPS", "Searching phone…")
        Wearable.getNodeClient(this).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    showToast("SEC", "No phone found")
                    return@addOnSuccessListener
                }
                nodes.forEach { n ->
                    Wearable.getMessageClient(this).sendMessage(n.id, WearDataLayerService.REQUEST_PATH, byteArrayOf())
                        .addOnSuccessListener { showToast("OPS", "Confirm on phone") }
                }
            }
    }

    private fun revokePhoneLink() {
        val prefs = getSharedPreferences(WearDataLayerService.PREFS, MODE_PRIVATE)
        val nodeId = prefs.getString(WearDataLayerService.KEY_LINKED_NODE, null)
        if (!nodeId.isNullOrBlank()) {
            Wearable.getMessageClient(this).sendMessage(nodeId, WearDataLayerService.LINK_REVOKED_PATH, byteArrayOf())
        }
        prefs.edit().remove(WearDataLayerService.KEY_LINKED_NODE).putBoolean(WearDataLayerService.KEY_LINKED, false).apply()
        engine.clearPairingSecret()
        renderCurrentView()
    }

    private fun showSystemConfig() {
        val m = engine.hal.readMetrics()
        val col = mountScrollPage("SysCfg", "${AnishProtocol.OS_NAME} ${AnishProtocol.OS_VERSION}")
        panel(col, "IDENTITY", "${AnishProtocol.OWNER_NAME}\n${AnishProtocol.ORG_NAME}\nKernel: ${m.kernelRelease}\nRAM: ${m.ramUsedMb}/${m.ramTotalMb}MB")
        OsTheme.entries.forEach { th ->
            btnGhost(col, "Theme: ${th.displayName}", Color.parseColor(th.accentHex), Color.parseColor(th.glowHex)) {
                engine.kernel.setTheme(th, "watch")
                renderCurrentView()
            }
        }
        btnGhost(col, "Reboot Guest OS") {
            engine.kernel.boot(engine.kernel.vfs.exportPersistableSnapshot())
            showBootSequence()
        }
        btnPrimary(col, "Home") { navigate("home") }
    }

    private fun showScriptOrCustomApp(pkgId: String) {
        val pkg = engine.kernel.getPackage(pkgId)
        val col = mountScrollPage(pkg?.name ?: pkgId, pkg?.version ?: "aapp")
        if (pkg?.entryType == "SCRIPT" && pkg.scriptBody.isNotBlank()) {
            val out = engine.kernel.shellExecutor?.invoke(pkg.scriptBody) ?: engine.shell.execute(pkg.scriptBody)
            panel(col, "SCRIPT OUTPUT", out.take(700))
        } else {
            panel(col, "USERSPACE", pkg?.description ?: "Running inside AnishOS.")
        }
        btnPrimary(col, "Home") { navigate("home") }
    }
}
