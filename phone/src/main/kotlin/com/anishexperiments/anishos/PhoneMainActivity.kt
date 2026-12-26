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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anishexperiments.anishos.kernel.CalcEngine
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.AppPackageManifest
import com.anishexperiments.anishos.protocol.Capability
import com.anishexperiments.anishos.protocol.CommandAck
import com.anishexperiments.anishos.protocol.CommandType
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RunLevel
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
 * AnishOS v2.0 Mother Phone OS — clean Linux TTY / tiling-WM desktop hosting
 * 17 standalone native apps (Terminal, SysMon, Files, Trash, Gallery, Browser,
 * Editor, Notes, Calc, Clock, NetProbe, VulnAudit, CryptoLab, AuditLog,
 * WatchCtrl, Packages, Settings) + HMAC-SHA256 Watch hypervisor control.
 */
class PhoneMainActivity : Activity(), PhoneOsController.Observer {
    // Classic Linux dark charcoal palette (zero neon-blue wash)
    private val bg = Color.rgb(13, 17, 23)
    private val barBg = Color.rgb(10, 13, 18)
    private val panelBg = Color.rgb(17, 22, 29)
    private val surfaceBg = Color.rgb(22, 27, 34)
    private val borderCol = Color.rgb(48, 54, 61)
    private val fg = Color.rgb(230, 237, 243)
    private val muted = Color.rgb(139, 148, 158)
    private val red = Color.rgb(248, 81, 73)
    private val amber = Color.rgb(210, 153, 34)

    private val pickImageReq = 91
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var sessionStore: SecureSessionStore
    private lateinit var auth: PhoneAuthRepository
    private lateinit var outerRoot: LinearLayout
    private lateinit var topBarTitle: TextView
    private lateinit var topBarRight: TextView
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
    private var netOutput = "Authorized TCP service discovery (max 64 ports). Enter target and run probe."
    private var vulnTarget = "anishkushwaha.co.in"
    private var vulnOutput = "Run Local Host Posture or audit an authorized URL/host."
    private var cryptoOutput = "Offline SHA-256/512/MD5, Base64/Hex/URL, JWT, Entropy & TOTP."
    private var calcExpr = "(0xFF * 4) + 2"
    private var calcOut = CalcEngine.formatProgrammer(1022.0)
    private var selectedGalleryFile: File? = null
    private var focusSec = 25 * 60L
    private var focusRunning = false
    private var focusTimer: CountDownTimer? = null
    private var authStatus = "Checking session…"
    private var cachedEmail = ""
    private var watchTab = "twin"

    private val shellLines = ArrayList<String>().apply {
        add("AnishOS ${AnishProtocol.OS_VERSION} (${AnishProtocol.OS_CODENAME}) — anish@phone")
        add("Type 'help' for Linux shell, 'trash', 'calc', or 'sec help'.")
    }

    private val ctrl get() = PhoneOsController
    private val accent get() = Color.parseColor(ctrl.kernel.theme.accentHex)

    private data class AppTile(val id: String, val glyph: String, val label: String, val group: String)

