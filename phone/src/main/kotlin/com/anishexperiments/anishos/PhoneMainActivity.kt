package com.anishexperiments.anishos

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anishexperiments.anishos.kernel.CalcEngine
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.CommandAck
import com.anishexperiments.anishos.protocol.CommandType
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.secops.CryptoToolkit
import com.anishexperiments.anishos.secops.LocalPostureInput
import com.anishexperiments.anishos.secops.NetDiagnostics
import com.anishexperiments.anishos.secops.NetProbeEngine
import com.anishexperiments.anishos.secops.VulnAuditEngine
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * AnishOS v2.1 Mother Phone OS — Minimalist Kali Linux (Kali-Dark Xfce) Desktop UI.
 * Subtle geometric wallpaper, clean sans-serif chrome, flat vector OsIconView badges,
 * smooth BarGaugeView monitors, floating dock, real Light Mode support, and classic
 * Kali shell prompt strictly inside Terminal.
 */
class PhoneMainActivity : Activity(), PhoneOsController.Observer {
    private val danger = Color.parseColor("#E05252")
    private val warn = Color.parseColor("#E2A84B")

    private val pickImageReq = 91
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var sessionStore: SecureSessionStore
    private lateinit var auth: PhoneAuthRepository
    private lateinit var outerRoot: FrameLayout
    private lateinit var wallpaper: KaliWallpaperView
    private lateinit var chromeCol: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var topTitle: TextView
    private lateinit var topRight: TextView
    private lateinit var mount: LinearLayout
    private lateinit var dock: LinearLayout
    private lateinit var pageScroll: ScrollView

    private var currentApp = "home"
    private var shellTarget = "PHONE"
    private var fmDir = "/home/anish"
    private var editorPath = "/home/anish/Notes/checklist.md"
    private var browserUrl = "https://anishkushwaha.co.in"
    private var browserJsEnabled = false
    private var netHost = "anishkushwaha.co.in"
    private var netPorts = "common"
    private var netAuthorized = true
    private var netOutput = "Enter an authorized target hostname or IP and run probe."
    private var vulnTarget = "anishkushwaha.co.in"
    private var vulnOutput = "Run a remote configuration audit or inspect this phone's posture."
    private var cryptoOutput = "Offline SHA-256, Base64, Hex, JWT, entropy & TOTP."
    private var calcExpr = "(0xFF * 4) + 2"
    private var calcOut = CalcEngine.formatProgrammer(1022.0)
    private var selectedGalleryFile: File? = null
    private var focusSec = 25 * 60L
    private var focusRunning = false
    private var focusTimer: CountDownTimer? = null
    private var authStatus = "Checking account…"
    private var cachedEmail = ""
    private var watchTab = "twin"

    private val shellLines = ArrayList<String>().apply {
        add("┌──(anish㉿kali-phone)-[~]")
        add("└─$ Type 'help' for commands, 'trash', 'calc', or 'sec help'.")
    }

    private val ctrl get() = PhoneOsController
    private val isLight get() = ctrl.kernel.theme == OsTheme.KALI_LIGHT
    private val accent get() = Color.parseColor(ctrl.kernel.theme.accentHex)
    private val panelBg get() = if (isLight) Color.argb(242, 255, 255, 255) else Color.argb(232, 28, 31, 38)
    private val cardBg get() = if (isLight) Color.WHITE else Color.parseColor("#1E222A")
    private val surfaceBg get() = if (isLight) Color.parseColor("#EDF1F7") else Color.parseColor("#252A34")
    private val barBg get() = if (isLight) Color.argb(240, 248, 250, 252) else Color.argb(238, 23, 26, 33)
    private val termBg get() = if (isLight) Color.parseColor("#F8FAFC") else Color.parseColor("#101319")
    private val borderCol get() = if (isLight) Color.parseColor("#D5DCE6") else Color.parseColor("#2E3440")
    private val fg get() = if (isLight) Color.parseColor("#1A1E26") else Color.parseColor("#ECEFF4")
    private val muted get() = if (isLight) Color.parseColor("#606B7D") else Color.parseColor("#8E97A6")

    private data class AppTile(val id: String, val label: String, val category: String)

