package com.anishexperiments.anishos

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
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
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anishexperiments.anishos.kernel.AnishShell
import com.anishexperiments.anishos.kernel.CalcEngine
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.CommandAck
import com.anishexperiments.anishos.protocol.CommandType
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RunLevel
import com.anishexperiments.anishos.secops.CryptoToolkit
import com.anishexperiments.anishos.secops.LocalPostureInput
import com.anishexperiments.anishos.secops.NetDiagnostics
import com.anishexperiments.anishos.secops.NetProbeEngine
import com.anishexperiments.anishos.secops.SecurityReference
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
 * AnishOS v2.2 Mother Phone OS — faithful recreation of Anish's ANISH_OS
 * Sovereign Obsidian + Aqua-Teal (#5EF2E8) design, featuring the exact
 * SOVEREIGN MODULES sidebar (docked on wide/landscape screens, slide-out
 * drawer on portrait phones), Dashboard, Cockpit + Neural Audio + Knowledge Scan,
 * all Sovereign life-OS modules, and every real Linux/SecOps app.
 */
class PhoneMainActivity : Activity(), PhoneOsController.Observer {
    private val warnBg = Color.parseColor("#241412")
    private val warnBorder = Color.parseColor("#B54B3F")
    private val warnAccent = Color.parseColor("#E06C4A")
    private val danger = Color.parseColor("#E05252")

    private val pickImageReq = 91
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var sessionStore: SecureSessionStore
    private lateinit var auth: PhoneAuthRepository
    private lateinit var rootFrame: FrameLayout
    private lateinit var wallpaper: KaliWallpaperView
    private lateinit var shellRow: LinearLayout
    private lateinit var dockedSidebar: LinearLayout
    private lateinit var drawerOverlay: FrameLayout
    private lateinit var drawerPanel: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var topBrand: TextView
    private lateinit var topStatus: TextView
    private lateinit var contentMount: LinearLayout
    private lateinit var pageScroll: ScrollView
    private lateinit var terminalHost: FrameLayout
    private lateinit var paletteOverlay: FrameLayout
    private lateinit var palettePanel: LinearLayout

    private var currentScreen = "dashboard"
    private var editingMission = false
    private var shellTarget = "PHONE"
    private var fmDir = "/home/anish"
    private var fileSearch = ""
    private var editorPath = "/home/anish/Notes/checklist.md"
    private var browserUrl = "https://anishkushwaha.co.in"
    private var browserJsEnabled = false
    private var netHost = "anishkushwaha.co.in"
    private var netPorts = "common"
    private var netAuthorized = true
    private var netOutput = "Enter an authorized host/IP and run probe."
    private var vulnTarget = "anishkushwaha.co.in"
    private var vulnOutput = "Audit a remote target or inspect this phone's posture."
    private var cryptoInput = ""
    private var cryptoKey = ""
    private var cryptoOutput = "Offline SHA-256/512, HMAC, B64, Hex, URL, ROT13, JWT, entropy, TOTP & CSPRNG."
    private var activePlaybook = "owasp"
    private var auditFilter = ""
    private var calcExpr = "(0xFF * 4) + 2"
    private var calcOut = CalcEngine.formatProgrammer(1022.0)
    private val calcHistory = ArrayList<String>()
    private var selectedGalleryFile: File? = null
    private var focusSec = 25 * 60L
    private var focusRunning = false
    private var focusTimer: CountDownTimer? = null
    private var authStatus = "Checking session…"
    private var cachedEmail = ""
    private var watchTab = "twin"
    private var clockTextView: TextView? = null
    private var focusTimerLabel: TextView? = null
    private var termScrollView: ScrollView? = null
    private var termOutputView: TextView? = null
    private var termStatusView: TextView? = null
    private var termPromptLabel: TextView? = null
    private var pendingTermScroll = false
    private var termFontSize = 11f
    private var termSearchOpen = false
    private var termFilter = ""
    private val termCmdHistory = ArrayList<String>()
    private var termHistIdx = -1
    private var termDraft = ""
    private var lastImeBottom = 0
    private val clockTick = object : Runnable {
        override fun run() {
            clockTextView?.text = SimpleDateFormat("hh:mm:ss a", Locale.ROOT).format(Date())
            handler.postDelayed(this, 1000L)
        }
    }

    private val shellLines = ArrayList<String>().apply {
        add("┌──(anish㉿anish-os)-[~]")
        add("└─$ Type 'help', 'neofetch', 'tree', 'cal', or 'sec help'.")
    }

    private val ctrl get() = PhoneOsController
    private val isLight get() = ctrl.kernel.theme == OsTheme.MINIMAL_LIGHT
    private val accent get() = Color.parseColor(ctrl.kernel.theme.accentHex)
    private val accentText get() = if (isLight) Color.WHITE else Color.parseColor("#081416")
    private val accentSoft get() = Color.argb(38, Color.red(accent), Color.green(accent), Color.blue(accent))
    private val cardBg get() = if (isLight) Color.WHITE else Color.argb(215, 18, 24, 31)
    private val sidebarBg get() = if (isLight) Color.parseColor("#FFFFFF") else Color.parseColor("#131920")
    private val surfaceBg get() = if (isLight) Color.parseColor("#EDF2F5") else Color.parseColor("#182028")
    private val termBg get() = if (isLight) Color.parseColor("#F5F8FA") else Color.parseColor("#0D1217")
    private val borderCol get() = if (isLight) Color.parseColor("#CFD9DF") else Color.parseColor("#26353D")
    private val borderGlow get() = Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent))
    private val fg get() = if (isLight) Color.parseColor("#11191E") else Color.parseColor("#EDF4F7")
    private val muted get() = if (isLight) Color.parseColor("#5A6B75") else Color.parseColor("#8A99A4")

    private val sovereignNav = listOf(
        "dashboard" to "Dashboard",
        "cockpit" to "Cockpit",
        "habits" to "Habits",
        "goals" to "Goals",
        "missions" to "Missions",
        "projects" to "Projects",
        "knowledge" to "Knowledge",
        "reflections" to "Reflections",
        "notes" to "Notes",
        "finances" to "Finances",
        "analytics" to "Analytics"
    )
    private val systemNav = listOf(
        "terminal" to "Terminal",
        "sysmon" to "Monitor",
        "files" to "Files",
        "trash" to "Trash",
        "gallery" to "Gallery",
        "browser" to "Browser",
        "editor" to "Editor",
        "calc" to "Calc",
        "netprobe" to "NetProbe",
        "vulnaudit" to "VulnAudit",
        "cryptolab" to "CryptoLab",
        "playbooks" to "Playbooks",
        "auditlog" to "Audit Log",
        "watchctrl" to "Watch",
        "apkg" to "Packages",
        "settings" to "Settings"
    )

    private fun isWideScreen(): Boolean = resources.configuration.screenWidthDp >= 640

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ctrl.ensureStarted(this)
        ctrl.addObserver(this)
        sessionStore = SecureSessionStore(this)
        auth = PhoneAuthRepository(sessionStore)
        termFontSize = getSharedPreferences("anishos_ui", MODE_PRIVATE).getFloat("term_font", 11f).coerceIn(9f, 16f)

        rootFrame = FrameLayout(this)
        wallpaper = KaliWallpaperView(this)
        rootFrame.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))

        val insetWrap = FrameLayout(this).apply {
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    val ime = insets.getInsets(WindowInsets.Type.ime())
                    v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
                    if (ime.bottom != lastImeBottom) {
                        lastImeBottom = ime.bottom
                        if (currentScreen == "terminal") {
                            v.post { scrollTerminalToBottom(scrollPage = false) }
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                insets
            }
        }

        shellRow = hrow().apply { gravity = Gravity.FILL_VERTICAL }
        dockedSidebar = vcol().apply {
            setBackgroundColor(sidebarBg)
            visibility = if (isWideScreen()) View.VISIBLE else View.GONE
        }
        shellRow.addView(dockedSidebar, LinearLayout.LayoutParams(dp(218), -1))

        val rightCol = vcol()
        topBar = hrow().apply {
            setPadding(dp(14), dp(12), dp(14), dp(10))
        }
        val menuBtn = tv("≡", 20f, fg, medium = true).apply {
            setPadding(dp(4), 0, dp(12), 0)
            visibility = if (isWideScreen()) View.GONE else View.VISIBLE
            setOnClickListener { openDrawer() }
        }
        topBar.addView(menuBtn)
        val badge = tv("A", 12f, fg, medium = true).apply {
            gravity = Gravity.CENTER
            background = box(accentSoft, borderGlow, 8)
            setOnClickListener { if (!isWideScreen()) openDrawer() else openScreen("dashboard") }
        }
        topBar.addView(badge, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(8) })
        topBrand = tv("ANISH_OS", 13.5f, fg, medium = true)
        topBar.addView(topBrand, LinearLayout.LayoutParams(0, -2, 1f))
        val cmdBtn = tv("⌘", 13f, accent, medium = true).apply {
            gravity = Gravity.CENTER
            background = box(accentSoft, borderGlow, 7)
            setPadding(dp(9), dp(4), dp(9), dp(4))
            setOnClickListener { openCommandPalette() }
        }
        topBar.addView(cmdBtn, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        topStatus = tv("● Optimal", 11f, accent, medium = true)
        topBar.addView(topStatus)
        rightCol.addView(topBar)
        rightCol.addView(View(this).apply { setBackgroundColor(borderCol) }, LinearLayout.LayoutParams(-1, dp(1)))

        pageScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        contentMount = vcol()
        pageScroll.addView(contentMount)
        rightCol.addView(pageScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        terminalHost = FrameLayout(this).apply { visibility = View.GONE }
        rightCol.addView(terminalHost, LinearLayout.LayoutParams(-1, 0, 1f))

        shellRow.addView(rightCol, LinearLayout.LayoutParams(0, -1, 1f))
        insetWrap.addView(shellRow, FrameLayout.LayoutParams(-1, -1))

        // Slide-out drawer overlay for portrait phones
        drawerOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(175, 4, 7, 10))
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        drawerPanel = vcol().apply {
            setBackgroundColor(sidebarBg)
            isClickable = true
        }
        drawerOverlay.addView(drawerPanel, FrameLayout.LayoutParams(dp(250), -1, Gravity.START))
        insetWrap.addView(drawerOverlay, FrameLayout.LayoutParams(-1, -1))

        // Spotlight / Command Palette modal overlay
        paletteOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(190, 4, 7, 10))
            visibility = View.GONE
            setOnClickListener { closeCommandPalette() }
        }
        palettePanel = vcol().apply {
            background = box(sidebarBg, borderGlow, 14)
            setPadding(dp(14), dp(14), dp(14), dp(12))
            isClickable = true
        }
        paletteOverlay.addView(
            palettePanel,
            FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
                topMargin = dp(58); leftMargin = dp(16); rightMargin = dp(16)
            }
        )
        insetWrap.addView(paletteOverlay, FrameLayout.LayoutParams(-1, -1))

        rootFrame.addView(insetWrap, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootFrame)
        handler.post(clockTick)
        refreshAuthAsync()
        render()
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        persist()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(clockTick)
        handler.post(clockTick)
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockTick)
        focusTimer?.cancel()
        NeuralAudioPlayer.stop()
        persist()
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
                    runOnUiThread { selectedGalleryFile = outFile; if (currentScreen == "gallery") render() }
                }
            }
        }
    }

    override fun onControllerUpdate() = runOnUiThread {
        updateChrome()
        if (currentScreen == "watchctrl") render()
    }

    override fun onAckReceived(ack: CommandAck) = runOnUiThread {
        if (currentScreen == "terminal") {
            shellLines.add("[watch ${if (ack.ok) "ok" else "err"}] ${ack.output}")
            while (shellLines.size > 200) shellLines.removeAt(0)
            if (termOutputView != null) {
                refreshTerminalOutput()
                scrollTerminalToBottom(scrollPage = false)
            } else {
                pendingTermScroll = true
                render()
            }
        }
    }

    private fun refreshAuthAsync() {
        executor.execute {
            val s = auth.currentSession()
            runOnUiThread {
                if (s != null) { cachedEmail = s.email.ifBlank { s.userId.take(8) }; authStatus = "Signed in as $cachedEmail" }
                else { cachedEmail = ""; authStatus = "Local mode (offline pairing active)" }
                if (currentScreen == "settings") render()
            }
        }
    }

    private fun openDrawer() {
        buildSidebarContents(drawerPanel)
        drawerOverlay.visibility = View.VISIBLE
    }

    private fun closeDrawer() {
        drawerOverlay.visibility = View.GONE
    }

    private fun closeCommandPalette() {
        if (::paletteOverlay.isInitialized) paletteOverlay.visibility = View.GONE
    }

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        android.widget.Toast.makeText(this, "Copied $label", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun openCommandPalette() {
        closeDrawer()
        palettePanel.removeAllViews()
        val head = hrow()
        head.addView(tv("Command Palette", 13.5f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(outlineBtn("Close") { closeCommandPalette() })
        palettePanel.addView(head, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val qIn = EditText(this).apply {
            hint = "Jump to app, note, theme, or action…"
            setHintTextColor(muted); setTextColor(fg); textSize = 13f; setSingleLine(true)
            background = box(termBg, borderGlow, 8)
            setPadding(dp(11), dp(8), dp(11), dp(8))
        }
        palettePanel.addView(qIn, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val listScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val listCol = vcol()
        listScroll.addView(listCol)
        palettePanel.addView(listScroll, LinearLayout.LayoutParams(-1, dp(290)))

        val items = ArrayList<Pair<String, () -> Unit>>()
        (sovereignNav + systemNav).forEach { (id, lbl) ->
            items.add("Open: $lbl" to { closeCommandPalette(); openScreen(id) })
        }
        items.add("Action: Run neofetch in Terminal" to {
            closeCommandPalette()
            shellLines.add("└─$ neofetch"); shellLines.add(ctrl.shell.execute("neofetch"))
            openScreen("terminal")
        })
        items.add("Action: Verify Audit Chain" to {
            closeCommandPalette()
            val vr = ctrl.kernel.audit.verify()
            android.widget.Toast.makeText(this, if (vr.valid) "Audit Chain INTACT (${vr.entries})" else "TAMPERED!", android.widget.Toast.LENGTH_LONG).show()
            openScreen("auditlog")
        })
        items.add("Action: Generate 24-char Password" to {
            val pw = CryptoToolkit.generatePassword(24, true)
            cryptoOutput = "Generated CSPRNG Password:\n$pw\n\n${CryptoToolkit.estimateEntropy(pw)}"
            copyText("password", pw)
            closeCommandPalette(); openScreen("cryptolab")
        })
        items.add("Action: Ping Watch Haptic" to {
            ctrl.sendCommand(CommandType.PING_HAPTIC)
            closeCommandPalette()
        })
        items.add("Action: Lock Watch" to {
            ctrl.sendCommand(CommandType.LOCK_WATCH)
            closeCommandPalette()
        })
        items.add("Action: Panic Lockdown OS" to {
            ctrl.kernel.setRunLevel(RunLevel.LOCKDOWN, "palette")
            ctrl.sendCommand(CommandType.PANIC_LOCKDOWN)
            closeCommandPalette(); render()
        })
        OsTheme.entries.forEach { th ->
            items.add("Theme: ${th.displayName}" to {
                ctrl.kernel.setTheme(th, "palette")
                ctrl.sendCommand(CommandType.SET_THEME, mapOf("theme" to th.id))
                closeCommandPalette(); render()
            })
        }
        ctrl.kernel.vfs.ls("/home/anish/Notes").forEach { f ->
            items.add("Note: $f" to {
                editorPath = "/home/anish/Notes/$f"
                closeCommandPalette(); openScreen("editor")
            })
        }

        fun rebuild(q: String) {
            listCol.removeAllViews()
            val matches = if (q.isBlank()) items.take(18) else items.filter { it.first.contains(q, ignoreCase = true) }.take(20)
            if (matches.isEmpty()) {
                listCol.addView(tv("No matching commands.", 11.5f, muted))
                return
            }
            matches.forEach { (label, act) ->
                val row = tv(label, 12f, if (label.startsWith("Action:")) accent else fg).apply {
                    background = box(surfaceBg, borderCol, 8)
                    setPadding(dp(11), dp(9), dp(11), dp(9))
                    setOnClickListener { act() }
                }
                listCol.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            }
        }
        rebuild("")
        qIn.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { rebuild(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) {}
        })
        paletteOverlay.visibility = View.VISIBLE
        qIn.requestFocus()
    }

    private fun openScreen(id: String) {
        currentScreen = id
        editingMission = false
        closeDrawer()
        closeCommandPalette()
        if (ctrl.kernel.getPackage(id) != null) ctrl.kernel.spawnProcess(id, "ui")
        if (id == "terminal") pendingTermScroll = true else pageScroll.scrollTo(0, 0)
        render()
    }

    private fun persist() = ctrl.persistVfs()

    private fun updateChrome() {
        wallpaper.lightMode = isLight
        wallpaper.accentColor = accent
        dockedSidebar.setBackgroundColor(sidebarBg)
        drawerPanel.setBackgroundColor(sidebarBg)
        topBar.setBackgroundColor(if (isLight) Color.argb(230, 255, 255, 255) else Color.argb(190, 15, 20, 25))
        topBrand.setTextColor(fg)
        topStatus.setTextColor(accent)
        val linked = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE).getBoolean(PhoneDataLayerService.KEY_LINKED, false)
        topStatus.text = if (linked) "● Optimal · Watch" else "● Optimal"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                if (isLight) android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            )
        }
    }

    private fun buildSidebarContents(target: LinearLayout) {
        target.removeAllViews()
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; setPadding(dp(12), dp(16), dp(12), dp(12)) }
        val col = vcol()

        // Header emblem: A | ANISH_OS | v2.2 :: STABLE
        val head = hrow().apply { setPadding(dp(4), 0, dp(4), dp(16)) }
        val emblem = tv("A", 16f, fg, medium = true).apply {
            gravity = Gravity.CENTER; background = box(accentSoft, borderGlow, 10)
        }
        head.addView(emblem, LinearLayout.LayoutParams(dp(38), dp(38)))
        val titles = vcol().apply { setPadding(dp(10), 0, 0, 0) }
        titles.addView(tv("ANISH_OS", 14.5f, fg, medium = true))
        titles.addView(tv("v${AnishProtocol.OS_VERSION} :: STABLE", 9.5f, muted, mono = true))
        head.addView(titles)
        col.addView(head)

        col.addView(tv("SOVEREIGN MODULES", 9.5f, muted, medium = true).apply { setPadding(dp(8), dp(2), 0, dp(6)) })
        sovereignNav.forEach { (id, label) -> col.addView(sidebarRow(id, label)) }

        gap(col, 14)
        col.addView(tv("SYSTEM & SECOPS", 9.5f, muted, medium = true).apply { setPadding(dp(8), dp(2), 0, dp(6)) })
        systemNav.forEach { (id, label) -> col.addView(sidebarRow(id, label)) }

        scroll.addView(col)
        target.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        target.addView(View(this).apply { setBackgroundColor(borderCol) }, LinearLayout.LayoutParams(-1, dp(1)))
        target.addView(
            tv("REPROGRAMMER ID: 09-BX-BH", 9f, muted, mono = true).apply { setPadding(dp(16), dp(10), dp(16), dp(14)) }
        )
    }

    private fun sidebarRow(id: String, label: String): LinearLayout {
        val active = currentScreen == id
        val row = hrow().apply {
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = if (active) box(accentSoft, borderGlow, 18) else null
            setOnClickListener { openScreen(id) }
        }
        if (active) {
            val pill = View(this).apply { background = box(accent, accent, 3) }
            row.addView(pill, LinearLayout.LayoutParams(dp(3), dp(15)).apply { rightMargin = dp(8) })
        }
        row.addView(OsIconView(this, id, Color.TRANSPARENT, if (active) accent else muted), LinearLayout.LayoutParams(dp(18), dp(18)))
        row.addView(tv("   $label", 12.5f, if (active) accent else fg, medium = active))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
        }
    }

    private fun render() {
        updateChrome()
        if (isWideScreen()) buildSidebarContents(dockedSidebar)
        clockTextView = null
        focusTimerLabel = null
        termScrollView = null
        termOutputView = null
        termStatusView = null
        termPromptLabel = null
        if (currentScreen == "terminal") {
            pageScroll.visibility = View.GONE
            terminalHost.visibility = View.VISIBLE
            terminalHost.removeAllViews()
            buildTerminal()
            return
        }
        terminalHost.visibility = View.GONE
        terminalHost.removeAllViews()
        pageScroll.visibility = View.VISIBLE
        contentMount.removeAllViews()
        when (currentScreen) {
            "dashboard" -> buildDashboard()
            "cockpit" -> buildCockpit()
            "habits" -> buildHabits()
            "goals" -> buildGoals()
            "missions" -> buildMissions()
            "projects" -> buildProjects()
            "knowledge" -> buildNotes("Knowledge Vault")
            "reflections" -> buildReflections()
            "notes" -> buildNotes("Notes")
            "finances" -> buildFinances()
            "analytics" -> buildAnalytics()
            "terminal" -> buildTerminal()
            "sysmon" -> buildSysMon()
            "files" -> buildFiles()
            "trash" -> buildTrash()
            "gallery" -> buildGallery()
            "browser" -> buildBrowser()
            "editor" -> buildEditor()
            "calc" -> buildCalc()
            "netprobe" -> buildNetProbe()
            "vulnaudit" -> buildVulnAudit()
            "cryptolab" -> buildCryptoLab()
            "playbooks" -> buildPlaybooks()
            "auditlog" -> buildAuditLog()
            "watchctrl" -> buildWatchCtrl()
            "apkg" -> buildPackages()
            "settings" -> buildSettings()
            else -> buildDashboard()
        }
    }

    // ---- UI helpers ----
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun vcol() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun gap(p: LinearLayout, h: Int) = p.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))
    private fun box(fill: Int = cardBg, stroke: Int = borderCol, r: Int = 12) = GradientDrawable().apply {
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

    private fun card(title: String? = null, borderOverride: Int = borderCol, fillOverride: Int = cardBg): LinearLayout {
        val c = vcol().apply {
            background = box(fillOverride, borderOverride, 12)
            setPadding(dp(15), dp(14), dp(15), dp(14))
        }
        title?.let {
            c.addView(tv(it, 13.5f, fg, medium = true))
            gap(c, 8)
        }
        contentMount.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        return c
    }

    private fun codeBlock(p: LinearLayout, text: String) {
        p.addView(tv(text, 11f, fg, mono = true).apply {
            background = box(termBg, borderCol, 8)
            setPadding(dp(11), dp(10), dp(11), dp(10))
            setTextIsSelectable(true)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    private fun input(p: LinearLayout, hint: String, value: String = "", password: Boolean = false): EditText {
        val e = EditText(this).apply {
            this.hint = hint; setText(value); setHintTextColor(muted); setTextColor(fg)
            textSize = 13f; setSingleLine(true)
            inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            background = box(termBg, borderCol, 8)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        p.addView(e, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        return e
    }

    private fun solidBtn(label: String, onClick: () -> Unit): TextView = tv(label, 12f, accentText, medium = true).apply {
        gravity = Gravity.CENTER; background = box(accent, accent, 8)
        setPadding(dp(14), dp(9), dp(14), dp(9)); setOnClickListener { onClick() }
    }

    private fun outlineBtn(label: String, stroke: Int = borderCol, textCol: Int = fg, onClick: () -> Unit): TextView =
        tv(label, 11.5f, textCol, medium = true).apply {
            gravity = Gravity.CENTER; background = box(Color.TRANSPARENT, stroke, 8)
            setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { onClick() }
        }

    private fun fullBtn(p: LinearLayout, label: String, primary: Boolean = false, dangerBtn: Boolean = false, onClick: () -> Unit) {
        val v = when {
            primary -> solidBtn(label, onClick)
            dangerBtn -> outlineBtn(label, danger, danger, onClick)
            else -> outlineBtn(label, borderCol, fg, onClick)
        }
        p.addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
    }

    private fun gauge(p: LinearLayout, label: String, valueText: String, pct: Int) {
        val row = hrow()
        row.addView(tv(label, 12f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(tv(valueText, 11f, muted))
        p.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        val g = BarGaugeView(this).apply { percent = pct; barColor = accent; trackColor = Color.parseColor("#243138") }
        p.addView(g, LinearLayout.LayoutParams(-1, dp(6)).apply { bottomMargin = dp(9) })
    }

    // ---- 1. DASHBOARD (matches Photo 1!) ----
    private fun buildDashboard() {
        val dateStr = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.ROOT).format(Date())
        contentMount.addView(tv("Welcome, Anish.", 28f, accent, medium = true))
        gap(contentMount, 4)
        val sub = hrow()
        sub.addView(tv("● System status: Optimal", 12.5f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        sub.addView(tv(dateStr, 10.5f, muted))
        contentMount.addView(sub)
        gap(contentMount, 14)

        // Live System Warning banner driven by real kernel/security posture
        val mission = ctrl.kernel.sovereign.getDailyMission()
        val auditOk = ctrl.kernel.audit.verify().valid
        val warningText = when {
            !auditOk -> "AuditChain integrity check FAILED. Inspect Audit Log immediately."
            ctrl.kernel.isDefaultPin() -> "Default vault PIN detected. Change PIN in Settings or Watch."
            !ctrl.hasSecret() -> "Watch HMAC link not armed. Pair your watch in Watch Controller."
            mission.isEmpty() -> "System drifting toward entropy. Take immediate action to restore order."
            else -> "Active mission engaged. HMAC link & AuditChain integrity verified."
        }
        val warnCard = hrow().apply {
            background = box(warnBg, warnBorder, 10)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener { openScreen(if (!auditOk) "auditlog" else if (!ctrl.hasSecret()) "watchctrl" else "vulnaudit") }
        }
        val iconBox = FrameLayout(this).apply { background = box(Color.parseColor("#3B1C18"), warnAccent, 8) }
        iconBox.addView(OsIconView(this, "warn", Color.TRANSPARENT, warnAccent), FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
        warnCard.addView(iconBox, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(12) })
        val wc = vcol()
        wc.addView(tv("SYSTEM WARNING", 11.5f, warnAccent, medium = true))
        wc.addView(tv(warningText, 11.5f, fg))
        warnCard.addView(wc, LinearLayout.LayoutParams(0, -2, 1f))
        contentMount.addView(warnCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // Daily Mission card
        val mc = card(borderOverride = borderGlow)
        val mh = hrow()
        mh.addView(OsIconView(this, "missions", Color.TRANSPARENT, accent), LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(7) })
        mh.addView(tv("Daily Mission", 14f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        mh.addView(outlineBtn("Configure", borderCol, fg) { editingMission = !editingMission; render() })
        mc.addView(mh)
        gap(mc, 14)

        if (editingMission) {
            val mIn = input(mc, "Define your primary mission for today…", mission)
            fullBtn(mc, "Save Mission", primary = true) {
                ctrl.kernel.sovereign.setDailyMission(mIn.text.toString()); persist()
                editingMission = false; render()
            }
        } else if (mission.isEmpty()) {
            val center = vcol().apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10)) }
            center.addView(tv("No mission defined for today.", 12.5f, muted))
            gap(center, 12)
            center.addView(solidBtn("Initialize Mission") { editingMission = true; render() })
            mc.addView(center)
        } else {
            mc.addView(tv(mission, 14.5f, fg, medium = true))
            gap(mc, 8)
            mc.addView(outlineBtn("Open Cockpit", borderGlow, accent) { openScreen("cockpit") })
        }

        // Active Goals card
        val goals = ctrl.kernel.sovereign.getGoals()
        val gc = card()
        val gh = hrow()
        gh.addView(OsIconView(this, "goals", Color.TRANSPARENT, accent), LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(7) })
        gh.addView(tv("Active Goals", 14f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        gh.addView(tv("Manage ›", 11f, muted).apply { setOnClickListener { openScreen("goals") } })
        gc.addView(gh)
        gap(gc, 12)
        goals.take(3).forEach { g ->
            val gr = hrow()
            gr.addView(tv(g.title, 12f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
            gr.addView(tv(g.priority, 10f, accent, medium = true).apply {
                background = box(accentSoft, borderGlow, 10); setPadding(dp(8), dp(2), dp(8), dp(2))
            })
            gc.addView(gr, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            val bar = BarGaugeView(this).apply { percent = g.progress; barColor = accent; trackColor = Color.parseColor("#243138") }
            gc.addView(bar, LinearLayout.LayoutParams(-1, dp(5)).apply { bottomMargin = dp(10) })
        }

        // Quote banner
        val qc = vcol().apply {
            gravity = Gravity.CENTER
            background = box(if (isLight) Color.WHITE else Color.argb(180, 18, 24, 31), borderCol, 12)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        qc.addView(tv("\"${AnishProtocol.SIGNATURE_QUOTE}\"", 13f, fg).apply {
            typeface = Typeface.create("sans-serif", Typeface.ITALIC)
            gravity = Gravity.CENTER
        })
        contentMount.addView(qc)
    }

    // ---- 2. COCKPIT (matches Photo 2!) ----
    private fun buildCockpit() {
        val m = ctrl.hal.readMetrics()
        val head = hrow()
        val left = vcol()
        left.addView(tv("COCKPIT_V2.2", 24f, accent, medium = true))
        left.addView(tv("ADVANCED WORKSPACE ENVIRONMENT", 9.5f, muted, mono = true))
        head.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        val right = vcol().apply { gravity = Gravity.END }
        clockTextView = tv(SimpleDateFormat("hh:mm:ss a", Locale.ROOT).format(Date()), 15f, accent, medium = true, mono = true)
        right.addView(clockTextView)
        right.addView(tv(SimpleDateFormat("EEEE, MMM d, yyyy", Locale.ROOT).format(Date()).uppercase(Locale.ROOT), 8.5f, muted, mono = true))
        head.addView(right)
        contentMount.addView(head, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // Atmosphere / Live System card
        val atm = card()
        atm.addView(tv("ATMOSPHERE & TELEMETRY", 10f, muted, medium = true, mono = true))
        gap(atm, 8)
        val aRow1 = hrow()
        aRow1.addView(tv("BAT  ${m.batteryPct}%", 14f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
        aRow1.addView(tv("RAM  ${m.ramUsedMb}/${m.ramTotalMb}MB", 12f, accent, mono = true))
        atm.addView(aRow1)
        gap(atm, 6)
        val aRow2 = hrow()
        aRow2.addView(tv("DISK  ${m.storageFreeMb} MB free", 11.5f, muted), LinearLayout.LayoutParams(0, -2, 1f))
        aRow2.addView(tv("IP  ${m.localIp}", 11.5f, muted, mono = true))
        atm.addView(aRow2)

        // Focus Engine card
        val fc = card()
        fc.addView(tv("FOCUS ENGINE", 10f, muted, medium = true, mono = true))
        gap(fc, 8)
        val fCenter = vcol().apply { gravity = Gravity.CENTER }
        focusTimerLabel = tv("%02d:%02d".format(Locale.ROOT, focusSec / 60, focusSec % 60), 34f, accent, medium = true, mono = true)
        fCenter.addView(focusTimerLabel)
        gap(fCenter, 10)
        val fBtns = hrow()
        fBtns.addView(outlineBtn(if (focusRunning) "PAUSE" else "ENGAGE", fg, fg) { toggleFocus() }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(10) })
        fBtns.addView(tv("RESET", 11.5f, muted, medium = true).apply {
            setOnClickListener { focusTimer?.cancel(); focusRunning = false; focusSec = 25 * 60L; render() }
        })
        fCenter.addView(fBtns)
        fc.addView(fCenter)

        // Task Relay card
        val tc = card()
        tc.addView(tv("TASK RELAY", 10f, muted, medium = true, mono = true))
        gap(tc, 8)
        val taskIn = input(tc, "Queue task…")
        fullBtn(tc, "Queue Task", primary = true) {
            ctrl.kernel.sovereign.addTask(taskIn.text.toString()); persist(); render()
        }
        ctrl.kernel.sovereign.getTasks().take(4).forEach { task ->
            val tr = hrow().apply { setPadding(0, dp(4), 0, dp(4)) }
            val cb = CheckBox(this).apply {
                text = task.title; isChecked = task.done
                setTextColor(if (task.done) muted else fg); textSize = 12f
                setOnCheckedChangeListener { _, _ -> ctrl.kernel.sovereign.toggleTask(task.id); persist(); render() }
            }
            tr.addView(cb, LinearLayout.LayoutParams(0, -2, 1f))
            tr.addView(tv("×", 15f, muted).apply { setOnClickListener { ctrl.kernel.sovereign.removeTask(task.id); persist(); render() } })
            tc.addView(tr)
        }

        // Neural Audio card (real offline AudioTrack synth!)
        val na = card()
        na.addView(tv("NEURAL AUDIO", 10f, muted, medium = true, mono = true))
        gap(na, 8)
        listOf("CYBER_RAIN" to "DATA_STREAM", "DEEP_SPACE" to "LOFI_VOID").forEach { (a, b) ->
            val nr = hrow()
            listOf(a, b).forEachIndexed { idx, track ->
                val playing = NeuralAudioPlayer.activeTrack == track
                nr.addView(
                    outlineBtn(if (playing) "■ $track" else "♪ $track", if (playing) accent else fg, if (playing) accent else fg) {
                        NeuralAudioPlayer.toggle(track); render()
                    },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { if (idx == 0) rightMargin = dp(8) }
                )
            }
            na.addView(nr, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }

        // Knowledge Scan card
        val ks = card()
        ks.addView(tv("KNOWLEDGE SCAN", 10f, muted, medium = true, mono = true))
        gap(ks, 8)
        val sr = hrow()
        val qIn = EditText(this).apply {
            hint = "Search global data…"; setHintTextColor(muted); setTextColor(fg); textSize = 12.5f
            setSingleLine(true); background = box(termBg, borderCol, 8); setPadding(dp(11), dp(9), dp(11), dp(9))
        }
        sr.addView(qIn, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) })
        sr.addView(solidBtn("GO") {
            val q = qIn.text.toString().trim()
            if (q.isNotEmpty()) { browserUrl = "https://duckduckgo.com/?q=${Uri.encode(q)}"; openScreen("browser") }
        })
        ks.addView(sr)
        gap(ks, 8)
        val chipsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chipsRow = hrow()
        listOf("Physics", "Cosmology", "PenTesting", "AI", "Quantum").forEach { topic ->
            chipsRow.addView(
                tv(topic, 10.5f, accent, medium = true).apply {
                    background = box(accentSoft, borderGlow, 8); setPadding(dp(9), dp(5), dp(9), dp(5))
                    setOnClickListener { browserUrl = "https://duckduckgo.com/?q=${Uri.encode(topic)}"; openScreen("browser") }
                },
                LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }
            )
        }
        chipsScroll.addView(chipsRow)
        ks.addView(chipsScroll)

        // Quick Launch Links row
        val linksScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val lr = hrow()
        listOf(
            "B12_SITE" to "https://anishkushwaha.co.in",
            "PORTFOLIO" to "https://anish-kushwaha.online",
            "GITHUB" to "https://github.com/Anish-Kushwaha",
            "LEETCODE" to "https://leetcode.com/u/Anish-Kushwaha/",
            "CHESS" to "https://www.chess.com/member/anish-kushwaha"
        ).forEach { (lbl, url) ->
            lr.addView(
                outlineBtn(lbl, borderCol, accent) { browserUrl = url; openScreen("browser") },
                LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
            )
        }
        linksScroll.addView(lr)
        contentMount.addView(linksScroll)
    }

    private fun toggleFocus() {
        if (focusRunning) { focusTimer?.cancel(); focusRunning = false }
        else {
            focusRunning = true
            focusTimer = object : CountDownTimer(focusSec * 1000L, 1000L) {
                override fun onTick(ms: Long) {
                    focusSec = ms / 1000L
                    focusTimerLabel?.text = "%02d:%02d".format(Locale.ROOT, focusSec / 60, focusSec % 60)
                }
                override fun onFinish() {
                    focusRunning = false; focusSec = 0L; ctrl.hal.vibrateHaptic("ALERT")
                    focusTimerLabel?.text = "00:00"
                }
            }.start()
        }
        render()
    }

    // ---- 3. Sovereign Life-OS Modules ----
    private fun buildHabits() {
        val c = card("Habits")
        val hIn = input(c, "New habit…")
        fullBtn(c, "Add Habit", primary = true) { ctrl.kernel.sovereign.addHabit(hIn.text.toString()); persist(); render() }
        ctrl.kernel.sovereign.getHabits().forEach { h ->
            val r = hrow().apply { background = box(surfaceBg, borderCol, 10); setPadding(dp(10), dp(9), dp(10), dp(9)) }
            val cb = CheckBox(this).apply {
                text = h.title; isChecked = h.doneToday; setTextColor(fg)
                setOnCheckedChangeListener { _, _ -> ctrl.kernel.sovereign.toggleHabit(h.id); persist(); render() }
            }
            r.addView(cb, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(tv("${h.streak}d streak", 11f, accent, medium = true))
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }

    private fun buildGoals() {
        val c = card("Active Goals")
        val gIn = input(c, "New goal…")
        fullBtn(c, "Add Goal", primary = true) { ctrl.kernel.sovereign.addGoal(gIn.text.toString(), "High"); persist(); render() }
        ctrl.kernel.sovereign.getGoals().forEach { g ->
            val boxCard = vcol().apply { background = box(surfaceBg, borderCol, 10); setPadding(dp(12), dp(10), dp(12), dp(10)) }
            val row = hrow()
            row.addView(tv("${g.title} (${g.progress}%)", 12.5f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(tv(g.priority, 10f, accent).apply { background = box(accentSoft, borderGlow, 8); setPadding(dp(7), dp(2), dp(7), dp(2)) })
            boxCard.addView(row)
            gap(boxCard, 6)
            boxCard.addView(BarGaugeView(this).apply { percent = g.progress; barColor = accent; trackColor = Color.parseColor("#243138") }, LinearLayout.LayoutParams(-1, dp(6)))
            gap(boxCard, 8)
            val br = hrow()
            br.addView(outlineBtn("+10%", borderGlow, accent) { ctrl.kernel.sovereign.bumpGoal(g.id, 10); persist(); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
            br.addView(outlineBtn("Remove", danger, danger) { ctrl.kernel.sovereign.removeGoal(g.id); persist(); render() }, LinearLayout.LayoutParams(0, -2, 1f))
            boxCard.addView(br)
            c.addView(boxCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun buildMissions() {
        val c = card("Missions")
        val mIn = input(c, "Set Daily Mission…", ctrl.kernel.sovereign.getDailyMission())
        fullBtn(c, "Save Daily Mission", primary = true) { ctrl.kernel.sovereign.setDailyMission(mIn.text.toString()); persist(); render() }
        val tIn = input(c, "Queue mission task…")
        fullBtn(c, "Add Task") { ctrl.kernel.sovereign.addTask(tIn.text.toString()); persist(); render() }
        ctrl.kernel.sovereign.getTasks().forEach { t ->
            val cb = CheckBox(this).apply {
                text = t.title; isChecked = t.done; setTextColor(if (t.done) muted else fg)
                setOnCheckedChangeListener { _, _ -> ctrl.kernel.sovereign.toggleTask(t.id); persist(); render() }
            }
            c.addView(cb)
        }
    }

    private fun buildProjects() {
        val c = card("Projects")
        val pName = input(c, "Project name")
        val pSum = input(c, "Summary")
        fullBtn(c, "Add Project", primary = true) { ctrl.kernel.sovereign.addProject(pName.text.toString(), pSum.text.toString()); persist(); render() }
        ctrl.kernel.sovereign.getProjects().forEach { p ->
            val row = vcol().apply { background = box(surfaceBg, borderCol, 10); setPadding(dp(12), dp(10), dp(12), dp(10)) }
            val h = hrow()
            h.addView(tv(p.name, 13f, fg, medium = true), LinearLayout.LayoutParams(0, -2, 1f))
            h.addView(tv(p.status, 9.5f, accent, mono = true))
            row.addView(h)
            row.addView(tv(p.summary, 11.5f, muted))
            c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun buildReflections() {
        val c = card("Reflections")
        val rIn = input(c, "Write today's reflection…")
        fullBtn(c, "Log Entry", primary = true) {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date())
            ctrl.kernel.sovereign.appendReflection("[$stamp] ${rIn.text}"); persist(); render()
        }
        codeBlock(c, ctrl.kernel.sovereign.getReflections())
    }

    private fun buildFinances() {
        val c = card("Finances")
        c.addView(tv("Net Balance: ₹${"%.2f".format(ctrl.kernel.sovereign.netBalance())}", 20f, accent, medium = true))
        gap(c, 8)
        val lbl = input(c, "Label")
        val amt = input(c, "Amount")
        val r = hrow()
        r.addView(solidBtn("+ Income") {
            ctrl.kernel.sovereign.addFinance(lbl.text.toString(), amt.text.toString().toDoubleOrNull() ?: 0.0, "INCOME"); persist(); render()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        r.addView(outlineBtn("- Expense", danger, danger) {
            ctrl.kernel.sovereign.addFinance(lbl.text.toString(), amt.text.toString().toDoubleOrNull() ?: 0.0, "EXPENSE"); persist(); render()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        ctrl.kernel.sovereign.getFinances().forEach { f ->
            val fr = hrow().apply { setPadding(0, dp(4), 0, dp(4)) }
            fr.addView(tv(f.label, 12f, fg), LinearLayout.LayoutParams(0, -2, 1f))
            fr.addView(tv("${if (f.type == "INCOME") "+" else "-"}₹${f.amount}", 12f, if (f.type == "INCOME") accent else warnAccent, mono = true))
            c.addView(fr)
        }
    }

    private fun buildAnalytics() {
        val habits = ctrl.kernel.sovereign.getHabits()
        val doneHabits = habits.count { it.doneToday }
        val goals = ctrl.kernel.sovereign.getGoals()
        val avgGoal = if (goals.isEmpty()) 0 else goals.sumOf { it.progress } / goals.size
        val m = ctrl.hal.readMetrics()
        val c = card("Analytics & System Metrics")
        gauge(c, "Habit Completion Today", "$doneHabits / ${habits.size}", if (habits.isEmpty()) 0 else (doneHabits * 100) / habits.size)
        gauge(c, "Average Goal Progress", "$avgGoal%", avgGoal)
        gauge(c, "Host RAM Utilization", "${m.ramUsedMb}/${m.ramTotalMb} MB", ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)))
        gauge(c, "Battery Level", "${m.batteryPct}%", m.batteryPct.coerceAtLeast(0))
    }

    // ---- 4. Core OS & SecOps Apps ----
    private fun formatTerminalText(entries: List<String>, filter: String): Pair<CharSequence, Int> {
        val rawLines = entries.flatMap { it.lines() }
        val filtered = if (filter.isBlank()) rawLines else rawLines.filter { it.contains(filter, ignoreCase = true) }
        val ssb = SpannableStringBuilder()
        filtered.forEachIndexed { idx, line ->
            if (idx > 0) ssb.append('\n')
            val start = ssb.length
            ssb.append(line)
            val low = line.lowercase()
            val col = when {
                line.startsWith("┌──(") || line.startsWith("└─$") || line.startsWith("$ ") -> accent
                low.contains("command not found") || low.contains("err]") || low.contains("error") ||
                    low.contains("denied") || low.contains("tampered") || low.contains("invalid") ||
                    low.contains("not found") || low.startsWith("usage:") -> warnAccent
                low.contains("[watch ok]") || low.contains("audit ok") || low.contains("-> wrote") ||
                    low.contains("copied ->") || low.contains("restored ->") || low.startsWith("[saved]") -> accent
                else -> fg
            }
            ssb.setSpan(ForegroundColorSpan(col), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return ssb to filtered.size
    }

    private fun refreshTerminalOutput() {
        val tvOut = termOutputView ?: return
        val (styled, count) = formatTerminalText(shellLines, termFilter)
        tvOut.setText(styled, TextView.BufferType.SPANNABLE)
        val where = if (shellTarget == "PHONE") "anish-os:${ctrl.shell.shortCwd()}" else "watch-rpc"
        val filterNote = if (termFilter.isNotBlank()) " · filter='$termFilter'" else ""
        termStatusView?.text = "$where · $count lines · ${termFontSize.toInt()}sp$filterNote"
        termPromptLabel?.text = if (shellTarget == "PHONE") "${ctrl.shell.shortCwd()} $" else "watch $"
    }

    private fun scrollTerminalToBottom(scrollPage: Boolean = false) {
        val sv = termScrollView ?: return
        val tvOut = termOutputView ?: return
        fun applyScroll() {
            val targetY = (tvOut.bottom + sv.paddingBottom - sv.height).coerceAtLeast(0)
            sv.scrollTo(0, targetY)
            if (scrollPage && pageScroll.visibility == View.VISIBLE) {
                val pageChild = pageScroll.getChildAt(0)
                if (pageChild != null) {
                    val pageTarget = (pageChild.bottom + pageScroll.paddingBottom - pageScroll.height).coerceAtLeast(0)
                    pageScroll.scrollTo(0, pageTarget)
                }
            }
        }
        if (sv.height == 0 || tvOut.isLayoutRequested) {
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

    private fun buildTerminal() {
        val root = vcol().apply {
            setPadding(dp(10), dp(8), dp(10), dp(6))
        }

        // Row 1: Target mode switch (Phone vs Watch RPC)
        val modeRow = hrow()
        fun modePill(label: String, active: Boolean, onClick: () -> Unit): TextView =
            tv(label, 11f, if (active) accentText else fg, medium = true).apply {
                gravity = Gravity.CENTER
                background = box(if (active) accent else surfaceBg, if (active) accent else borderCol, 8)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener { onClick() }
            }
        modeRow.addView(
            modePill("Phone Shell", shellTarget == "PHONE") {
                shellTarget = "PHONE"; pendingTermScroll = true; render()
            },
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) }
        )
        modeRow.addView(
            modePill("Watch RPC", shellTarget == "WATCH") {
                shellTarget = "WATCH"; pendingTermScroll = true; render()
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        root.addView(modeRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        // Row 2: Compact scrollable action toolbar (Find, Copy, Save, A-, A+, Bottom, Clear)
        fun miniPill(label: String, active: Boolean = false, onClick: () -> Unit): TextView =
            tv(label, 10.5f, if (active) accent else fg, medium = true).apply {
                gravity = Gravity.CENTER
                background = box(if (active) accentSoft else surfaceBg, if (active) borderGlow else borderCol, 7)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                setOnClickListener { onClick() }
            }

        val actionScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val actionRow = hrow()
        actionRow.addView(miniPill(if (termSearchOpen) "Find ×" else "Find", active = termSearchOpen) {
            termSearchOpen = !termSearchOpen
            if (!termSearchOpen) termFilter = ""
            pendingTermScroll = true
            render()
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        actionRow.addView(miniPill("Copy") {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ANISH_OS Terminal", shellLines.joinToString("\n")))
            android.widget.Toast.makeText(this@PhoneMainActivity, "Copied terminal output", android.widget.Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        actionRow.addView(miniPill("Save") {
            val ts = SimpleDateFormat("HHmmss", Locale.ROOT).format(Date())
            val path = "/home/anish/term-$ts.log"
            ctrl.kernel.vfs.write(path, shellLines.joinToString("\n"))
                .onSuccess {
                    persist()
                    shellLines.add("[saved] -> $path")
                    while (shellLines.size > 200) shellLines.removeAt(0)
                    refreshTerminalOutput()
                    scrollTerminalToBottom()
                }
                .onFailure {
                    android.widget.Toast.makeText(this@PhoneMainActivity, it.message ?: "Save failed", android.widget.Toast.LENGTH_SHORT).show()
                }
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        actionRow.addView(miniPill("A-") {
            termFontSize = (termFontSize - 1f).coerceAtLeast(9f)
            getSharedPreferences("anishos_ui", MODE_PRIVATE).edit().putFloat("term_font", termFontSize).apply()
            termOutputView?.textSize = termFontSize
            refreshTerminalOutput()
            scrollTerminalToBottom()
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        actionRow.addView(miniPill("A+") {
            termFontSize = (termFontSize + 1f).coerceAtMost(16f)
            getSharedPreferences("anishos_ui", MODE_PRIVATE).edit().putFloat("term_font", termFontSize).apply()
            termOutputView?.textSize = termFontSize
            refreshTerminalOutput()
            scrollTerminalToBottom()
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        actionRow.addView(miniPill("↓ End") { scrollTerminalToBottom() }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        actionRow.addView(miniPill("Clear") {
            shellLines.clear()
            termFilter = ""
            refreshTerminalOutput()
            termScrollView?.scrollTo(0, 0)
        }, LinearLayout.LayoutParams(-2, -2))
        actionScroll.addView(actionRow)
        root.addView(actionScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        // Optional live transcript search/filter bar
        if (termSearchOpen) {
            val filterIn = EditText(this).apply {
                hint = "Filter output (error, ip, pid, text)..."
                setText(termFilter)
                setHintTextColor(muted); setTextColor(fg); textSize = 11.5f; setSingleLine(true)
                background = box(termBg, borderGlow, 8)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        termFilter = s?.toString().orEmpty()
                        refreshTerminalOutput()
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }
            root.addView(filterIn, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }

        // Flex ScrollView: automatically fills screen when keyboard closed & shrinks cleanly above keyboard when open!
        val termScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            background = box(termBg, borderCol, 10)
        }
        val termOut = TextView(this).apply {
            textSize = termFontSize
            setTextColor(fg)
            typeface = Typeface.MONOSPACE
            includeFontPadding = false
            setLineSpacing(dp(1).toFloat(), 1.08f)
            setPadding(dp(10), dp(9), dp(10), dp(9))
            setTextIsSelectable(true)
        }
        termScroll.addView(termOut, FrameLayout.LayoutParams(-1, -2))
        termScrollView = termScroll
        termOutputView = termOut
        root.addView(termScroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(4) })

        // Status micro-strip
        val statusTv = tv("", 9.5f, muted, mono = true)
        termStatusView = statusTv
        root.addView(statusTv, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(2); bottomMargin = dp(4)
        })

        // Live autocomplete suggestion chips (auto-hides when empty)
        val suggestScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
        }
        val suggestRow = hrow()
        suggestScroll.addView(suggestRow)
        root.addView(suggestScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })

        // Inline command input bar (ALWAYS visible directly above the keyboard!)
        val promptBox = hrow().apply {
            background = box(termBg, borderGlow, 10)
            setPadding(dp(10), dp(4), dp(6), dp(4))
        }
        val promptLbl = tv(if (shellTarget == "PHONE") "${ctrl.shell.shortCwd()} $" else "watch $", 11.5f, accent, medium = true, mono = true)
        termPromptLabel = promptLbl
        promptBox.addView(promptLbl, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })

        val cmdIn = EditText(this).apply {
            hint = "type command (help, neofetch)..."
            setHintTextColor(muted)
            setTextColor(fg)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(0, dp(7), dp(4), dp(7))
            if (termDraft.isNotEmpty()) {
                setText(termDraft)
                setSelection(termDraft.length)
            }
        }
        promptBox.addView(cmdIn, LinearLayout.LayoutParams(0, -2, 1f))

        fun getCompletions(raw: String): List<String> =
            if (shellTarget == "PHONE") ctrl.shell.complete(raw)
            else {
                val tok = raw.substringAfterLast(" ")
                AnishShell.BUILTIN_COMMANDS.filter { it.startsWith(tok, ignoreCase = true) }.take(8)
            }

        fun applyCompletion(choice: String) {
            val cur = cmdIn.text.toString()
            val prefix = if (cur.contains(" ")) cur.substringBeforeLast(" ") + " " else ""
            val suffix = if (choice.endsWith("/")) "" else " "
            val next = "$prefix$choice$suffix"
            cmdIn.setText(next)
            cmdIn.setSelection(next.length)
        }

        fun updateSuggestions(raw: String) {
            suggestRow.removeAllViews()
            val trimmed = raw.trimStart()
            if (trimmed.isEmpty()) {
                suggestScroll.visibility = View.GONE
                return
            }
            val matches = getCompletions(raw)
            if (matches.isEmpty()) {
                suggestScroll.visibility = View.GONE
                return
            }
            matches.forEach { m ->
                val chip = tv(m, 10f, accent, medium = true, mono = true).apply {
                    background = box(accentSoft, borderGlow, 6)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnClickListener { applyCompletion(m) }
                }
                suggestRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
            }
            suggestScroll.visibility = View.VISIBLE
        }

        cmdIn.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                termDraft = s?.toString().orEmpty()
                updateSuggestions(termDraft)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        fun submitCommand(overrideLine: String? = null) {
            val line = (overrideLine ?: cmdIn.text.toString()).trim()
            if (line.isBlank()) return
            if (termCmdHistory.lastOrNull() != line) {
                termCmdHistory.add(line)
                if (termCmdHistory.size > 60) termCmdHistory.removeAt(0)
            }
            termHistIdx = -1
            if (overrideLine == null) {
                termDraft = ""
                cmdIn.text.clear()
            }
            val hostTag = if (shellTarget == "PHONE") "anish-os" else "watch"
            val dirTag = if (shellTarget == "PHONE") ctrl.shell.shortCwd() else "~"
            shellLines.add("┌──(anish㉿$hostTag)-[$dirTag]\n└─$ $line")
            while (shellLines.size > 200) shellLines.removeAt(0)
            refreshTerminalOutput()
            scrollTerminalToBottom()
            if (shellTarget == "PHONE") {
                executor.execute {
                    val out = ctrl.shell.execute(line)
                    runOnUiThread {
                        if (out == "__CLEAR__") shellLines.clear()
                        else if (out.isNotBlank()) shellLines.add(out)
                        while (shellLines.size > 200) shellLines.removeAt(0)
                        if (termOutputView === termOut) {
                            refreshTerminalOutput()
                            scrollTerminalToBottom()
                        } else {
                            pendingTermScroll = true
                        }
                    }
                }
            } else {
                ctrl.sendCommand(CommandType.EXEC_SHELL, mapOf("cmd" to line))
            }
        }

        val runBtn = tv("▸", 15f, accentText, medium = true).apply {
            gravity = Gravity.CENTER
            background = box(accent, accent, 8)
            setOnClickListener { submitCommand() }
        }
        promptBox.addView(runBtn, LinearLayout.LayoutParams(dp(36), dp(32)))

        // Quick command & history bar sits neatly right above the inline prompt
        val quickScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val quickRow = hrow()
        fun qChip(label: String, accentStyle: Boolean = false, onClick: () -> Unit): TextView =
            tv(label, 10f, if (accentStyle) accent else fg, medium = true, mono = true).apply {
                background = box(if (accentStyle) accentSoft else surfaceBg, if (accentStyle) borderGlow else borderCol, 6)
                setPadding(dp(8), dp(5), dp(8), dp(5))
                setOnClickListener { onClick() }
            }
        quickRow.addView(qChip("↑", accentStyle = true) {
            if (termCmdHistory.isNotEmpty()) {
                termHistIdx = if (termHistIdx == -1) termCmdHistory.lastIndex else (termHistIdx - 1).coerceAtLeast(0)
                val v = termCmdHistory[termHistIdx]
                cmdIn.setText(v); cmdIn.setSelection(v.length)
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        quickRow.addView(qChip("↓", accentStyle = true) {
            if (termHistIdx != -1) {
                termHistIdx += 1
                if (termHistIdx > termCmdHistory.lastIndex) {
                    termHistIdx = -1; cmdIn.text.clear()
                } else {
                    val v = termCmdHistory[termHistIdx]
                    cmdIn.setText(v); cmdIn.setSelection(v.length)
                }
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        quickRow.addView(qChip("Tab", accentStyle = true) {
            val matches = getCompletions(cmdIn.text.toString())
            if (matches.size == 1) {
                applyCompletion(matches[0])
            } else if (matches.size > 1) {
                val lcp = matches.reduce { acc, s -> acc.commonPrefixWith(s, ignoreCase = true) }
                val cur = cmdIn.text.toString()
                val curTok = cur.substringAfterLast(" ")
                if (lcp.length > curTok.length) {
                    val prefix = if (cur.contains(" ")) cur.substringBeforeLast(" ") + " " else ""
                    val next = "$prefix$lcp"
                    cmdIn.setText(next); cmdIn.setSelection(next.length)
                }
                updateSuggestions(cmdIn.text.toString())
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        listOf("help", "neofetch", "ls -l", "tree", "ps", "free", "df", "audit verify", "sec help", "cal", "history").forEach { cmd ->
            quickRow.addView(qChip(cmd) { submitCommand(cmd) }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        }
        listOf("|", ">", "/", "-").forEach { sym ->
            quickRow.addView(qChip(sym) {
                val next = cmdIn.text.toString() + (if (sym == "|" || sym == ">") " $sym " else sym)
                cmdIn.setText(next); cmdIn.setSelection(next.length)
            }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) })
        }
        quickScroll.addView(quickRow)
        root.addView(quickScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        root.addView(promptBox, LinearLayout.LayoutParams(-1, -2))

        cmdIn.setOnEditorActionListener { _, actionId, event ->
            val isSend = actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE
            val isEnter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (isSend || isEnter) {
                submitCommand(); true
            } else false
        }
        cmdIn.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN) {
                submitCommand(); true
            } else false
        }

        terminalHost.addView(root, FrameLayout.LayoutParams(-1, -1))
        refreshTerminalOutput()
        updateSuggestions(termDraft)
        if (pendingTermScroll) {
            pendingTermScroll = false
        }
        scrollTerminalToBottom()
    }

    private fun buildSysMon() {
        val m = ctrl.hal.readMetrics()
        val c = card("System Monitor · ${AnishProtocol.OS_VERSION}")
        gauge(c, "Memory", "${m.ramUsedMb}/${m.ramTotalMb} MB", ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)))
        gauge(c, "Storage", "${m.storageFreeMb} MB free", (((m.storageTotalMb - m.storageFreeMb) * 100L) / m.storageTotalMb.coerceAtLeast(1L)).toInt())
        gauge(c, "Battery", "${m.batteryPct}%", m.batteryPct.coerceAtLeast(0))
        codeBlock(c, "Kernel: ${m.procVersion.take(180)}\nHost: ${m.deviceModel} · API ${m.androidApi}\nIP: ${m.localIp} · RunLevel: ${ctrl.kernel.runLevel.label} · Up: ${ctrl.kernel.uptimeSec()}s")
        val rlRow = hrow()
        listOf(RunLevel.NORMAL, RunLevel.FOCUS, RunLevel.STEALTH, RunLevel.LOCKDOWN).forEach { rl ->
            rlRow.addView(
                if (ctrl.kernel.runLevel == rl) solidBtn(rl.label) { ctrl.kernel.setRunLevel(rl, "sysmon"); render() }
                else outlineBtn(rl.label) { ctrl.kernel.setRunLevel(rl, "sysmon"); render() },
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) }
            )
        }
        c.addView(rlRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        fullBtn(c, "Refresh Telemetry", primary = true) { render() }

        val pCard = card("Processes (${ctrl.kernel.listProcesses().size})")
        ctrl.kernel.listProcesses().forEach { p ->
            val r = hrow().apply { background = box(surfaceBg, borderCol, 8); setPadding(dp(10), dp(8), dp(10), dp(8)) }
            r.addView(tv("${p.pid} · ${p.name} (${p.ramMb} MB · ${p.state})", 11.5f, fg), LinearLayout.LayoutParams(0, -2, 1f))
            if (p.protected) r.addView(tv("Core", 10f, accent))
            else r.addView(outlineBtn("Kill", danger, danger) { ctrl.kernel.killProcess(p.pid, "sysmon"); render() })
            pCard.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        }
        val spawnIn = input(pCard, "Spawn package id (e.g. calc, netprobe)")
        fullBtn(pCard, "Spawn Process") {
            val id = spawnIn.text.toString().trim()
            if (id.isNotEmpty()) {
                ctrl.kernel.spawnProcess(id, "sysmon")
                    .onSuccess { render() }
                    .onFailure { android.widget.Toast.makeText(this, it.message ?: "Spawn failed", android.widget.Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun buildFiles() {
        val c = card("Files · $fmDir")
        val searchIn = input(c, "Search AnishFS…", fileSearch)
        val sRow = hrow()
        sRow.addView(solidBtn("Search") { fileSearch = searchIn.text.toString().trim(); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        sRow.addView(outlineBtn("Clear Search") { fileSearch = ""; render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(sRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        if (fileSearch.isNotBlank()) {
            val hits = ctrl.kernel.vfs.search(fileSearch)
            c.addView(tv("${hits.size} match(es) for '$fileSearch'", 11f, muted)); gap(c, 6)
            hits.take(30).forEach { path ->
                val r = hrow().apply { background = box(surfaceBg, borderCol, 8); setPadding(dp(10), dp(8), dp(10), dp(8)) }
                r.addView(tv(path, 11.5f, accent).apply { setOnClickListener { editorPath = path; openScreen("editor") } }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
            }
            return
        }
        if (fmDir != "/") fullBtn(c, "↑ Parent folder") { fmDir = ctrl.kernel.vfs.normalize("$fmDir/.."); render() }
        val newIn = input(c, "New file or folder name")
        val row = hrow()
        row.addView(solidBtn("New File") {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) { editorPath = ctrl.kernel.vfs.normalize("$fmDir/$n"); ctrl.kernel.vfs.write(editorPath, ""); persist(); openScreen("editor") }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        row.addView(outlineBtn("New Folder") {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) { ctrl.kernel.vfs.mkdir("$fmDir/$n"); render() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        ctrl.kernel.vfs.ls(fmDir).forEach { entry ->
            val full = ctrl.kernel.vfs.normalize(if (fmDir == "/") "/$entry" else "$fmDir/$entry")
            val isDir = entry.endsWith("/")
            val r = hrow().apply { background = box(surfaceBg, borderCol, 8); setPadding(dp(10), dp(8), dp(10), dp(8)) }
            r.addView(tv(entry, 12f, if (isDir) accent else fg, isDir).apply {
                setOnClickListener { if (isDir) { fmDir = full; render() } else { editorPath = full; openScreen("editor") } }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!isDir) {
                r.addView(tv("SHA", 10.5f, accent).apply {
                    setPadding(0, 0, dp(10), 0)
                    setOnClickListener {
                        val content = ctrl.kernel.vfs.read(full).getOrDefault("")
                        val h = CryptoToolkit.hash("sha256", content)
                        copyText("SHA-256", h)
                    }
                })
                r.addView(tv("Trash", 11f, danger).apply { setOnClickListener { ctrl.kernel.vfs.trash(full); persist(); render() } })
            }
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        }
    }

    private fun buildTrash() {
        val items = ctrl.kernel.vfs.listTrash()
        val c = card("Trash (${items.size})")
        if (items.isEmpty()) c.addView(tv("Recycle bin is empty.", 12.5f, muted))
        else {
            items.forEach { e ->
                c.addView(tv("${e.originalPath} · ${e.sizeBytes} B", 11.5f, fg))
                val r = hrow()
                r.addView(solidBtn("Restore") { ctrl.kernel.vfs.restoreFromTrash(e.id); persist(); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
                r.addView(outlineBtn("Delete", danger, danger) { ctrl.kernel.vfs.deleteTrashItem(e.id); persist(); render() }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5); bottomMargin = dp(10) })
            }
            fullBtn(c, "Empty Trash", dangerBtn = true) { ctrl.kernel.vfs.emptyTrash(); persist(); render() }
        }
    }

    private fun buildGallery() {
        val c = card("Gallery")
        fullBtn(c, "Import Image", primary = true) {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, pickImageReq)
        }
        val picDir = File(filesDir, "pictures").apply { mkdirs() }
        val images = picDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (images.isEmpty()) {
            val bmp = Bitmap.createBitmap(480, 200, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp); cv.drawColor(Color.parseColor("#131920"))
            val p = Paint().apply { isAntiAlias = true; color = accent; textSize = 28f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
            cv.drawText("ANISH_OS Gallery", 28f, 88f, p)
            p.color = muted; p.textSize = 18f; cv.drawText("Import photos to inspect SHA-256 & dimensions.", 28f, 126f, p)
            c.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true })
        } else {
            val active = selectedGalleryFile?.takeIf { it.exists() } ?: images.first()
            val metaTv = tv("${active.name} · computing SHA-256…", 11f, muted, mono = true)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(active.absolutePath, opts)
            val maxDim = maxOf(opts.outWidth, opts.outHeight)
            val sample = if (maxDim > 1080) (maxDim / 1080).coerceAtLeast(1) else 1
            BitmapFactory.decodeFile(active.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.let { bmp ->
                c.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true })
                gap(c, 6)
            }
            c.addView(metaTv)
            gap(c, 8)
            executor.execute {
                val sha = runCatching {
                    val md = MessageDigest.getInstance("SHA-256")
                    active.inputStream().use { input ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            md.update(buf, 0, n)
                        }
                    }
                    md.digest().joinToString("") { "%02x".format(it) }.take(24)
                }.getOrDefault("err")
                runOnUiThread {
                    metaTv.text = "${active.name} · ${opts.outWidth}×${opts.outHeight} · ${active.length() / 1024}KB · SHA $sha…"
                }
            }
            fullBtn(c, "Delete Image", dangerBtn = true) { active.delete(); selectedGalleryFile = null; render() }
            images.forEach { f -> fullBtn(c, f.name) { selectedGalleryFile = f; render() } }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildBrowser() {
        val c = card("Browser")
        val urlIn = input(c, "https://...", browserUrl)
        val web = WebView(this).apply {
            settings.javaScriptEnabled = browserJsEnabled
            settings.domStorageEnabled = browserJsEnabled
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                    return scheme != "https" && scheme != "http"
                }
            }
            webChromeClient = WebChromeClient()
            setBackgroundColor(termBg)
        }
        val row = hrow()
        row.addView(solidBtn("Go") {
            val raw = urlIn.text.toString().trim()
            if (raw.isNotEmpty()) { browserUrl = if (raw.startsWith("http")) raw else "https://$raw"; web.loadUrl(browserUrl) }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        row.addView(outlineBtn("‹") { if (web.canGoBack()) web.goBack() }, LinearLayout.LayoutParams(dp(42), -2).apply { rightMargin = dp(4) })
        row.addView(outlineBtn("›") { if (web.canGoForward()) web.goForward() }, LinearLayout.LayoutParams(dp(42), -2).apply { rightMargin = dp(4) })
        row.addView(outlineBtn(if (browserJsEnabled) "JS On" else "JS Off") { browserJsEnabled = !browserJsEnabled; render() }, LinearLayout.LayoutParams(dp(68), -2))
        c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        c.addView(web, LinearLayout.LayoutParams(-1, dp(380)))
        web.loadUrl(browserUrl)
    }

    private fun buildEditor() {
        val c = card("Editor · $editorPath")
        val edit = EditText(this).apply {
            setText(ctrl.kernel.vfs.read(editorPath).getOrElse { "" })
            setTextColor(fg); textSize = 12f; typeface = Typeface.MONOSPACE; minLines = 10; gravity = Gravity.TOP
            background = box(termBg, borderCol, 8); setPadding(dp(11), dp(10), dp(11), dp(10))
        }
        c.addView(edit, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        fullBtn(c, "Save", primary = true) { ctrl.kernel.vfs.write(editorPath, edit.text.toString()); persist(); render() }
        if (editorPath.endsWith(".sh")) fullBtn(c, "Run Script") {
            shellLines.add("└─$ sh $editorPath"); shellLines.add(ctrl.shell.execute("sh $editorPath")); openScreen("terminal")
        }
    }

    private fun buildNotes(title: String) {
        val c = card(title)
        val nIn = input(c, "New note title…")
        fullBtn(c, "Create Note", primary = true) {
            val t = nIn.text.toString().trim().ifEmpty { "note_${System.currentTimeMillis() % 999}" }
            editorPath = "/home/anish/Notes/${t.removeSuffix(".md")}.md"
            ctrl.kernel.vfs.write(editorPath, "# $t\n"); persist(); openScreen("editor")
        }
        ctrl.kernel.vfs.ls("/home/anish/Notes").forEach { f -> fullBtn(c, f) { editorPath = "/home/anish/Notes/$f"; openScreen("editor") } }
    }

    private fun buildCalc() {
        val c = card("Calculator")
        val exprIn = input(c, "(0xFF * 4) + 2", calcExpr)
        val qScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val qRow = hrow()
        listOf("0xFF", "0x100", " + ", " - ", " * ", " / ", " % ", "sqrt(", "(", ")").forEach { tok ->
            qRow.addView(outlineBtn(tok.trim()) {
                val next = exprIn.text.toString() + tok
                exprIn.setText(next); exprIn.setSelection(next.length)
            }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        }
        qScroll.addView(qRow)
        c.addView(qScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val bRow = hrow()
        bRow.addView(solidBtn("Calculate") {
            calcExpr = exprIn.text.toString().trim()
            val res = CalcEngine.evaluate(calcExpr).fold({ CalcEngine.formatProgrammer(it) }, { "Error: ${it.message}" })
            calcOut = res
            if (!res.startsWith("Error:")) {
                calcHistory.add(0, "$calcExpr = ${res.lines().firstOrNull().orEmpty()}")
                if (calcHistory.size > 8) calcHistory.removeAt(calcHistory.lastIndex)
            }
            render()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        bRow.addView(outlineBtn("Copy") { copyText("Calc result", calcOut) }, LinearLayout.LayoutParams(-2, -2))
        c.addView(bRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        codeBlock(c, calcOut)
        if (calcHistory.isNotEmpty()) {
            val h = card("History")
            calcHistory.forEach { item ->
                val exprOnly = item.substringBefore(" =")
                h.addView(tv(item, 11.5f, muted, mono = true).apply {
                    background = box(surfaceBg, borderCol, 7)
                    setPadding(dp(10), dp(7), dp(10), dp(7))
                    setOnClickListener { calcExpr = exprOnly; render() }
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
            }
        }
    }

    private fun buildNetProbe() {
        val c = card("NetProbe · Authorized Diagnostics")
        val hIn = input(c, "Authorized host, URL, or IP/CIDR", netHost)
        val pIn = input(c, "common | 22,80,443 | 80-90", netPorts)
        val cb = CheckBox(this).apply {
            text = "Authorized target only"; isChecked = netAuthorized; setTextColor(muted)
            setOnCheckedChangeListener { _, checked -> netAuthorized = checked }
        }
        c.addView(cb)
        fullBtn(c, "Run Port Probe", primary = true) {
            if (!netAuthorized) { netOutput = "Confirm authorization first."; render(); return@fullBtn }
            netHost = hIn.text.toString().trim(); netPorts = pIn.text.toString().trim(); netOutput = "Probing…"; render()
            executor.execute {
                val res = NetProbeEngine.probeHost(netHost, netPorts)
                runOnUiThread { netOutput = res; if (currentScreen == "netprobe") render() }
            }
        }
        val r1 = hrow()
        r1.addView(outlineBtn("DNS Resolve") {
            netHost = hIn.text.toString().trim()
            executor.execute { val r = NetDiagnostics.resolveDns(netHost); runOnUiThread { netOutput = r; if (currentScreen == "netprobe") render() } }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r1.addView(outlineBtn("TLS Cert") {
            netHost = hIn.text.toString().trim()
            executor.execute { val r = NetDiagnostics.inspectTlsCert(netHost, 443); runOnUiThread { netOutput = r; if (currentScreen == "netprobe") render() } }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r1, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        val r2 = hrow()
        r2.addView(outlineBtn("HTTP Headers") {
            netHost = hIn.text.toString().trim()
            val url = if (netHost.startsWith("http")) netHost else "https://$netHost"
            executor.execute { val r = NetDiagnostics.auditHttpHeaders(url); runOnUiThread { netOutput = r; if (currentScreen == "netprobe") render() } }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r2.addView(outlineBtn("CIDR Calc") {
            netHost = hIn.text.toString().trim()
            netOutput = NetDiagnostics.calcCidr(netHost); render()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r2, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        codeBlock(c, netOutput)
        val aRow = hrow()
        aRow.addView(outlineBtn("Copy Report") { copyText("NetProbe report", netOutput) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        aRow.addView(outlineBtn("Save to Files") {
            val path = "/home/anish/scan-${SimpleDateFormat("HHmmss", Locale.ROOT).format(Date())}.log"
            ctrl.kernel.vfs.write(path, netOutput).onSuccess { persist(); android.widget.Toast.makeText(this, "Saved $path", android.widget.Toast.LENGTH_SHORT).show() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(aRow, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buildVulnAudit() {
        val c = card("VulnAudit · Posture & Headers")
        val tIn = input(c, "Authorized URL or host", vulnTarget)
        fullBtn(c, "Audit Remote Target", primary = true) {
            vulnTarget = tIn.text.toString().trim(); vulnOutput = "Auditing…"; render()
            executor.execute {
                val res = VulnAuditEngine.auditRemote(vulnTarget)
                runOnUiThread { vulnOutput = res; if (currentScreen == "vulnaudit") render() }
            }
        }
        fullBtn(c, "Local Device Posture") {
            val vr = ctrl.kernel.audit.verify()
            val dbg = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            vulnOutput = VulnAuditEngine.auditLocalHost(
                LocalPostureInput(Build.VERSION.SDK_INT, Build.VERSION.SECURITY_PATCH, dbg, ctrl.kernel.locked, ctrl.hasSecret(), vr.valid, vr.entries, ctrl.hal.readMetrics().localIp)
            )
            render()
        }
        codeBlock(c, vulnOutput)
        val aRow = hrow()
        aRow.addView(outlineBtn("Copy Report") { copyText("VulnAudit report", vulnOutput) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        aRow.addView(outlineBtn("Save to Files") {
            val path = "/home/anish/audit-${SimpleDateFormat("HHmmss", Locale.ROOT).format(Date())}.log"
            ctrl.kernel.vfs.write(path, vulnOutput).onSuccess { persist(); android.widget.Toast.makeText(this, "Saved $path", android.widget.Toast.LENGTH_SHORT).show() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(aRow, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buildCryptoLab() {
        val c = card("CryptoLab · Offline Suite")
        val dIn = input(c, "Text, JWT, Base64, Hex, or Base32 secret", cryptoInput)
        val kIn = input(c, "Optional HMAC key (for HMAC-SHA256)", cryptoKey)
        fun runOp(op: (String) -> String) {
            cryptoInput = dIn.text.toString()
            cryptoKey = kIn.text.toString()
            cryptoOutput = runCatching { op(cryptoInput) }.getOrElse { "Error: ${it.message}" }
            render()
        }
        val rows = listOf(
            listOf("SHA-256" to { s: String -> CryptoToolkit.hash("sha256", s) }, "SHA-512" to { s: String -> CryptoToolkit.hash("sha512", s) }, "MD5" to { s: String -> CryptoToolkit.hash("md5", s) }),
            listOf("B64 Enc" to { s: String -> CryptoToolkit.b64Encode(s) }, "B64 Dec" to { s: String -> CryptoToolkit.b64Decode(s) }, "ROT13" to { s: String -> CryptoToolkit.rot13(s) }),
            listOf("Hex Enc" to { s: String -> CryptoToolkit.hexEncode(s) }, "Hex Dec" to { s: String -> CryptoToolkit.hexDecode(s) }, "URL Enc" to { s: String -> CryptoToolkit.urlEncode(s) }),
            listOf("JWT" to { s: String -> CryptoToolkit.inspectJwt(s) }, "Entropy" to { s: String -> CryptoToolkit.estimateEntropy(s) }, "TOTP" to { s: String ->
                val (code, rem) = CryptoToolkit.generateTotp(s); "TOTP: $code (rotates in ${rem}s)"
            })
        )
        rows.forEachIndexed { rIdx, triple ->
            val r = hrow()
            triple.forEachIndexed { i, (label, fn) ->
                val btnView = if (rIdx == 0 && i == 0) solidBtn(label) { runOp(fn) } else outlineBtn(label) { runOp(fn) }
                r.addView(btnView, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i < 2) rightMargin = dp(4) })
            }
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        }
        val extraRow = hrow()
        extraRow.addView(solidBtn("Gen Password") {
            cryptoKey = kIn.text.toString()
            val pw = CryptoToolkit.generatePassword(24, symbols = true)
            cryptoOutput = "$pw\n\n${CryptoToolkit.estimateEntropy(pw)}"
            render()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        extraRow.addView(outlineBtn("HMAC-SHA256") {
            runOp { s -> CryptoToolkit.hmacSha256(cryptoKey.ifBlank { error("Enter HMAC key above") }, s) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(extraRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        codeBlock(c, cryptoOutput)
        fullBtn(c, "Copy Output") { copyText("CryptoLab output", cryptoOutput) }
    }

    private fun buildPlaybooks() {
        val c = card("Security Playbooks (Offline)")
        val tScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val tRow = hrow()
        SecurityReference.TOPICS.forEach { topic ->
            val active = activePlaybook == topic
            tRow.addView(
                if (active) solidBtn(topic.uppercase()) { activePlaybook = topic; render() }
                else outlineBtn(topic.uppercase()) { activePlaybook = topic; render() },
                LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(5) }
            )
        }
        tScroll.addView(tRow)
        c.addView(tScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        val body = SecurityReference.lookup(activePlaybook)
        codeBlock(c, body)
        val aRow = hrow()
        aRow.addView(outlineBtn("Copy Playbook") { copyText("$activePlaybook playbook", body) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        aRow.addView(outlineBtn("Save to Notes") {
            val path = "/home/anish/Notes/playbook-$activePlaybook.md"
            ctrl.kernel.vfs.write(path, "# $activePlaybook Playbook\n\n$body\n").onSuccess {
                persist(); android.widget.Toast.makeText(this, "Saved $path", android.widget.Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(aRow, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buildAuditLog() {
        val vr = ctrl.kernel.audit.verify()
        val c = card("Audit Log · Hash Chain")
        val fIn = input(c, "Filter log entries…", auditFilter)
        val fRow = hrow()
        fRow.addView(solidBtn("Apply Filter") { auditFilter = fIn.text.toString().trim(); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        fRow.addView(outlineBtn("Clear") { auditFilter = ""; render() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(fRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val entries = ctrl.kernel.audit.recent(40).filter { auditFilter.isBlank() || it.contains(auditFilter, ignoreCase = true) }
        val logText = "${if (vr.valid) "INTACT" else "TAMPERED"} · ${vr.entries} entries\nHead: ${vr.headHash}\n\n${entries.joinToString("\n").ifBlank { "(no matching entries)" }}"
        codeBlock(c, logText)
        val aRow = hrow()
        aRow.addView(solidBtn("Verify Chain") { render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        aRow.addView(outlineBtn("Copy") { copyText("Audit log", logText) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        aRow.addView(outlineBtn("Export") {
            val path = "/home/anish/audit-chain.log"
            ctrl.kernel.vfs.write(path, logText).onSuccess { persist(); android.widget.Toast.makeText(this, "Exported $path", android.widget.Toast.LENGTH_SHORT).show() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(aRow, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buildWatchCtrl() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val pending = prefs.getBoolean(PhoneDataLayerService.KEY_PENDING, false)
        val linked = prefs.getBoolean(PhoneDataLayerService.KEY_LINKED, false)
        val tel = ctrl.latestTelemetry
        val c = card("Watch Controller")
        val tr = hrow()
        listOf("twin" to "Status", "ota" to "Apps", "pair" to "Pair", "ipc" to "IPC").forEach { (id, lbl) ->
            tr.addView(if (watchTab == id) solidBtn(lbl) { watchTab = id; render() } else outlineBtn(lbl) { watchTab = id; render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        }
        c.addView(tr, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        when (watchTab) {
            "twin" -> {
                if (tel != null) {
                    gauge(c, "Battery", "${tel.batteryPct}%", tel.batteryPct.coerceAtLeast(0))
                    gauge(c, "Memory", "${tel.ramUsedMb}/${tel.ramTotalMb} MB", ((tel.ramUsedMb * 100) / tel.ramTotalMb.coerceAtLeast(1)))
                    c.addView(tv("View: ${tel.activeView} · ${tel.processCount} procs", 11.5f, muted)); gap(c, 8)
                } else { c.addView(tv(ctrl.lastAckLog, 11.5f, muted)); gap(c, 8) }
                fullBtn(c, "Refresh Telemetry", primary = true) { ctrl.sendCommand(CommandType.REQUEST_TELEMETRY) }
                val r = hrow()
                r.addView(outlineBtn("Ping") { ctrl.sendCommand(CommandType.PING_HAPTIC) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
                r.addView(outlineBtn("Lock") { ctrl.sendCommand(CommandType.LOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
                r.addView(outlineBtn("Unlock") { ctrl.sendCommand(CommandType.UNLOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                val msg = input(c, "Alert message", "System Optimal")
                fullBtn(c, "Send Alert to Watch") { ctrl.sendCommand(CommandType.PUSH_ALERT, mapOf("level" to "OPS", "msg" to msg.text.toString())) }
                fullBtn(c, "Lockdown Watch", dangerBtn = true) { ctrl.sendCommand(CommandType.PANIC_LOCKDOWN) }
            }
            "ota" -> ctrl.catalog.forEach { pkg ->
                fullBtn(c, "Install ${pkg.name} v${pkg.version}") { ctrl.sendCommand(CommandType.INSTALL_PKG, mapOf("manifest" to pkg.encode())) }
            }
            "pair" -> {
                val reqAt = prefs.getLong(PhoneDataLayerService.KEY_REQUESTED_AT, 0L)
                val stale = pending && (System.currentTimeMillis() - reqAt) > 10 * 60 * 1000L
                c.addView(tv(if (stale) "Pending request expired — request pairing again on watch." else "Linked: $linked · Pending: $pending · HMAC: ${if (ctrl.hasSecret()) "Armed" else "None"}", 11.5f, if (stale) warnAccent else muted)); gap(c, 8)
                if (pending && !stale) fullBtn(c, "Accept Watch Pairing", primary = true) { acceptWatch() }
                if (linked) fullBtn(c, "Unpair Watch", dangerBtn = true) { revokeWatch() }
            }
            "ipc" -> {
                codeBlock(c, ctrl.ipcLogs.take(20).joinToString("\n").ifBlank { "No IPC events yet." })
                fullBtn(c, "Clear") { ctrl.ipcLogs.clear(); render() }
            }
        }
    }

    private fun acceptWatch() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val reqAt = prefs.getLong(PhoneDataLayerService.KEY_REQUESTED_AT, 0L)
        if ((System.currentTimeMillis() - reqAt) > 10 * 60 * 1000L) {
            prefs.edit().putBoolean(PhoneDataLayerService.KEY_PENDING, false).remove(PhoneDataLayerService.KEY_PENDING_NODE).apply()
            ctrl.logIpc("SEC: Expired stale pairing request (>10m)")
            render()
            return
        }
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

    private fun buildPackages() {
        val c = card("Packages (${ctrl.kernel.listPackages().size})")
        ctrl.kernel.listPackages().forEach { p ->
            c.addView(tv("${p.name} · v${p.version} — ${p.description}", 11.5f, fg))
            gap(c, 6)
        }
    }

    private fun buildSettings() {
        val t = card("Appearance")
        OsTheme.entries.forEach { th ->
            fullBtn(t, th.displayName, primary = ctrl.kernel.theme == th) {
                ctrl.kernel.setTheme(th, "phone")
                ctrl.sendCommand(CommandType.SET_THEME, mapOf("theme" to th.id))
                render()
            }
        }
        val rlCard = card("OS RunLevel & Security Mode")
        rlCard.addView(tv("Active mode: ${ctrl.kernel.runLevel.label}", 11.5f, accent)); gap(rlCard, 8)
        val rlRow = hrow()
        listOf(RunLevel.NORMAL, RunLevel.FOCUS, RunLevel.STEALTH, RunLevel.LOCKDOWN).forEach { rl ->
            rlRow.addView(
                if (ctrl.kernel.runLevel == rl) solidBtn(rl.label) {
                    ctrl.kernel.setRunLevel(rl, "settings")
                    ctrl.sendCommand(CommandType.SET_RUNLEVEL, mapOf("level" to rl.label))
                    render()
                } else outlineBtn(rl.label) {
                    ctrl.kernel.setRunLevel(rl, "settings")
                    ctrl.sendCommand(CommandType.SET_RUNLEVEL, mapOf("level" to rl.label))
                    render()
                },
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) }
            )
        }
        rlCard.addView(rlRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        fullBtn(rlCard, "Panic Lockdown (Phone + Watch)", dangerBtn = true) {
            ctrl.kernel.setRunLevel(RunLevel.LOCKDOWN, "settings")
            ctrl.sendCommand(CommandType.PANIC_LOCKDOWN)
            render()
        }

        val bkCard = card("Backup & Restore (AnishFS Snapshot)")
        bkCard.addView(tv("Exports notes, goals, habits, missions, projects, finances, and aliases.", 11f, muted)); gap(bkCard, 8)
        val snapIn = EditText(this).apply {
            hint = "Paste .aofs backup snapshot here to restore…"
            setHintTextColor(muted); setTextColor(fg); textSize = 11f; typeface = Typeface.MONOSPACE
            minLines = 3; maxLines = 6; gravity = Gravity.TOP
            background = box(termBg, borderCol, 8); setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        bkCard.addView(snapIn, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val bRow = hrow()
        bRow.addView(solidBtn("Export Backup") {
            val snap = ctrl.kernel.vfs.exportPersistableSnapshot()
            val path = "/home/anish/backup-${SimpleDateFormat("HHmmss", Locale.ROOT).format(Date())}.aofs"
            ctrl.kernel.vfs.write(path, snap)
            persist()
            copyText("ANISH_OS backup", snap)
            android.widget.Toast.makeText(this, "Saved $path & copied", android.widget.Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        bRow.addView(outlineBtn("Restore") {
            val raw = snapIn.text.toString().trim()
            if (raw.isEmpty()) {
                android.widget.Toast.makeText(this, "Paste a backup snapshot first", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                ctrl.kernel.vfs.importPersistableSnapshot(raw)
                persist()
                android.widget.Toast.makeText(this, "Snapshot restored", android.widget.Toast.LENGTH_SHORT).show()
                render()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        bkCard.addView(bRow, LinearLayout.LayoutParams(-1, -2))

        val pinCard = card("Vault PIN")
        val pinStatus = tv(
            if (ctrl.kernel.isDefaultPin()) "Warning: Using default PIN (2026). Update now." else "Custom vault PIN configured.",
            11.5f,
            if (ctrl.kernel.isDefaultPin()) warnAccent else accent
        )
        pinCard.addView(pinStatus)
        gap(pinCard, 8)
        val pinIn = input(pinCard, "New 4-8 digit PIN", "", password = true)
        fullBtn(pinCard, "Update Vault PIN", primary = true) {
            ctrl.kernel.changePin(pinIn.text.toString().trim(), "phone")
                .onSuccess {
                    persist()
                    render()
                    android.widget.Toast.makeText(this, "Vault PIN updated", android.widget.Toast.LENGTH_SHORT).show()
                }
                .onFailure { err ->
                    pinStatus.text = err.message ?: "PIN must be 4-8 digits"
                    pinStatus.setTextColor(danger)
                }
        }
        val a = card("Account & Security")
        a.addView(tv("${AnishProtocol.OWNER_NAME} · ${AnishProtocol.ORG_NAME}\n$authStatus", 11.5f, muted)); gap(a, 8)
        val em = input(a, "Email", cachedEmail)
        val pw = input(a, "Password", "", password = true)
        fullBtn(a, "Sign In", primary = true) {
            executor.execute {
                try {
                    val ses = auth.signIn(em.text.toString().trim(), pw.text.toString())
                    runOnUiThread { authStatus = "Signed in as ${ses.email}"; render() }
                } catch (e: Exception) {
                    runOnUiThread { authStatus = "Error: ${e.message}"; render() }
                }
            }
        }
        fullBtn(a, "Sign Out") {
            executor.execute { auth.signOut(); runOnUiThread { cachedEmail = ""; authStatus = "Signed out"; render() } }
        }
    }
}