    private val appGrid = listOf(
        AppTile("terminal", ">_", "Terminal", "SYS"),
        AppTile("sysmon", "##", "SysMon", "SYS"),
        AppTile("files", "[]", "Files", "SYS"),
        AppTile("trash", "XX", "Trash", "SYS"),
        AppTile("gallery", "<>", "Gallery", "APP"),
        AppTile("browser", "@@", "Browser", "APP"),
        AppTile("editor", "ed", "Editor", "APP"),
        AppTile("notes", "nt", "Notes", "APP"),
        AppTile("calc", "+=", "Calc", "APP"),
        AppTile("clock", "00", "Clock", "APP"),
        AppTile("netprobe", "np", "NetProbe", "SEC"),
        AppTile("vulnaudit", "va", "VulnAudit", "SEC"),
        AppTile("cryptolab", "cr", "CryptoLab", "SEC"),
        AppTile("auditlog", "au", "AuditLog", "SEC"),
        AppTile("watchctrl", "wc", "WatchCtrl", "OS"),
        AppTile("apkg", "pk", "Packages", "OS"),
        AppTile("settings", "::", "Settings", "OS")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ctrl.ensureStarted(this)
        ctrl.addObserver(this)
        sessionStore = SecureSessionStore(this)
        auth = PhoneAuthRepository(sessionStore)

        window.statusBarColor = barBg
        window.navigationBarColor = barBg

        outerRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            // Proper Android 15 edge-to-edge WindowInsets so nothing clips under status/nav bars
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

        // Top window chrome bar
        val topBar = hrow().apply {
            setBackgroundColor(barBg)
            setPadding(dp(14), dp(11), dp(14), dp(11))
        }
        topBarTitle = tv("anish@phone:~", 13f, accent, true).apply {
            setOnClickListener { openApp("home") }
        }
        topBarRight = tv("", 11f, muted)
        topBar.addView(topBarTitle, LinearLayout.LayoutParams(0, -2, 1f))
        topBar.addView(topBarRight)
        outerRoot.addView(topBar)
        outerRoot.addView(View(this).apply { setBackgroundColor(borderCol) }, LinearLayout.LayoutParams(-1, dp(1)))

        pageScroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(bg)
            setPadding(dp(12), dp(12), dp(12), dp(16))
        }
        mount = vcol()
        pageScroll.addView(mount)
        outerRoot.addView(pageScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Bottom Linux taskbar dock
        outerRoot.addView(View(this).apply { setBackgroundColor(borderCol) }, LinearLayout.LayoutParams(-1, dp(1)))
        dock = hrow().apply {
            setBackgroundColor(barBg)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        outerRoot.addView(dock)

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
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(outFile).use { output -> input.copyTo(output) }
                    }
                    ctrl.kernel.audit.record("gallery", "import", outFile.name)
                    runOnUiThread {
                        selectedGalleryFile = outFile
                        if (currentApp == "gallery") render()
                    }
                }
            }
        }
    }

    override fun onControllerUpdate() = runOnUiThread {
        updateHeader()
        if (currentApp == "watchctrl") render()
    }

    override fun onAckReceived(ack: CommandAck) = runOnUiThread {
        if (currentApp == "terminal") {
            shellLines.add("[WATCH ${if (ack.ok) "OK" else "ERR"}] ${ack.output}")
            while (shellLines.size > 80) shellLines.removeAt(0)
            render()
        }
    }

    private fun refreshAuthAsync() {
        executor.execute {
            val s = auth.currentSession()
            runOnUiThread {
                if (s != null) {
                    cachedEmail = s.email.ifBlank { s.userId.take(8) }
                    authStatus = "Signed in: $cachedEmail"
                } else {
                    cachedEmail = ""
                    authStatus = "Offline (watch pairing still works locally)"
                }
                if (currentApp == "settings" || currentApp == "watchctrl") render()
            }
        }
    }

    private fun openApp(id: String) {
        currentApp = id
        if (ctrl.kernel.getPackage(id) != null) ctrl.kernel.spawnProcess(id, "ui")
        pageScroll.scrollTo(0, 0)
        render()
    }

    private fun updateHeader() {
        val m = ctrl.hal.readMetrics()
        val hhmm = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
        val linked = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE).getBoolean(PhoneDataLayerService.KEY_LINKED, false)
        topBarTitle.setTextColor(accent)
        topBarTitle.text = if (currentApp == "home") "anish@phone:~" else "< $currentApp  |  anish@phone"
        topBarRight.text = "${if (linked) "W:OK" else "W:--"}  BAT:${m.batteryPct}%  $hhmm"
    }

    private fun renderDock() {
        dock.removeAllViews()
        listOf(
            "home" to "Apps",
            "terminal" to "Term",
            "files" to "Files",
            "sysmon" to "htop",
            "watchctrl" to "Watch"
        ).forEach { (id, label) ->
            val active = currentApp == id
            val b = tv(if (active) "[$label]" else label, 11.5f, if (active) accent else muted, active).apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(6))
                background = if (active) box(surfaceBg, accent, 4) else null
                setOnClickListener { openApp(id) }
            }
            dock.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
    }

    private fun render() {
        updateHeader()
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

    // ---- UI primitives ----
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun vcol() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun gap(p: LinearLayout, h: Int) = p.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))
    private fun box(fill: Int = panelBg, stroke: Int = borderCol, r: Int = 5) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); setStroke(dp(1), stroke)
    }

    private fun tv(s: String, size: Float, color: Int = fg, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        typeface = if (bold) Typeface.create("monospace", Typeface.BOLD) else Typeface.MONOSPACE
        includeFontPadding = false
    }

    private fun section(title: String): LinearLayout {
        val c = vcol().apply { background = box(panelBg, borderCol, 5); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        c.addView(tv(title, 10.5f, accent, true))
        gap(c, 7)
        mount.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        return c
    }

    private fun console(parent: LinearLayout, text: String) {
        parent.addView(tv(text, 10.5f, fg).apply {
            background = box(Color.rgb(8, 11, 16), borderCol, 4)
            setPadding(dp(10), dp(9), dp(10), dp(9))
            setTextIsSelectable(true)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }

    private fun input(parent: LinearLayout, hint: String, value: String = "", password: Boolean = false): EditText {
        val e = EditText(this).apply {
            this.hint = hint
            setText(value)
            setHintTextColor(muted)
            setTextColor(fg)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            background = box(Color.rgb(8, 11, 16), borderCol, 4)
            setPadding(dp(10), dp(9), dp(10), dp(9))
        }
        parent.addView(e, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        return e
    }

    private fun btn(label: String, fgCol: Int = fg, fill: Int = surfaceBg, stroke: Int = borderCol, onClick: () -> Unit): TextView =
        tv(label, 11f, fgCol, true).apply {
            gravity = Gravity.CENTER
            background = box(fill, stroke, 4)
            setPadding(dp(10), dp(9), dp(10), dp(9))
            setOnClickListener { onClick() }
        }

    private fun fullBtn(p: LinearLayout, label: String, primary: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
        val col = when { danger -> red; primary -> bg; else -> fg }
        val fill = when { primary -> accent; else -> surfaceBg }
        val stroke = when { danger -> red; primary -> accent; else -> borderCol }
        p.addView(btn(label, col, fill, stroke, onClick), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }

    private fun bar(label: String, pct: Int): String {
        val p = pct.coerceIn(0, 100)
        val n = (p / 5).coerceIn(0, 20)
        return "$label [${"|".repeat(n)}${".".repeat(20 - n)}] ${p.toString().padStart(3)}%"
    }

    // ---- 0. Desktop Home Launcher ----
    private fun buildHome() {
        val m = ctrl.hal.readMetrics()
        val ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        val dskPct = (((m.storageTotalMb - m.storageFreeMb) * 100L) / m.storageTotalMb.coerceAtLeast(1L)).toInt().coerceIn(0, 100)

        val sys = section("SYSTEM STATUS  //  AnishOS ${AnishProtocol.OS_VERSION}")
        console(
            sys,
            "${bar("MEM", ramPct)}  ${m.ramUsedMb}/${m.ramTotalMb}MB\n" +
                "${bar("DSK", dskPct)}  ${m.storageFreeMb}MB free\n" +
                "${bar("BAT", m.batteryPct.coerceAtLeast(0))}\n" +
                "host=${m.hostname}  kern=${m.kernelRelease}\n" +
                "procs=${ctrl.kernel.listProcesses().size}  trash=${ctrl.kernel.vfs.listTrash().size}  ip=${m.localIp}"
        )

        val apps = section("APPLICATIONS (${appGrid.size})")
        appGrid.chunked(3).forEach { chunk ->
            val row = hrow()
            chunk.forEachIndexed { idx, tile ->
                val card = vcol().apply {
                    gravity = Gravity.CENTER
                    background = box(surfaceBg, if (tile.group == "SEC") amber else borderCol, 5)
                    setPadding(dp(6), dp(10), dp(6), dp(10))
                    setOnClickListener { openApp(tile.id) }
                }
                card.addView(tv("[${tile.glyph}]", 13f, if (tile.group == "SEC") amber else accent, true))
                gap(card, 4)
                card.addView(tv(tile.label, 10.5f, fg, true))
                card.addView(tv(tile.group, 8.5f, muted))
                row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (idx < chunk.lastIndex) rightMargin = dp(6)
                })
            }
            repeat(3 - chunk.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(6) })
            }
            apps.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }

    // ---- 1. Terminal ----
    private fun buildTerminal() {
        val c = section("TERMINAL (anish-term)  //  target=$shellTarget")
        val modeRow = hrow()
        modeRow.addView(btn("PHONE", if (shellTarget == "PHONE") bg else fg, if (shellTarget == "PHONE") accent else surfaceBg, accent) { shellTarget = "PHONE"; render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        modeRow.addView(btn("WATCH (RPC)", if (shellTarget == "WATCH") bg else fg, if (shellTarget == "WATCH") accent else surfaceBg, accent) { shellTarget = "WATCH"; render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(modeRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        console(c, shellLines.takeLast(24).joinToString("\n"))
        val cmdIn = input(c, "command (help, ls /, ps, trash list, calc 2+2, sec help)")
        fullBtn(c, "EXECUTE ON $shellTarget", primary = true) {
            val line = cmdIn.text.toString().trim()
            if (line.isBlank()) return@fullBtn
            shellLines.add("[$shellTarget]$ $line")
            if (shellTarget == "PHONE") {
                executor.execute {
                    val out = ctrl.shell.execute(line)
                    runOnUiThread {
                        if (out == "__CLEAR__") shellLines.clear()
                        else if (out.isNotBlank()) shellLines.add(out)
                        while (shellLines.size > 80) shellLines.removeAt(0)
                        render()
                    }
                }
            } else {
                ctrl.sendCommand(CommandType.EXEC_SHELL, mapOf("cmd" to line))
                render()
            }
        }
        val quick = hrow()
        listOf("uname -a", "ps", "ls /", "trash").forEach { q ->
            quick.addView(btn(q.substringBefore(" ")) {
                shellLines.add("[PHONE]$ $q")
                shellLines.add(ctrl.shell.execute(q))
                render()
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) })
        }
        c.addView(quick)
    }

    // ---- 2. SysMon (htop) ----
    private fun buildSysMon() {
        val m = ctrl.hal.readMetrics()
        val ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        val dskPct = (((m.storageTotalMb - m.storageFreeMb) * 100L) / m.storageTotalMb.coerceAtLeast(1L)).toInt().coerceIn(0, 100)
        val c = section("SYSMON (htop)")
        console(
            c,
            "${bar("MEM", ramPct)} ${m.ramUsedMb}/${m.ramTotalMb} MB\n" +
                "${bar("DSK", dskPct)} ${m.storageFreeMb}/${m.storageTotalMb} MB free\n" +
                "${bar("BAT", m.batteryPct.coerceAtLeast(0))}\n" +
                "Model: ${m.deviceModel} (API ${m.androidApi})\n" +
                "Arch : ${m.cpuAbi} x${m.cpuCores}\n" +
                "Kern : ${m.procVersion.take(180)}\n" +
                "Up   : ${ctrl.kernel.uptimeSec()}s (host ${m.hostUptimeSec}s)  IP: ${m.localIp}"
        )
        ctrl.kernel.listProcesses().forEach { p ->
            val r = hrow().apply { background = box(surfaceBg, borderCol, 4); setPadding(dp(8), dp(7), dp(8), dp(7)) }
            r.addView(tv("${p.pid.toString().padEnd(4)} ${p.name.padEnd(11)} ${p.ramMb}M", 11f, if (p.protected) accent else fg), LinearLayout.LayoutParams(0, -2, 1f))
            if (p.protected) r.addView(tv("SYS", 9.5f, muted))
            else r.addView(btn("KILL", red, surfaceBg, red) { ctrl.kernel.killProcess(p.pid, "sysmon"); render() })
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }
        fullBtn(c, "REFRESH", primary = true) { render() }
    }

    // ---- 3. Files (Full CRUD + Search + Soft-delete to Trash) ----
    private fun buildFiles() {
        val c = section("FILES  //  $fmDir")
        if (fmDir != "/") fullBtn(c, ".. parent directory") { fmDir = ctrl.kernel.vfs.normalize("$fmDir/.."); render() }
        val newIn = input(c, "new file or folder name")
        val mkRow = hrow()
        mkRow.addView(btn("+ File", accent) {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) {
                val t = ctrl.kernel.vfs.normalize("$fmDir/$n")
                ctrl.kernel.vfs.write(t, "")
                editorPath = t
                openApp("editor")
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        mkRow.addView(btn("+ Folder", fg) {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) {
                ctrl.kernel.vfs.mkdir("$fmDir/$n")
                render()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(mkRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        ctrl.kernel.vfs.ls(fmDir).forEach { entry ->
            val full = ctrl.kernel.vfs.normalize(if (fmDir == "/") "/$entry" else "$fmDir/$entry")
            val r = hrow().apply { background = box(surfaceBg, borderCol, 4); setPadding(dp(8), dp(7), dp(8), dp(7)) }
            r.addView(tv(entry, 11.5f, if (entry.endsWith("/")) accent else fg).apply {
                setOnClickListener {
                    if (entry.endsWith("/")) { fmDir = full; render() }
                    else { editorPath = full; openApp("editor") }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!entry.endsWith("/")) {
                r.addView(btn("TRASH", red, surfaceBg, red) {
                    ctrl.kernel.vfs.trash(full)
                    render()
                })
            }
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }
    }

    // ---- 4. Recycle Bin / Trash ----
    private fun buildTrash() {
        val items = ctrl.kernel.vfs.listTrash()
        val c = section("RECYCLE BIN  //  ${items.size} item(s)")
        if (items.isEmpty()) console(c, "Trash is empty.\nFiles deleted from Files or `rm` appear here for recovery.")
        else {
            items.forEach { entry ->
                val row = vcol().apply { background = box(surfaceBg, borderCol, 4); setPadding(dp(8), dp(8), dp(8), dp(8)) }
                row.addView(tv(entry.originalPath, 11f, fg, true))
                row.addView(tv("${entry.sizeBytes} bytes", 9.5f, muted))
                gap(row, 5)
                val actions = hrow()
                actions.addView(btn("RESTORE", bg, accent, accent) {
                    ctrl.kernel.vfs.restoreFromTrash(entry.id)
                    render()
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
                actions.addView(btn("DELETE FOREVER", red, surfaceBg, red) {
                    ctrl.kernel.vfs.deleteTrashItem(entry.id)
                    render()
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(actions)
                c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            }
            fullBtn(c, "EMPTY TRASH (${items.size})", danger = true) {
                ctrl.kernel.vfs.emptyTrash()
                render()
            }
        }
    }

    // ---- 5. Gallery ----
    private fun buildGallery() {
        val c = section("GALLERY  //  /home/anish/Pictures")
        fullBtn(c, "+ Import Image from Device", primary = true) {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
            startActivityForResult(intent, pickImageReq)
        }
        val picDir = File(filesDir, "pictures").apply { mkdirs() }
        val images = picDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (images.isEmpty()) {
            val bmp = Bitmap.createBitmap(480, 220, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.rgb(13, 17, 23))
            val p = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; color = accent; textSize = 30f }
            canvas.drawText("AnishOS Gallery", 28f, 76f, p)
            p.color = fg; p.textSize = 18f
            canvas.drawText("kernel: ${ctrl.hal.readMetrics().kernelRelease}", 28f, 120f, p)
            canvas.drawText("Import photos to inspect SHA-256 & dimensions.", 28f, 158f, p)
            c.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true })
            gap(c, 6)
            console(c, "No photos imported yet.")
        } else {
            val active = selectedGalleryFile?.takeIf { it.exists() } ?: images.first()
            val bmp = BitmapFactory.decodeFile(active.absolutePath)
            if (bmp != null) {
                c.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true })
                gap(c, 6)
                val sha = MessageDigest.getInstance("SHA-256").digest(active.readBytes()).joinToString("") { "%02x".format(it) }.take(24)
                console(c, "File: ${active.name}\nDims: ${bmp.width}x${bmp.height}\nSize: ${active.length() / 1024} KB\nSHA : $sha...")
            }
            fullBtn(c, "Delete Image", danger = true) {
                active.delete()
                selectedGalleryFile = null
                render()
            }
            images.forEach { f ->
                fullBtn(c, f.name) { selectedGalleryFile = f; render() }
            }
        }
    }

    // ---- 6. Browser (Real WebView) ----
    @SuppressLint("SetJavaScriptEnabled")
    private fun buildBrowser() {
        val c = section("BROWSER  //  Embedded WebView")
        val urlIn = input(c, "https://...", browserUrl)
        val web = WebView(this).apply {
            settings.javaScriptEnabled = browserJsEnabled
            settings.domStorageEnabled = browserJsEnabled
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            setBackgroundColor(panelBg)
        }
        val row = hrow()
        row.addView(btn("GO", bg, accent, accent) {
            val raw = urlIn.text.toString().trim()
            if (raw.isNotEmpty()) {
                browserUrl = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
                ctrl.kernel.vfs.append("/home/anish/.history", browserUrl)
                web.loadUrl(browserUrl)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        row.addView(btn("<") { if (web.canGoBack()) web.goBack() }, LinearLayout.LayoutParams(dp(44), -2).apply { rightMargin = dp(4) })
        row.addView(btn(">") { if (web.canGoForward()) web.goForward() }, LinearLayout.LayoutParams(dp(44), -2).apply { rightMargin = dp(4) })
        row.addView(btn(if (browserJsEnabled) "JS:ON" else "JS:OFF") { browserJsEnabled = !browserJsEnabled; render() }, LinearLayout.LayoutParams(dp(64), -2))
        c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        fullBtn(c, "Send URL to VulnAudit") { vulnTarget = urlIn.text.toString(); openApp("vulnaudit") }
        c.addView(web, LinearLayout.LayoutParams(-1, dp(380)).apply { bottomMargin = dp(8) })
        web.loadUrl(browserUrl)

        val bm = ctrl.kernel.vfs.read("/home/anish/.bookmarks").getOrNull().orEmpty()
        bm.lines().filter { it.contains("|") }.forEach { line ->
            val (name, url) = line.split("|", limit = 2)
            fullBtn(c, "Bookmark: $name") { browserUrl = url; render() }
        }
    }

    // ---- 7. Text & Script Editor (nano) ----
    private fun buildEditor() {
        val c = section("EDITOR (nano)  //  $editorPath")
        val content = ctrl.kernel.vfs.read(editorPath).getOrElse { "" }
        val edit = EditText(this).apply {
            setText(content)
            setTextColor(fg)
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP
            minLines = 10
            background = box(Color.rgb(8, 11, 16), borderCol, 4)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        c.addView(edit, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        fullBtn(c, "SAVE FILE", primary = true) {
            ctrl.kernel.vfs.write(editorPath, edit.text.toString())
                .onSuccess { ctrl.logIpc("Saved $editorPath"); render() }
                .onFailure { ctrl.logIpc("Save error: ${it.message}") }
        }
        if (editorPath.endsWith(".sh")) fullBtn(c, "RUN AS SHELL SCRIPT") {
            shellLines.add("[PHONE]$ sh $editorPath")
            shellLines.add(ctrl.shell.execute("sh $editorPath"))
            openApp("terminal")
        }
        fullBtn(c, "Back to Files") { openApp("files") }
    }

    // ---- 8. Notes ----
    private fun buildNotes() {
        val c = section("NOTES  //  /home/anish/Notes")
        val titleIn = input(c, "note title")
        fullBtn(c, "+ Create Note", primary = true) {
            val t = titleIn.text.toString().trim().ifEmpty { "note_${System.currentTimeMillis() % 999}" }
            editorPath = "/home/anish/Notes/${t.removeSuffix(".md")}.md"
            ctrl.kernel.vfs.write(editorPath, "# $t\n")
            openApp("editor")
        }
        ctrl.kernel.vfs.ls("/home/anish/Notes").forEach { f ->
            fullBtn(c, f) { editorPath = "/home/anish/Notes/$f"; openApp("editor") }
        }
    }

    // ---- 9. Programmer Calc ----
    private fun buildCalc() {
        val c = section("CALC (bc)  //  DEC / HEX / BIN")
        val exprIn = input(c, "e.g. (0xFF * 4) + 2 or 0b1010 * 3", calcExpr)
        fullBtn(c, "EVALUATE", primary = true) {
            calcExpr = exprIn.text.toString()
            calcOut = CalcEngine.evaluate(calcExpr).fold({ CalcEngine.formatProgrammer(it) }, { "error: ${it.message}" })
            render()
        }
        console(c, calcOut)
    }

    // ---- 10. Clock / Focus ----
    private fun buildClock() {
        val c = section("CLOCK / FOCUS TIMER")
        val now = SimpleDateFormat("yyyy-MM-dd  HH:mm:ss", Locale.ROOT).format(Date())
        val fm = "%02d:%02d".format(Locale.ROOT, focusSec / 60, focusSec % 60)
        console(c, "SYSTEM: $now\nFOCUS : $fm (${if (focusRunning) "RUNNING" else "IDLE"})")
        fullBtn(c, if (focusRunning) "PAUSE" else "START 25 MIN", primary = true) {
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
        fullBtn(c, "RESET 25m") { focusTimer?.cancel(); focusRunning = false; focusSec = 25 * 60L; render() }
    }

    // ---- 11. NetProbe (Standalone Authorized Discovery App) ----
    private fun buildNetProbe() {
        val c = section("NETPROBE 2.0  //  Authorized TCP Service Discovery")
        val hostIn = input(c, "Target hostname or IP", netHost)
        val portIn = input(c, "Ports: common | 22,80,443 | 80-90 (max 64)", netPorts)
        val authCb = CheckBox(this).apply {
            text = "Target is owned or explicitly authorized"
            isChecked = netAuthorized
            setTextColor(muted)
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setOnCheckedChangeListener { _, checked -> netAuthorized = checked }
        }
        c.addView(authCb, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        fullBtn(c, "RUN NETPROBE", primary = true) {
            if (!netAuthorized) { netOutput = "Confirm authorization checkbox first."; render(); return@fullBtn }
            netHost = hostIn.text.toString().trim()
            netPorts = portIn.text.toString().trim()
            netOutput = "Probing $netHost ($netPorts)…"
            render()
            executor.execute {
                val res = NetProbeEngine.probeHost(netHost, netPorts)
                ctrl.kernel.audit.record("netprobe", "probe", netHost)
                runOnUiThread { netOutput = res; if (currentApp == "netprobe") render() }
            }
        }
        fullBtn(c, "DNS RESOLVE") {
            netHost = hostIn.text.toString().trim()
            executor.execute {
                val res = NetDiagnostics.resolveDns(netHost)
                runOnUiThread { netOutput = res; if (currentApp == "netprobe") render() }
            }
        }
        console(c, netOutput)
        fullBtn(c, "Send Summary to Watch") {
            ctrl.sendCommand(CommandType.PUSH_ALERT, mapOf("level" to "SEC", "msg" to netOutput.lines().firstOrNull().orEmpty().take(44)))
        }
    }

    // ---- 12. VulnAudit (Standalone Defensive Config & Posture Scanner) ----
    private fun buildVulnAudit() {
        val c = section("VULNAUDIT 2.0  //  Defensive Misconfig & Posture Scanner")
        val targetIn = input(c, "Authorized URL or host", vulnTarget)
        fullBtn(c, "SCAN REMOTE CONFIG (HEADERS / TLS / REDIRECT)", primary = true) {
            vulnTarget = targetIn.text.toString().trim()
            vulnOutput = "Auditing $vulnTarget…"
            render()
            executor.execute {
                val res = VulnAuditEngine.auditRemote(vulnTarget)
                ctrl.kernel.audit.record("vulnaudit", "audit.remote", vulnTarget)
                runOnUiThread { vulnOutput = res; if (currentApp == "vulnaudit") render() }
            }
        }
        fullBtn(c, "AUDIT THIS PHONE HOST POSTURE") {
            val vr = ctrl.kernel.audit.verify()
            val dbg = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            vulnOutput = VulnAuditEngine.auditLocalHost(
                LocalPostureInput(
                    androidApi = Build.VERSION.SDK_INT,
                    securityPatch = Build.VERSION.SECURITY_PATCH,
                    debuggable = dbg,
                    deviceLocked = ctrl.kernel.locked,
                    hmacArmed = ctrl.hasSecret(),
                    auditValid = vr.valid,
                    auditEntries = vr.entries,
                    localIp = ctrl.hal.readMetrics().localIp
                )
            )
            render()
        }
        console(c, vulnOutput)
    }

    // ---- 13. CryptoLab ----
    private fun buildCryptoLab() {
        val c = section("CRYPTOLAB  //  Offline Security Toolkit")
        val dataIn = input(c, "Input text, Base64, Hex, JWT, or Base32 TOTP secret")
        val r1 = hrow()
        r1.addView(btn("SHA-256", accent) { cryptoOutput = CryptoToolkit.hash("sha256", dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r1.addView(btn("SHA-512") { cryptoOutput = CryptoToolkit.hash("sha512", dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r1.addView(btn("MD5") { cryptoOutput = CryptoToolkit.hash("md5", dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r1, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })

        val r2 = hrow()
        r2.addView(btn("B64 ENC") { cryptoOutput = CryptoToolkit.b64Encode(dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r2.addView(btn("B64 DEC") { cryptoOutput = runCatching { CryptoToolkit.b64Decode(dataIn.text.toString()) }.getOrElse { it.message.orEmpty() }; render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r2.addView(btn("HEX ENC") { cryptoOutput = CryptoToolkit.hexEncode(dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r2, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })

        val r3 = hrow()
        r3.addView(btn("JWT") { cryptoOutput = CryptoToolkit.inspectJwt(dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r3.addView(btn("ENTROPY") { cryptoOutput = CryptoToolkit.estimateEntropy(dataIn.text.toString()); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r3.addView(btn("TOTP") {
            cryptoOutput = runCatching {
                val (code, rem) = CryptoToolkit.generateTotp(dataIn.text.toString())
                "TOTP: $code (expires in ${rem}s)"
            }.getOrElse { it.message.orEmpty() }
            render()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r3, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        console(c, cryptoOutput)
    }

    // ---- 14. AuditLog ----
    private fun buildAuditLog() {
        val vr = ctrl.kernel.audit.verify()
        val c = section("AUDITLOG (auditd)  //  SHA-256 Hash Chain")
        console(
            c,
            "INTEGRITY : ${if (vr.valid) "VERIFIED INTACT" else "TAMPER DETECTED"}\n" +
                "ENTRIES   : ${vr.entries}\n" +
                "HEAD HASH : ${vr.headHash}\n\n" +
                ctrl.kernel.audit.recent(14).joinToString("\n")
        )
        fullBtn(c, "RE-VERIFY CHAIN", primary = true) { render() }
    }

    // ---- 15. WatchCtrl (Mother Phone Master Hypervisor) ----
    private fun buildWatchCtrl() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val pending = prefs.getBoolean(PhoneDataLayerService.KEY_PENDING, false)
        val linked = prefs.getBoolean(PhoneDataLayerService.KEY_LINKED, false)
        val tel = ctrl.latestTelemetry

        val c = section("WATCHCTRL  //  Mother Phone Hypervisor")
        val tabs = hrow()
        listOf("twin" to "Twin", "ota" to "OTA", "pair" to "Pair", "ipc" to "IPC").forEach { (id, lbl) ->
            tabs.addView(
                btn(lbl, if (watchTab == id) bg else fg, if (watchTab == id) accent else surfaceBg, if (watchTab == id) accent else borderCol) { watchTab = id; render() },
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) }
            )
        }
        c.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        when (watchTab) {
            "twin" -> {
                console(
                    c,
                    if (tel != null) {
                        "BAT ${tel.batteryPct}%  VIEW ${tel.activeView}  RL ${tel.runLevel.label}\n" +
                            "RAM ${tel.ramUsedMb}/${tel.ramTotalMb}MB  PIDs ${tel.processCount}  PKGs ${tel.installedPkgCount}\n" +
                            "KERN ${tel.hostKernelRelease}  IP ${tel.localIp}\n" +
                            "AUDIT ${tel.auditHeadHash}"
                    } else "Link status: ${if (linked) "PAIRED" else "UNPAIRED"}\nLast: ${ctrl.lastAckLog}"
                )
                fullBtn(c, "PULL TELEMETRY", primary = true) { ctrl.sendCommand(CommandType.REQUEST_TELEMETRY) }
                val r = hrow()
                r.addView(btn("PING") { ctrl.sendCommand(CommandType.PING_HAPTIC) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
                r.addView(btn("LOCK") { ctrl.sendCommand(CommandType.LOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
                r.addView(btn("UNLOCK") { ctrl.sendCommand(CommandType.UNLOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
                val alertIn = input(c, "Alert message", "Check complete")
                fullBtn(c, "PUSH ALERT TO WATCH") {
                    ctrl.sendCommand(CommandType.PUSH_ALERT, mapOf("level" to "SEC", "msg" to alertIn.text.toString()))
                }
                val fileIn = input(c, "Push note -> /vault/note.txt", "Sync from Mother Phone")
                fullBtn(c, "PUSH FILE -> WATCH /vault") {
                    ctrl.sendCommand(CommandType.WRITE_VFS, mapOf("path" to "/vault/from_phone.txt", "content" to fileIn.text.toString()))
                }
                fullBtn(c, "PANIC LOCKDOWN WATCH", danger = true) { ctrl.sendCommand(CommandType.PANIC_LOCKDOWN) }
            }
            "ota" -> {
                ctrl.catalog.forEach { pkg ->
                    fullBtn(c, "Deploy ${pkg.name} v${pkg.version}") {
                        ctrl.sendCommand(CommandType.INSTALL_PKG, mapOf("manifest" to pkg.encode()))
                    }
                }
            }
            "pair" -> {
                console(c, "Linked: $linked | Pending: $pending | HMAC: ${if (ctrl.hasSecret()) "ARMED" else "NONE"}")
                if (pending) fullBtn(c, "ACCEPT WATCH & ARM HMAC", primary = true) { acceptWatch() }
                if (linked) fullBtn(c, "REVOKE WATCH LINK", danger = true) { revokeWatch() }
            }
            "ipc" -> {
                console(c, ctrl.ipcLogs.take(20).joinToString("\n").ifBlank { "No IPC traffic yet." })
                fullBtn(c, "CLEAR LOG") { ctrl.ipcLogs.clear(); render() }
            }
        }
    }

    private fun acceptWatch() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val nodeId = prefs.getString(PhoneDataLayerService.KEY_PENDING_NODE, null) ?: return
        val secret = ctrl.generateAndStoreSecret()
        Wearable.getMessageClient(this)
            .sendMessage(nodeId, PhoneDataLayerService.LINK_ACCEPTED_PATH, secret.toByteArray(Charsets.UTF_8))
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
        ctrl.clearSecret()
        render()
    }

    // ---- 16. Packages ----
    private fun buildPackages() {
        val c = section("PACKAGES (apkg)  //  ${ctrl.kernel.listPackages().size} installed")
        ctrl.kernel.listPackages().forEach { p ->
            console(c, "${p.id.padEnd(10)} v${p.version}  [${p.category}]\n${p.description}")
        }
    }

    // ---- 17. Settings & Supabase Auth ----
    private fun buildSettings() {
        val t = section("APPEARANCE  //  Linux TTY Themes")
        OsTheme.entries.forEach { th ->
            fullBtn(t, "${th.displayName} (${th.id})") {
                ctrl.kernel.setTheme(th, "phone")
                ctrl.sendCommand(CommandType.SET_THEME, mapOf("theme" to th.id))
                render()
            }
        }
        val s = section("ACCOUNT & SECURITY")
        console(s, "Owner: ${AnishProtocol.OWNER_NAME}\nOrg  : ${AnishProtocol.ORG_NAME}\nAuth : $authStatus")
        val em = input(s, "Email", cachedEmail)
        val pw = input(s, "Password", "", password = true)
        fullBtn(s, "SIGN IN (SUPABASE)", primary = true) {
            executor.execute {
                try {
                    val ses = auth.signIn(em.text.toString().trim(), pw.text.toString())
                    runOnUiThread { authStatus = "Signed in: ${ses.email}"; render() }
                } catch (e: Exception) {
                    runOnUiThread { authStatus = "Error: ${e.message}"; render() }
                }
            }
        }
        fullBtn(s, "SIGN OUT") {
            executor.execute { auth.signOut(); runOnUiThread { cachedEmail = ""; authStatus = "Signed out"; render() } }
        }
    }
}