    private val appGrid = listOf(
        AppTile("terminal", "Terminal", "SYS"),
        AppTile("sysmon", "Monitor", "SYS"),
        AppTile("files", "Files", "SYS"),
        AppTile("trash", "Trash", "SYS"),
        AppTile("gallery", "Gallery", "APP"),
        AppTile("browser", "Browser", "APP"),
        AppTile("editor", "Editor", "APP"),
        AppTile("notes", "Notes", "APP"),
        AppTile("calc", "Calc", "APP"),
        AppTile("clock", "Clock", "APP"),
        AppTile("netprobe", "NetProbe", "SEC"),
        AppTile("vulnaudit", "VulnAudit", "SEC"),
        AppTile("cryptolab", "CryptoLab", "SEC"),
        AppTile("auditlog", "Audit Log", "SEC"),
        AppTile("watchctrl", "Watch", "OS"),
        AppTile("apkg", "Packages", "OS"),
        AppTile("settings", "Settings", "OS")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ctrl.ensureStarted(this)
        ctrl.addObserver(this)
        sessionStore = SecureSessionStore(this)
        auth = PhoneAuthRepository(sessionStore)

        outerRoot = FrameLayout(this)
        wallpaper = KaliWallpaperView(this)
        outerRoot.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))

        chromeCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                insets
            }
        }

        // Minimalist Kali Xfce top bar
        topBar = hrow().apply { setPadding(dp(16), dp(11), dp(16), dp(11)) }
        topTitle = tv("AnishOS", 13.5f, fg, medium = true).apply {
            setOnClickListener { openApp("home") }
        }
        topRight = tv("", 11f, muted)
        topBar.addView(topTitle, LinearLayout.LayoutParams(0, -2, 1f))
        topBar.addView(topRight)
        chromeCol.addView(topBar)

        pageScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setPadding(dp(14), dp(10), dp(14), dp(16))
        }
        mount = vcol()
        pageScroll.addView(mount)
        chromeCol.addView(pageScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Floating minimalist bottom dock
        dock = hrow().apply {
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }
        val dockWrap = FrameLayout(this).apply { setPadding(dp(14), dp(4), dp(14), dp(10)) }
        dockWrap.addView(dock, FrameLayout.LayoutParams(-1, -2))
        chromeCol.addView(dockWrap)

        outerRoot.addView(chromeCol, FrameLayout.LayoutParams(-1, -1))
        setContentView(outerRoot)
        refreshAuthAsync()
        render()
    }

    override fun onDestroy() {
        focusTimer?.cancel()
        ctrl.removeObserver(this)
        executor.shutdown()
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickImageReq && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            executor.execute {
                runCatching {
                    val dir = File(filesDir, "pictures").apply { mkdirs() }
                    val outFile = File(dir, "img_${System.currentTimeMillis()}.png")
                    contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(outFile).use { o -> i.copyTo(o) } }
                    ctrl.kernel.audit.record("gallery", "import", outFile.name)
                    runOnUiThread { selectedGalleryFile = outFile; if (currentApp == "gallery") render() }
                }
            }
        }
    }

    override fun onControllerUpdate() = runOnUiThread {
        updateChrome()
        if (currentApp == "watchctrl") render()
    }

    override fun onAckReceived(ack: CommandAck) = runOnUiThread {
        if (currentApp == "terminal") {
            shellLines.add("[watch ${if (ack.ok) "ok" else "err"}] ${ack.output}")
            while (shellLines.size > 80) shellLines.removeAt(0)
            render()
        }
    }

    private fun refreshAuthAsync() {
        executor.execute {
            val s = auth.currentSession()
            runOnUiThread {
                if (s != null) { cachedEmail = s.email.ifBlank { s.userId.take(8) }; authStatus = "Signed in as $cachedEmail" }
                else { cachedEmail = ""; authStatus = "Not signed in (local pairing works offline)" }
                if (currentApp == "settings") render()
            }
        }
    }

    private fun openApp(id: String) {
        currentApp = id
        if (ctrl.kernel.getPackage(id) != null) ctrl.kernel.spawnProcess(id, "ui")
        pageScroll.scrollTo(0, 0)
        render()
    }

    private fun updateChrome() {
        wallpaper.lightMode = isLight
        wallpaper.accentColor = accent
        topBar.setBackgroundColor(barBg)
        dock.background = box(barBg, borderCol, 22)

        val m = ctrl.hal.readMetrics()
        val hhmm = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
        val linked = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE).getBoolean(PhoneDataLayerService.KEY_LINKED, false)
        topTitle.setTextColor(fg)
        topTitle.text = if (currentApp == "home") "AnishOS  ·  Desktop" else "‹  ${appGrid.firstOrNull { it.id == currentApp }?.label ?: currentApp}"
        topRight.setTextColor(muted)
        topRight.text = "${if (linked) "Watch · " else ""}${m.batteryPct}%  ·  $hhmm"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                if (isLight) android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            )
        }
    }

    private fun renderDock() {
        dock.removeAllViews()
        listOf(
            "home" to "Apps",
            "terminal" to "Terminal",
            "files" to "Files",
            "sysmon" to "Monitor",
            "watchctrl" to "Watch"
        ).forEach { (id, label) ->
            val active = currentApp == id
            val slot = vcol().apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(3), dp(4), dp(2))
                setOnClickListener { openApp(id) }
            }
            val iconBg = if (active) accent else if (isLight) Color.parseColor("#E3E8F0") else Color.parseColor("#252A34")
            val iconFg = if (active) Color.WHITE else fg
            slot.addView(OsIconView(this, id, iconBg, iconFg), LinearLayout.LayoutParams(dp(28), dp(28)))
            gap(slot, 3)
            slot.addView(tv(label, 9.5f, if (active) accent else muted, medium = active))
            dock.addView(slot, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun render() {
        updateChrome()
        renderDock()
        mount.removeAllViews()
        when (currentApp) {
            "home" -> buildHome()
            "terminal" -> buildTerminal()
            "sysmon" -> buildSysMon()
            "files" -> buildFiles()
            "trash" -> buildTrash()
            "gallery" -> buildGallery()
            "browser" -> buildBrowser()
            "editor" -> buildEditor()
            "notes" -> buildNotes()
            "calc" -> buildCalc()
            "clock" -> buildClock()
            "netprobe" -> buildNetProbe()
            "vulnaudit" -> buildVulnAudit()
            "cryptolab" -> buildCryptoLab()
            "auditlog" -> buildAuditLog()
            "watchctrl" -> buildWatchCtrl()
            "apkg" -> buildPackages()
            "settings" -> buildSettings()
        }
    }

    // ---- Modern UI helpers ----
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun vcol() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun gap(p: LinearLayout, h: Int) = p.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))
    private fun box(fill: Int = cardBg, stroke: Int = borderCol, r: Int = 14) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); setStroke(dp(1), stroke)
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

    private fun windowCard(title: String, subtitle: String? = null): LinearLayout {
        val c = vcol().apply {
            background = box(panelBg, borderCol, 16)
            setPadding(dp(15), dp(14), dp(15), dp(14))
        }
        val titleRow = hrow()
        titleRow.addView(tv(title, 13.5f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        if (currentApp != "home") {
            val dot = View(this).apply { background = box(accent, accent, 8) }
            titleRow.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)))
        }
        c.addView(titleRow)
        subtitle?.let { gap(c, 2); c.addView(tv(it, 11f, muted)) }
        gap(c, 10)
        mount.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        return c
    }

    private fun codeBlock(parent: LinearLayout, text: String) {
        parent.addView(tv(text, 11f, fg, mono = true).apply {
            background = box(termBg, borderCol, 10)
            setPadding(dp(11), dp(10), dp(11), dp(10))
            setTextIsSelectable(true)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    private fun input(parent: LinearLayout, hint: String, value: String = "", password: Boolean = false): EditText {
        val e = EditText(this).apply {
            this.hint = hint; setText(value)
            setHintTextColor(muted); setTextColor(fg)
            textSize = 13f; setSingleLine(true)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            background = box(surfaceBg, borderCol, 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        parent.addView(e, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        return e
    }

    private fun btn(label: String, primary: Boolean = false, dangerBtn: Boolean = false, onClick: () -> Unit): TextView {
        val fill = if (primary) accent else surfaceBg
        val stroke = when { primary -> accent; dangerBtn -> danger; else -> borderCol }
        val tc = when { primary -> Color.WHITE; dangerBtn -> danger; else -> fg }
        return tv(label, 12f, tc, medium = true).apply {
            gravity = Gravity.CENTER
            background = box(fill, stroke, 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
        }
    }

    private fun fullBtn(p: LinearLayout, label: String, primary: Boolean = false, dangerBtn: Boolean = false, onClick: () -> Unit) {
        p.addView(btn(label, primary, dangerBtn, onClick), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
    }

    private fun gauge(p: LinearLayout, label: String, valueText: String, pct: Int, barColor: Int = accent) {
        val row = hrow()
        row.addView(tv(label, 11.5f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(tv(valueText, 11f, muted))
        p.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        val g = BarGaugeView(this).apply {
            percent = pct; this.barColor = barColor
            trackColor = if (isLight) Color.parseColor("#DFE5EF") else Color.parseColor("#2A2F3A")
        }
        p.addView(g, LinearLayout.LayoutParams(-1, dp(7)).apply { bottomMargin = dp(9) })
    }

    private fun iconTintFor(category: String): Int = when {
        isLight -> Color.parseColor("#E3EAF6")
        category == "SEC" -> Color.parseColor("#2D2940")
        category == "APP" -> Color.parseColor("#223244")
        category == "OS" -> Color.parseColor("#22303C")
        else -> Color.parseColor("#252B37")
    }

    private fun iconFgFor(category: String): Int = when {
        isLight -> accent
        category == "SEC" -> Color.parseColor("#C7B4FF")
        category == "APP" -> Color.parseColor("#9CC2FF")
        else -> Color.parseColor("#ECEFF4")
    }

    // ---- 0. Minimalist Kali-Dark Desktop ----
    private fun buildHome() {
        val m = ctrl.hal.readMetrics()
        val ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        val dskPct = (((m.storageTotalMb - m.storageFreeMb) * 100L) / m.storageTotalMb.coerceAtLeast(1L)).toInt().coerceIn(0, 100)

        val status = windowCard("System Overview", "${m.deviceModel}  ·  Android API ${m.androidApi}")
        gauge(status, "Memory", "${m.ramUsedMb} / ${m.ramTotalMb} MB", ramPct, accent)
        gauge(status, "Storage", "${m.storageFreeMb} MB free", dskPct, if (dskPct > 85) warn else Color.parseColor("#6E7B91"))
        status.addView(
            tv(
                "${ctrl.kernel.listProcesses().size} running  ·  ${ctrl.kernel.vfs.listTrash().size} in Trash  ·  ${m.localIp}",
                10.5f, muted
            )
        )

        val apps = windowCard("Applications", "AnishOS ${AnishProtocol.OS_VERSION} · ${AnishProtocol.OWNER_NAME}")
        appGrid.chunked(3).forEach { chunk ->
            val row = hrow()
            chunk.forEachIndexed { idx, tile ->
                val item = vcol().apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    background = box(Color.TRANSPARENT, Color.TRANSPARENT, 14)
                    setOnClickListener { openApp(tile.id) }
                }
                item.addView(
                    OsIconView(this, tile.id, iconTintFor(tile.category), iconFgFor(tile.category)),
                    LinearLayout.LayoutParams(dp(44), dp(44))
                )
                gap(item, 6)
                item.addView(tv(tile.label, 11.5f, fg, medium = true))
                row.addView(item, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (idx < chunk.lastIndex) rightMargin = dp(6)
                })
            }
            repeat(3 - chunk.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(6) }) }
            apps.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }
    }

    // ---- 1. Terminal (authentic Kali prompt strictly here) ----
    private fun buildTerminal() {
        val c = windowCard("Terminal", "Target: $shellTarget")
        val modeRow = hrow()
        modeRow.addView(btn("Phone", shellTarget == "PHONE") { shellTarget = "PHONE"; render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        modeRow.addView(btn("Watch (Remote)", shellTarget == "WATCH") { shellTarget = "WATCH"; render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(modeRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        codeBlock(c, shellLines.takeLast(24).joinToString("\n"))
        val cmdIn = input(c, "Enter command (help, ls, ps, trash, sec help)")
        fullBtn(c, "Run", primary = true) {
            val line = cmdIn.text.toString().trim()
            if (line.isBlank()) return@fullBtn
            shellLines.add("┌──(anish㉿${if (shellTarget == "PHONE") "kali-phone" else "watch"})-[~]\n└─$ $line")
            if (shellTarget == "PHONE") {
                executor.execute {
                    val out = ctrl.shell.execute(line)
                    runOnUiThread {
                        if (out == "__CLEAR__") shellLines.clear() else if (out.isNotBlank()) shellLines.add(out)
                        while (shellLines.size > 80) shellLines.removeAt(0); render()
                    }
                }
            } else { ctrl.sendCommand(CommandType.EXEC_SHELL, mapOf("cmd" to line)); render() }
        }
        val quick = hrow()
        listOf("uname -a", "ps", "ls /", "free").forEach { q ->
            quick.addView(btn(q.substringBefore(" ")) {
                shellLines.add("└─$ $q"); shellLines.add(ctrl.shell.execute(q)); render()
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        }
        c.addView(quick)
    }

    // ---- 2. System Monitor ----
    private fun buildSysMon() {
        val m = ctrl.hal.readMetrics()
        val ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        val dskPct = (((m.storageTotalMb - m.storageFreeMb) * 100L) / m.storageTotalMb.coerceAtLeast(1L)).toInt().coerceIn(0, 100)
        val c = windowCard("System Monitor", "${m.cpuAbi} · ${m.cpuCores} cores · ${m.localIp}")
        gauge(c, "Memory", "${m.ramUsedMb} / ${m.ramTotalMb} MB", ramPct, accent)
        gauge(c, "Storage", "${m.storageFreeMb} / ${m.storageTotalMb} MB free", dskPct, warn)
        gauge(c, "Battery", "${m.batteryPct}%", m.batteryPct.coerceAtLeast(0), accent)
        codeBlock(c, "Kernel: ${m.procVersion.take(180)}\nUptime: ${ctrl.kernel.uptimeSec()}s (host ${m.hostUptimeSec}s)")

        val pCard = windowCard("Processes (${ctrl.kernel.listProcesses().size})")
        ctrl.kernel.listProcesses().forEach { p ->
            val r = hrow().apply { background = box(surfaceBg, borderCol, 10); setPadding(dp(10), dp(8), dp(10), dp(8)) }
            val info = vcol()
            info.addView(tv(p.name, 12f, fg, medium = true))
            info.addView(tv("PID ${p.pid} · ${p.ramMb} MB", 10f, muted))
            r.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            if (p.protected) r.addView(tv("System", 10f, muted))
            else r.addView(btn("End", dangerBtn = true) { ctrl.kernel.killProcess(p.pid, "sysmon"); render() })
            pCard.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        fullBtn(pCard, "Refresh", primary = true) { render() }
    }

    // ---- 3. Files ----
    private fun buildFiles() {
        val c = windowCard("Files", fmDir)
        if (fmDir != "/") fullBtn(c, "↑  Parent folder") { fmDir = ctrl.kernel.vfs.normalize("$fmDir/.."); render() }
        val newIn = input(c, "New file or folder name")
        val row = hrow()
        row.addView(btn("New File", primary = true) {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) { val t = ctrl.kernel.vfs.normalize("$fmDir/$n"); ctrl.kernel.vfs.write(t, ""); editorPath = t; openApp("editor") }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        row.addView(btn("New Folder") {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) { ctrl.kernel.vfs.mkdir("$fmDir/$n"); render() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        ctrl.kernel.vfs.ls(fmDir).forEach { entry ->
            val full = ctrl.kernel.vfs.normalize(if (fmDir == "/") "/$entry" else "$fmDir/$entry")
            val isFolder = entry.endsWith("/")
            val r = hrow().apply { background = box(cardBg, borderCol, 10); setPadding(dp(10), dp(8), dp(10), dp(8)) }
            r.addView(OsIconView(this, if (isFolder) "files" else "notes", iconTintFor("SYS"), iconFgFor("SYS")), LinearLayout.LayoutParams(dp(26), dp(26)))
            r.addView(tv("  $entry", 12.5f, fg, medium = isFolder).apply {
                setOnClickListener { if (isFolder) { fmDir = full; render() } else { editorPath = full; openApp("editor") } }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!isFolder) r.addView(tv("Trash", 11f, danger, medium = true).apply { setOnClickListener { ctrl.kernel.vfs.trash(full); render() } })
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        }
    }

    // ---- 4. Trash / Recycle Bin ----
    private fun buildTrash() {
        val items = ctrl.kernel.vfs.listTrash()
        val c = windowCard("Trash", "${items.size} deleted item(s)")
        if (items.isEmpty()) c.addView(tv("Your recycle bin is empty.", 12.5f, muted))
        else {
            items.forEach { entry ->
                val row = vcol().apply { background = box(surfaceBg, borderCol, 12); setPadding(dp(11), dp(10), dp(11), dp(10)) }
                row.addView(tv(entry.originalPath.substringAfterLast('/'), 12.5f, fg, medium = true))
                row.addView(tv("${entry.originalPath} · ${entry.sizeBytes} B", 10.5f, muted))
                gap(row, 8)
                val actions = hrow()
                actions.addView(btn("Restore", primary = true) { ctrl.kernel.vfs.restoreFromTrash(entry.id); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
                actions.addView(btn("Delete", dangerBtn = true) { ctrl.kernel.vfs.deleteTrashItem(entry.id); render() }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(actions)
                c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
            }
            fullBtn(c, "Empty Trash", dangerBtn = true) { ctrl.kernel.vfs.emptyTrash(); render() }
        }
    }

    // ---- 5. Gallery ----
    private fun buildGallery() {
        val c = windowCard("Gallery", "Pictures stored privately in AnishOS")
        fullBtn(c, "Import Image", primary = true) {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, pickImageReq)
        }
        val picDir = File(filesDir, "pictures").apply { mkdirs() }
        val images = picDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (images.isEmpty()) {
            val bmp = Bitmap.createBitmap(480, 220, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.parseColor("#1E222A"))
            val p = Paint().apply { isAntiAlias = true; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); color = accent; textSize = 30f }
            canvas.drawText("AnishOS Gallery", 32f, 88f, p)
            p.color = Color.parseColor("#8E97A6"); p.textSize = 18f
            canvas.drawText("Import any image to view dimensions and SHA-256.", 32f, 128f, p)
            c.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true })
        } else {
            val active = selectedGalleryFile?.takeIf { it.exists() } ?: images.first()
            BitmapFactory.decodeFile(active.absolutePath)?.let { bmp ->
                c.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true })
                gap(c, 8)
                val sha = MessageDigest.getInstance("SHA-256").digest(active.readBytes()).joinToString("") { "%02x".format(it) }.take(24)
                c.addView(tv("${active.name}  ·  ${bmp.width}×${bmp.height}  ·  ${active.length() / 1024} KB", 11.5f, fg, medium = true))
                c.addView(tv("SHA-256: $sha…", 10.5f, muted, mono = true))
                gap(c, 8)
            }
            fullBtn(c, "Delete Image", dangerBtn = true) { active.delete(); selectedGalleryFile = null; render() }
            images.forEach { f -> fullBtn(c, f.name) { selectedGalleryFile = f; render() } }
        }
    }

    // ---- 6. Browser ----
    @SuppressLint("SetJavaScriptEnabled")
    private fun buildBrowser() {
        val c = windowCard("Browser", if (browserJsEnabled) "JavaScript enabled" else "Safe mode (JS off)")
        val urlIn = input(c, "https://...", browserUrl)
        val web = WebView(this).apply {
            settings.javaScriptEnabled = browserJsEnabled; settings.domStorageEnabled = browserJsEnabled
            webViewClient = WebViewClient(); webChromeClient = WebChromeClient(); setBackgroundColor(cardBg)
        }
        val row = hrow()
        row.addView(btn("Go", primary = true) {
            val raw = urlIn.text.toString().trim()
            if (raw.isNotEmpty()) {
                browserUrl = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
                ctrl.kernel.vfs.append("/home/anish/.history", browserUrl); web.loadUrl(browserUrl)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        row.addView(btn("‹") { if (web.canGoBack()) web.goBack() }, LinearLayout.LayoutParams(dp(42), -2).apply { rightMargin = dp(4) })
        row.addView(btn("›") { if (web.canGoForward()) web.goForward() }, LinearLayout.LayoutParams(dp(42), -2).apply { rightMargin = dp(4) })
        row.addView(btn(if (browserJsEnabled) "JS On" else "JS Off") { browserJsEnabled = !browserJsEnabled; render() }, LinearLayout.LayoutParams(dp(64), -2))
        c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        fullBtn(c, "Audit Site in VulnAudit") { vulnTarget = urlIn.text.toString(); openApp("vulnaudit") }
        c.addView(web, LinearLayout.LayoutParams(-1, dp(380)).apply { bottomMargin = dp(8) })
        web.loadUrl(browserUrl)
    }

    // ---- 7. Editor ----
    private fun buildEditor() {
        val c = windowCard("Editor", editorPath)
        val edit = EditText(this).apply {
            setText(ctrl.kernel.vfs.read(editorPath).getOrElse { "" })
            setTextColor(fg); textSize = 12f; typeface = Typeface.MONOSPACE; gravity = Gravity.TOP; minLines = 10
            background = box(termBg, borderCol, 10); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        c.addView(edit, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        fullBtn(c, "Save File", primary = true) { ctrl.kernel.vfs.write(editorPath, edit.text.toString()); render() }
        if (editorPath.endsWith(".sh")) fullBtn(c, "Run Script") {
            shellLines.add("└─$ sh $editorPath"); shellLines.add(ctrl.shell.execute("sh $editorPath")); openApp("terminal")
        }
        fullBtn(c, "Back to Files") { openApp("files") }
    }

    // ---- 8. Notes ----
    private fun buildNotes() {
        val c = windowCard("Notes", "Markdown notes synced in /home/anish/Notes")
        val titleIn = input(c, "New note title")
        fullBtn(c, "Create Note", primary = true) {
            val t = titleIn.text.toString().trim().ifEmpty { "note_${System.currentTimeMillis() % 999}" }
            editorPath = "/home/anish/Notes/${t.removeSuffix(".md")}.md"
            ctrl.kernel.vfs.write(editorPath, "# $t\n"); openApp("editor")
        }
        ctrl.kernel.vfs.ls("/home/anish/Notes").forEach { f -> fullBtn(c, f) { editorPath = "/home/anish/Notes/$f"; openApp("editor") } }
    }

    // ---- 9. Calc ----
    private fun buildCalc() {
        val c = windowCard("Calculator", "Standard, hex (0x) and binary (0b)")
        val exprIn = input(c, "(0xFF * 4) + 2", calcExpr)
        fullBtn(c, "Calculate", primary = true) {
            calcExpr = exprIn.text.toString()
            calcOut = CalcEngine.evaluate(calcExpr).fold({ CalcEngine.formatProgrammer(it) }, { "Error: ${it.message}" })
            render()
        }
        codeBlock(c, calcOut)
    }

    // ---- 10. Clock ----
    private fun buildClock() {
        val c = windowCard("Clock", "System time & focus timer")
        val now = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        val fm = "%02d:%02d".format(Locale.ROOT, focusSec / 60, focusSec % 60)
        c.addView(tv(now, 30f, fg, medium = true))
        c.addView(tv("Focus timer: $fm  ·  ${if (focusRunning) "Running" else "Paused"}", 12f, muted))
        gap(c, 10)
        fullBtn(c, if (focusRunning) "Pause Timer" else "Start 25-min Focus", primary = true) {
            if (focusRunning) { focusTimer?.cancel(); focusRunning = false }
            else {
                focusRunning = true
                focusTimer = object : CountDownTimer(focusSec * 1000L, 1000L) {
                    override fun onTick(ms: Long) { focusSec = ms / 1000L; if (currentApp == "clock") render() }
                    override fun onFinish() { focusRunning = false; focusSec = 0; ctrl.hal.vibrateHaptic("ALERT"); if (currentApp == "clock") render() }
                }.start()
            }
            render()
        }
        fullBtn(c, "Reset") { focusTimer?.cancel(); focusRunning = false; focusSec = 25 * 60L; render() }
    }

    // ---- 11. NetProbe ----
    private fun buildNetProbe() {
        val c = windowCard("NetProbe", "Authorized TCP service discovery (max 64 ports)")
        val hostIn = input(c, "Hostname or IPv4", netHost)
        val portIn = input(c, "common | 22,80,443 | 80-90", netPorts)
        val authCb = CheckBox(this).apply {
            text = "I own or have permission to test this host"
            isChecked = netAuthorized; setTextColor(muted); textSize = 11.5f
            setOnCheckedChangeListener { _, checked -> netAuthorized = checked }
        }
        c.addView(authCb, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        fullBtn(c, "Run Probe", primary = true) {
            if (!netAuthorized) { netOutput = "Please confirm authorization first."; render(); return@fullBtn }
            netHost = hostIn.text.toString().trim(); netPorts = portIn.text.toString().trim()
            netOutput = "Probing $netHost…"; render()
            executor.execute {
                val res = NetProbeEngine.probeHost(netHost, netPorts)
                ctrl.kernel.audit.record("netprobe", "probe", netHost)
                runOnUiThread { netOutput = res; if (currentApp == "netprobe") render() }
            }
        }
        fullBtn(c, "DNS Lookup") {
            netHost = hostIn.text.toString().trim()
            executor.execute { val r = NetDiagnostics.resolveDns(netHost); runOnUiThread { netOutput = r; if (currentApp == "netprobe") render() } }
        }
        codeBlock(c, netOutput)
    }

    // ---- 12. VulnAudit ----
    private fun buildVulnAudit() {
        val c = windowCard("VulnAudit", "Defensive misconfiguration & device posture scanner")
        val targetIn = input(c, "Authorized URL or domain", vulnTarget)
        fullBtn(c, "Audit Target", primary = true) {
            vulnTarget = targetIn.text.toString().trim(); vulnOutput = "Auditing $vulnTarget…"; render()
            executor.execute {
                val res = VulnAuditEngine.auditRemote(vulnTarget)
                ctrl.kernel.audit.record("vulnaudit", "audit.remote", vulnTarget)
                runOnUiThread { vulnOutput = res; if (currentApp == "vulnaudit") render() }
            }
        }
        fullBtn(c, "Check This Device Posture") {
            val vr = ctrl.kernel.audit.verify()
            val dbg = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            vulnOutput = VulnAuditEngine.auditLocalHost(
                LocalPostureInput(Build.VERSION.SDK_INT, Build.VERSION.SECURITY_PATCH, dbg, ctrl.kernel.locked, ctrl.hasSecret(), vr.valid, vr.entries, ctrl.hal.readMetrics().localIp)
            )
            render()
        }
        codeBlock(c, vulnOutput)
    }

    // ---- 13. CryptoLab ----
    private fun buildCryptoLab() {
        val c = windowCard("CryptoLab", "Offline hashing, encoding, JWT & TOTP")
        val dataIn = input(c, "Text, Base64, JWT or Base32 secret")
        val r1 = hrow()
        r1.addView(btn("SHA-256", primary = true) { cryptoOutput = CryptoToolkit.hash("sha256", dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r1.addView(btn("SHA-512") { cryptoOutput = CryptoToolkit.hash("sha512", dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r1.addView(btn("MD5") { cryptoOutput = CryptoToolkit.hash("md5", dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r1, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        val r2 = hrow()
        r2.addView(btn("B64 Enc") { cryptoOutput = CryptoToolkit.b64Encode(dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r2.addView(btn("JWT") { cryptoOutput = CryptoToolkit.inspectJwt(dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r2.addView(btn("Entropy") { cryptoOutput = CryptoToolkit.estimateEntropy(dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r2, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        codeBlock(c, cryptoOutput)
    }

    // ---- 14. Audit Log ----
    private fun buildAuditLog() {
        val vr = ctrl.kernel.audit.verify()
        val c = windowCard("Audit Log", "${if (vr.valid) "Integrity verified" else "Tampered"} · ${vr.entries} entries")
        codeBlock(c, "Head: ${vr.headHash}\n\n" + ctrl.kernel.audit.recent(14).joinToString("\n"))
        fullBtn(c, "Verify Integrity", primary = true) { render() }
    }

    // ---- 15. Watch Controller ----
    private fun buildWatchCtrl() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val pending = prefs.getBoolean(PhoneDataLayerService.KEY_PENDING, false)
        val linked = prefs.getBoolean(PhoneDataLayerService.KEY_LINKED, false)
        val tel = ctrl.latestTelemetry

        val c = windowCard("Watch Controller", if (linked) "Connected via HMAC-SHA256" else "Pair your watch to control it")
        val tabs = hrow()
        listOf("twin" to "Status", "ota" to "Apps", "pair" to "Pair", "ipc" to "Logs").forEach { (id, lbl) ->
            tabs.addView(btn(lbl, primary = watchTab == id) { watchTab = id; render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        }
        c.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        when (watchTab) {
            "twin" -> {
                if (tel != null) {
                    gauge(c, "Watch Battery", "${tel.batteryPct}%", tel.batteryPct.coerceAtLeast(0), accent)
                    gauge(c, "Watch Memory", "${tel.ramUsedMb}/${tel.ramTotalMb} MB", ((tel.ramUsedMb * 100) / tel.ramTotalMb.coerceAtLeast(1)), accent)
                    c.addView(tv("View: ${tel.activeView}  ·  ${tel.processCount} procs  ·  ${tel.installedPkgCount} apps", 11f, muted))
                    gap(c, 8)
                } else {
                    c.addView(tv(ctrl.lastAckLog, 11.5f, muted)); gap(c, 8)
                }
                fullBtn(c, "Refresh Watch Status", primary = true) { ctrl.sendCommand(CommandType.REQUEST_TELEMETRY) }
                val r = hrow()
                r.addView(btn("Ping") { ctrl.sendCommand(CommandType.PING_HAPTIC) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
                r.addView(btn("Lock") { ctrl.sendCommand(CommandType.LOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
                r.addView(btn("Unlock") { ctrl.sendCommand(CommandType.UNLOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                val alertIn = input(c, "Send alert to watch", "All checks green")
                fullBtn(c, "Send Notification") { ctrl.sendCommand(CommandType.PUSH_ALERT, mapOf("level" to "OPS", "msg" to alertIn.text.toString())) }
                fullBtn(c, "Lockdown Watch", dangerBtn = true) { ctrl.sendCommand(CommandType.PANIC_LOCKDOWN) }
            }
            "ota" -> ctrl.catalog.forEach { pkg ->
                fullBtn(c, "Install ${pkg.name} v${pkg.version}") { ctrl.sendCommand(CommandType.INSTALL_PKG, mapOf("manifest" to pkg.encode())) }
            }
            "pair" -> {
                c.addView(tv("Linked: $linked  ·  Pending: $pending  ·  Key: ${if (ctrl.hasSecret()) "Armed" else "None"}", 11.5f, muted))
                gap(c, 8)
                if (pending) fullBtn(c, "Accept Watch Pairing", primary = true) { acceptWatch() }
                if (linked) fullBtn(c, "Unpair Watch", dangerBtn = true) { revokeWatch() }
            }
            "ipc" -> {
                codeBlock(c, ctrl.ipcLogs.take(20).joinToString("\n").ifBlank { "No IPC events yet." })
                fullBtn(c, "Clear Log") { ctrl.ipcLogs.clear(); render() }
            }
        }
    }

    private fun acceptWatch() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val nodeId = prefs.getString(PhoneDataLayerService.KEY_PENDING_NODE, null) ?: return
        val secret = ctrl.generateAndStoreSecret()
        Wearable.getMessageClient(this).sendMessage(nodeId, PhoneDataLayerService.LINK_ACCEPTED_PATH, secret.toByteArray(Charsets.UTF_8))
            .addOnSuccessListener {
                prefs.edit().putString(PhoneDataLayerService.KEY_LINKED_NODE, nodeId).putBoolean(PhoneDataLayerService.KEY_LINKED, true).putBoolean(PhoneDataLayerService.KEY_PENDING, false).apply()
                sessionStore.load()?.let { s -> executor.execute { runCatching { auth.registerPendingWatch(s, "AnishOS Watch", "Wear OS") } } }
                render()
            }
    }

    private fun revokeWatch() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        prefs.getString(PhoneDataLayerService.KEY_LINKED_NODE, null)?.let {
            Wearable.getMessageClient(this).sendMessage(it, PhoneDataLayerService.LINK_REVOKED_PATH, byteArrayOf())
        }
        prefs.edit().remove(PhoneDataLayerService.KEY_LINKED_NODE).putBoolean(PhoneDataLayerService.KEY_LINKED, false).putBoolean(PhoneDataLayerService.KEY_PENDING, false).apply()
        ctrl.clearSecret(); render()
    }

    // ---- 16. Packages ----
    private fun buildPackages() {
        val c = windowCard("Packages", "${ctrl.kernel.listPackages().size} installed applications")
        ctrl.kernel.listPackages().forEach { p ->
            val row = hrow().apply { background = box(surfaceBg, borderCol, 10); setPadding(dp(10), dp(8), dp(10), dp(8)) }
            row.addView(OsIconView(this, p.id, iconTintFor(if (p.category == "SECOPS") "SEC" else "APP"), iconFgFor(if (p.category == "SECOPS") "SEC" else "APP")), LinearLayout.LayoutParams(dp(28), dp(28)))
            val info = vcol().apply { setPadding(dp(10), 0, 0, 0) }
            info.addView(tv("${p.name} · v${p.version}", 12f, fg, medium = true))
            info.addView(tv(p.description, 10.5f, muted))
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }

    // ---- 17. Settings ----
    private fun buildSettings() {
        val themeCard = windowCard("Appearance", "Kali-Dark, Minimal Light, Purple & Monochrome")
        OsTheme.entries.forEach { th ->
            fullBtn(themeCard, th.displayName, primary = ctrl.kernel.theme == th) {
                ctrl.kernel.setTheme(th, "phone")
                ctrl.sendCommand(CommandType.SET_THEME, mapOf("theme" to th.id))
                render()
            }
        }
        val acct = windowCard("Account", "${AnishProtocol.OWNER_NAME}  ·  ${AnishProtocol.ORG_NAME}\n$authStatus")
        val em = input(acct, "Email", cachedEmail)
        val pw = input(acct, "Password", "", password = true)
        fullBtn(acct, "Sign In", primary = true) {
            executor.execute {
                try {
                    val ses = auth.signIn(em.text.toString().trim(), pw.text.toString())
                    runOnUiThread { authStatus = "Signed in as ${ses.email}"; render() }
                } catch (e: Exception) {
                    runOnUiThread { authStatus = "Error: ${e.message}"; render() }
                }
            }
        }
        fullBtn(acct, "Sign Out") {
            executor.execute { auth.signOut(); runOnUiThread { cachedEmail = ""; authStatus = "Signed out"; render() } }
        }
    }
}
