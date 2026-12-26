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
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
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
import com.anishexperiments.anishos.secops.VulnAuditEngine
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * AnishOS v2.0 Watch OS — authentic pure-black Linux TTY / htop aesthetic.
 * Ships 16 real standalone native apps (Terminal, SysMon, Files, Trash, Gallery,
 * Browser, Editor, Notes, Calc, Clock, NetProbe, VulnAudit, CryptoLab, AuditLog,
 * Packages, Settings) + Phone Link over HMAC-SHA256 Wear Data Layer IPC.
 */
class MainActivity : Activity(), WatchOsEngine.UiObserver {
    // Classic Linux TTY palette — zero neon blue wash
    private val bg = Color.BLACK
    private val panelBg = Color.rgb(13, 17, 23)
    private val surfaceBg = Color.rgb(22, 27, 34)
    private val borderCol = Color.rgb(48, 54, 61)
    private val fg = Color.rgb(230, 237, 243)
    private val muted = Color.rgb(139, 148, 158)
    private val red = Color.rgb(248, 81, 73)
    private val amber = Color.rgb(210, 153, 34)

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val btPermReq = 41
    private var focusTimer: CountDownTimer? = null
    private var tickRunnable: Runnable? = null
    private var pinBuffer = ""
    private var fmDir = "/home/anish"
    private var editorPath = "/home/anish/Notes/checklist.md"
    private var netOut = "Enter an authorized host/IP and run probe."
    private var vulnOut = "Run local posture audit or enter an authorized URL/host."
    private var cryptoOut = "Offline hash, base64, hex, JWT, entropy & TOTP."
    private var calcExpr = "0xFF * 4"
    private var calcOut = "DEC: 1020 | HEX: 0x3FC"
    private var activeScroll: ScrollView? = null
    private val shellLog = ArrayList<String>().apply {
        add("AnishOS ${AnishProtocol.OS_VERSION} tty1")
        add("Type 'help' or tap quick cmds.")
    }

    private lateinit var rootFrame: FrameLayout
    private lateinit var hudRing: HudRingView
    private lateinit var mount: FrameLayout
    private lateinit var toastBar: TextView
    private val hideToast = Runnable { toastBar.visibility = View.GONE }

    private val engine get() = WatchOsEngine
    private val accent get() = Color.parseColor(engine.kernel.theme.accentHex)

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

        toastBar = tv("", 8f, fg, mono = true, bold = true).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = box(panelBg, accent, 4)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        rootFrame.addView(
            toastBar,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(18)
            }
        )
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

        if (savedInstanceState == null && engine.kernel.uptimeSec() < 4L) {
            renderBoot()
        } else {
            render()
        }
    }

    override fun onDestroy() {
        tickRunnable?.let { handler.removeCallbacks(it) }
        handler.removeCallbacks(hideToast)
        focusTimer?.cancel()
        worker.shutdown()
        engine.removeObserver(this)
        super.onDestroy()
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            val delta = -event.getAxisValue(MotionEvent.AXIS_SCROLL) * dp(28)
            activeScroll?.smoothScrollBy(0, delta.toInt())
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
    override fun onKernelAlert(level: String, message: String) = runOnUiThread { toast("[$level] $message") }
    override fun onKernelAod(enabled: Boolean) = runOnUiThread {
        window.attributes = window.attributes.apply {
            screenBrightness = if (enabled) 0.12f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        syncRing()
    }

    private fun syncRing() {
        val m = engine.hal.readMetrics()
        hudRing.accentColor = accent
        hudRing.batteryPct = m.batteryPct.coerceAtLeast(0)
        hudRing.ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        hudRing.aodDim = engine.kernel.aodEnabled
    }

    private fun toast(msg: String) {
        toastBar.text = msg.take(36)
        toastBar.background = box(panelBg, accent, 4)
        toastBar.visibility = View.VISIBLE
        handler.removeCallbacks(hideToast)
        handler.postDelayed(hideToast, 3000L)
    }

    private fun openView(view: String) {
        if (engine.kernel.locked && view != "lock" && view != "boot") {
            engine.kernel.activeView = "lock"
        } else {
            engine.kernel.activeView = view
            if (engine.kernel.getPackage(view) != null) engine.kernel.spawnProcess(view, "ui")
        }
        render()
        engine.publishTelemetry()
    }

    private fun render() {
        syncRing()
        val v = if (engine.kernel.locked && engine.kernel.activeView != "boot") "lock" else engine.kernel.activeView
        when (v) {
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

    // ---- Helpers ----
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun safePad(): Int =
        if (resources.configuration.isScreenRound) (resources.displayMetrics.widthPixels * 0.13f).toInt().coerceAtLeast(dp(18))
        else dp(10)

    private fun box(fill: Int, stroke: Int = borderCol, radius: Int = 6) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun tv(s: String, size: Float, color: Int = fg, bold: Boolean = false, mono: Boolean = true) =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color)
            typeface = if (mono && bold) Typeface.create("monospace", Typeface.BOLD)
            else if (mono) Typeface.MONOSPACE else Typeface.DEFAULT
            includeFontPadding = false
        }

    private fun vcol() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun gap(p: LinearLayout, h: Int) = p.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))

    private fun page(title: String): LinearLayout {
        val pad = safePad()
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setBackgroundColor(bg)
            setPadding(pad, dp(20), pad, dp(30))
        }
        activeScroll = scroll
        val col = vcol()
        val bar = hrow()
        bar.addView(tv("< ", 9.5f, accent, true).apply {
            setPadding(dp(2), dp(2), dp(4), dp(2))
            setOnClickListener { openView("home") }
        })
        bar.addView(tv(title, 9.5f, fg, true), LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(tv("tty1", 7f, muted))
        col.addView(bar)
        val divider = View(this).apply { setBackgroundColor(borderCol) }
        col.addView(divider, LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(4); bottomMargin = dp(6) })
        scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
        mount.removeAllViews()
        mount.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        scroll.requestFocus()
        return col
    }

    private fun btn(p: LinearLayout, label: String, color: Int = fg, stroke: Int = borderCol, fill: Int = surfaceBg, onClick: () -> Unit) {
        val b = tv(label, 8.2f, color, true).apply {
            gravity = Gravity.CENTER
            background = box(fill, stroke, 5)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { engine.hal.vibrateHaptic("TICK"); onClick() }
        }
        p.addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
    }

    private fun termBox(p: LinearLayout, text: String) {
        val t = tv(text, 7.2f, fg).apply {
            background = box(panelBg, borderCol, 5)
            setPadding(dp(7), dp(6), dp(7), dp(6))
            setTextIsSelectable(true)
        }
        p.addView(t, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
    }

    private fun input(p: LinearLayout, hint: String, value: String = ""): EditText {
        val e = EditText(this).apply {
            this.hint = hint
            setText(value)
            setHintTextColor(muted)
            setTextColor(fg)
            textSize = 8.5f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            background = box(panelBg, borderCol, 5)
            setPadding(dp(7), dp(5), dp(7), dp(5))
        }
        p.addView(e, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        return e
    }

    private fun barLine(label: String, pct: Int): String {
        val p = pct.coerceIn(0, 100)
        val filled = (p / 10).coerceIn(0, 10)
        return "$label [${"#".repeat(filled)}${".".repeat(10 - filled)}] ${p.toString().padStart(3)}%"
    }

    // ---- Core Screens ----
    private fun renderBoot() {
        engine.kernel.activeView = "boot"
        activeScroll = null
        val pad = safePad()
        val col = vcol().apply { gravity = Gravity.CENTER; setPadding(pad, dp(16), pad, dp(16)); setBackgroundColor(bg) }
        col.addView(tv("AnishOS ${AnishProtocol.OS_VERSION} tty1", 9.5f, accent, true))
        gap(col, 6)
        val logTv = tv("", 6.8f, fg)
        col.addView(logTv, LinearLayout.LayoutParams(-1, -2))
        mount.removeAllViews()
        mount.addView(col, FrameLayout.LayoutParams(-1, -1))
        val lines = engine.kernel.bootLogs.toList()
        var idx = 0
        val step = object : Runnable {
            override fun run() {
                if (engine.kernel.activeView != "boot") return
                if (idx < lines.size) {
                    logTv.text = lines.take(idx + 1).joinToString("\n")
                    idx++
                    handler.postDelayed(this, 160L)
                } else handler.postDelayed({ openView("home") }, 300L)
            }
        }
        handler.post(step)
    }

    private fun renderLock() {
        activeScroll = null
        val pad = safePad()
        val col = vcol().apply { gravity = Gravity.CENTER; setPadding(pad, dp(14), pad, dp(14)); setBackgroundColor(bg) }
        col.addView(tv(if (engine.kernel.runLevel == RunLevel.LOCKDOWN) "LOCKDOWN" else "LOGIN PIN", 10f, if (engine.kernel.runLevel == RunLevel.LOCKDOWN) red else accent, true))
        col.addView(tv("*".repeat(pinBuffer.length).padEnd(4, '_'), 13f, fg, true))
        gap(col, 6)
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "OK")).forEach { row ->
            val r = hrow()
            row.forEach { k ->
                val b = tv(k, 9f, if (k == "OK") bg else fg, true).apply {
                    gravity = Gravity.CENTER
                    background = box(if (k == "OK") accent else surfaceBg, borderCol, 5)
                    setPadding(0, dp(5), 0, dp(5))
                    setOnClickListener {
                        when (k) {
                            "C" -> pinBuffer = ""
                            "OK" -> {
                                if (engine.kernel.unlockWithPin(pinBuffer)) { pinBuffer = ""; toast("unlocked") }
                                else { pinBuffer = ""; toast("denied") }
                            }
                            else -> if (pinBuffer.length < 4) pinBuffer += k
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
        val col = page("anish@watch:~")

        // Live Linux status block (htop-inspired)
        val status = vcol().apply {
            background = box(panelBg, borderCol, 5)
            setPadding(dp(7), dp(6), dp(7), dp(6))
        }
        val top = hrow()
        top.addView(tv(hhmm, 15f, fg, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(tv(if (linked) "LINK:OK" else "LOCAL", 7.2f, if (linked) accent else amber, true))
        status.addView(top)
        status.addView(tv(barLine("BAT", m.batteryPct.coerceAtLeast(0)), 6.9f, accent))
        status.addView(tv(barLine("MEM", ramPct), 6.9f, fg))
        status.addView(tv("PID ${engine.kernel.listProcesses().size}  TRASH ${engine.kernel.vfs.listTrash().size}  ${m.kernelRelease.take(11)}", 6.6f, muted))
        col.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        // Clean list of real standalone OS apps
        col.addView(tv("APPLICATIONS (${engine.kernel.listPackages().size})", 7f, muted, true))
        gap(col, 3)
        engine.kernel.listPackages().forEach { pkg ->
            val r = hrow().apply {
                background = box(surfaceBg, borderCol, 4)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                setOnClickListener { openView(pkg.id) }
            }
            r.addView(tv("[${pkg.iconGlyph}]", 7.6f, accent, true))
            r.addView(tv(" ${pkg.name}", 8.2f, fg, true), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(tv(pkg.category.take(3), 6.6f, muted))
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
        }
        btn(col, "Phone Link / HMAC", accent) { openView("phone") }
        btn(col, "Lock Watch", red, red) { engine.kernel.lock("watch") }
    }

    private fun renderTerminal() {
        val col = page("terminal")
        termBox(col, shellLog.takeLast(14).joinToString("\n"))
        val cmdIn = input(col, "cmd (help, ls /, ps, trash)")
        fun exec(raw: String) {
            if (raw.isBlank()) return
            val out = engine.kernel.shellExecutor?.invoke(raw) ?: engine.shell.execute(raw)
            if (out == "__CLEAR__") shellLog.clear()
            else { shellLog.add("$ $raw"); if (out.isNotBlank()) shellLog.add(out.take(400)) }
            while (shellLog.size > 30) shellLog.removeAt(0)
            render()
        }
        btn(col, "RUN", bg, accent, accent) { exec(cmdIn.text.toString()) }
        val r = hrow()
        listOf("ps", "free", "ls /", "df").forEach { c ->
            val b = tv(c.substringBefore(" "), 7.4f, accent, true).apply {
                gravity = Gravity.CENTER
                background = box(surfaceBg, borderCol, 4)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnClickListener { exec(c) }
            }
            r.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(2) })
        }
        col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
    }

    private fun renderSysMon() {
        val m = engine.hal.readMetrics()
        val ramPct = ((m.ramUsedMb * 100) / m.ramTotalMb.coerceAtLeast(1)).coerceIn(0, 100)
        val diskUsedPct = (((m.storageTotalMb - m.storageFreeMb) * 100L) / m.storageTotalMb.coerceAtLeast(1L)).toInt().coerceIn(0, 100)
        val col = page("sysmon (htop)")
        termBox(
            col,
            "${barLine("BAT", m.batteryPct.coerceAtLeast(0))}\n" +
                "${barLine("MEM", ramPct)}\n" +
                "${barLine("DSK", diskUsedPct)}\n" +
                "Host: ${m.deviceModel}\nKern: ${m.kernelRelease}\nUp  : ${engine.kernel.uptimeSec()}s  IP: ${m.localIp}"
        )
        engine.kernel.listProcesses().forEach { p ->
            val r = hrow().apply {
                background = box(surfaceBg, borderCol, 4)
                setPadding(dp(6), dp(4), dp(6), dp(4))
            }
            r.addView(tv("${p.pid} ${p.name} ${p.ramMb}M", 7.3f, if (p.protected) accent else fg), LinearLayout.LayoutParams(0, -2, 1f))
            if (p.protected) r.addView(tv("SYS", 6.8f, muted))
            else r.addView(tv("KILL", 7f, red, true).apply {
                setOnClickListener { engine.kernel.killProcess(p.pid, "sysmon"); render() }
            })
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
        }
    }

    private fun renderFiles() {
        val col = page("files:$fmDir")
        if (fmDir != "/") btn(col, ".. parent") { fmDir = engine.kernel.vfs.normalize("$fmDir/.."); render() }
        val newIn = input(col, "new file name")
        btn(col, "+ Create File", accent) {
            val n = newIn.text.toString().trim()
            if (n.isNotEmpty()) {
                val target = engine.kernel.vfs.normalize("$fmDir/$n")
                engine.kernel.vfs.write(target, "")
                engine.persistVfs()
                editorPath = target
                openView("editor")
            }
        }
        engine.kernel.vfs.ls(fmDir).forEach { entry ->
            val full = engine.kernel.vfs.normalize(if (fmDir == "/") "/$entry" else "$fmDir/$entry")
            val r = hrow().apply {
                background = box(surfaceBg, borderCol, 4)
                setPadding(dp(6), dp(5), dp(6), dp(5))
            }
            r.addView(tv(entry, 7.6f, if (entry.endsWith("/")) accent else fg).apply {
                setOnClickListener {
                    if (entry.endsWith("/")) { fmDir = full; render() }
                    else { editorPath = full; openView("editor") }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!entry.endsWith("/")) {
                r.addView(tv("DEL", 6.8f, red, true).apply {
                    setOnClickListener {
                        engine.kernel.vfs.trash(full).onSuccess { toast("-> Trash"); engine.persistVfs() }
                            .onFailure { toast(it.message ?: "RO") }
                        render()
                    }
                })
            }
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
        }
    }

    private fun renderTrash() {
        val items = engine.kernel.vfs.listTrash()
        val col = page("trash (${items.size})")
        if (items.isEmpty()) termBox(col, "Recycle Bin is empty.\nDeleted files move here first.")
        else {
            items.forEach { entry ->
                termBox(col, "${entry.originalPath}\n${entry.sizeBytes}B")
                val r = hrow()
                r.addView(tv("RESTORE", 7.4f, accent, true).apply {
                    gravity = Gravity.CENTER; background = box(surfaceBg, accent, 4); setPadding(dp(6), dp(4), dp(6), dp(4))
                    setOnClickListener { engine.kernel.vfs.restoreFromTrash(entry.id); engine.persistVfs(); render() }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(3) })
                r.addView(tv("PURGE", 7.4f, red, true).apply {
                    gravity = Gravity.CENTER; background = box(surfaceBg, red, 4); setPadding(dp(6), dp(4), dp(6), dp(4))
                    setOnClickListener { engine.kernel.vfs.deleteTrashItem(entry.id); engine.persistVfs(); render() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            }
            btn(col, "EMPTY TRASH", red, red) { engine.kernel.vfs.emptyTrash(); engine.persistVfs(); toast("emptied"); render() }
        }
    }

    private fun renderGallery() {
        val col = page("gallery")
        val picDir = File(filesDir, "pictures").apply { mkdirs() }
        val files = picDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (files.isEmpty()) {
            // Render crisp Linux system diagnostic sample bitmap
            val bmp = Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.rgb(13, 17, 23))
            val p = Paint().apply { color = accent; textSize = 14f; typeface = Typeface.MONOSPACE; isAntiAlias = true }
            c.drawText("AnishOS", 14f, 36f, p)
            p.color = fg; p.textSize = 10f
            c.drawText("kernel: ${engine.hal.readMetrics().kernelRelease.take(12)}", 14f, 58f, p)
            c.drawText("/home/anish/Pictures", 14f, 76f, p)
            col.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            termBox(col, "No imported images yet.\nPush images from Phone Gallery or adb.")
        } else {
            files.take(6).forEach { f ->
                val bmp = BitmapFactory.decodeFile(f.absolutePath)
                if (bmp != null) {
                    col.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
                    termBox(col, "${f.name} (${bmp.width}x${bmp.height})")
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun renderBrowser() {
        val col = page("browser")
        val urlIn = input(col, "https://...", "https://anishkushwaha.co.in")
        val web = WebView(this).apply {
            settings.javaScriptEnabled = false
            webViewClient = WebViewClient()
            setBackgroundColor(panelBg)
        }
        btn(col, "GO (JS OFF)", accent) {
            val raw = urlIn.text.toString().trim()
            if (raw.isNotEmpty()) web.loadUrl(if (raw.startsWith("http")) raw else "https://$raw")
        }
        col.addView(web, LinearLayout.LayoutParams(-1, dp(160)).apply { bottomMargin = dp(6) })
        runCatching { web.loadUrl("https://anishkushwaha.co.in") }
    }

    private fun renderEditor(path: String) {
        val col = page("nano:${path.substringAfterLast('/')}")
        val content = engine.kernel.vfs.read(path).getOrElse { "" }
        val edit = EditText(this).apply {
            setText(content)
            setTextColor(fg)
            textSize = 7.6f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP
            minLines = 5
            background = box(panelBg, borderCol, 5)
            setPadding(dp(7), dp(6), dp(7), dp(6))
        }
        col.addView(edit, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        btn(col, "SAVE", bg, accent, accent) {
            engine.kernel.vfs.write(path, edit.text.toString())
                .onSuccess { engine.persistVfs(); toast("saved") }
                .onFailure { toast(it.message ?: "read-only") }
        }
        if (path.endsWith(".sh")) btn(col, "RUN SCRIPT") {
            val out = engine.shell.execute("sh $path")
            shellLog.add(out.take(400)); openView("terminal")
        }
        btn(col, "Files") { openView("files") }
    }

    private fun renderNotes() {
        val col = page("notes")
        val noteIn = input(col, "new note title")
        btn(col, "+ New Note", accent) {
            val n = noteIn.text.toString().trim().ifEmpty { "note_${System.currentTimeMillis() % 999}" }
            editorPath = "/home/anish/Notes/${n.removeSuffix(".md")}.md"
            engine.kernel.vfs.write(editorPath, "# $n\n")
            engine.persistVfs()
            openView("editor")
        }
        engine.kernel.vfs.ls("/home/anish/Notes").forEach { f ->
            btn(col, f) { editorPath = "/home/anish/Notes/$f"; openView("editor") }
        }
    }

    private fun renderCalc() {
        val col = page("calc (bc)")
        val exprIn = input(col, "expr (e.g. 0xFF*4)", calcExpr)
        btn(col, "EVAL", bg, accent, accent) {
            calcExpr = exprIn.text.toString()
            calcOut = CalcEngine.evaluate(calcExpr).fold({ CalcEngine.formatProgrammer(it) }, { "err: ${it.message}" })
            render()
        }
        termBox(col, calcOut)
    }

    private fun renderClock() {
        val col = page("clock / focus")
        val hhmm = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        termBox(col, "NOW  : $hhmm\nFOCUS: ${fmtFocus()} (${if (engine.kernel.focusRunning) "RUN" else "IDLE"})")
        btn(col, if (engine.kernel.focusRunning) "PAUSE" else "START 25m", bg, accent, accent) {
            handleFocusCmd(if (engine.kernel.focusRunning) "PAUSE" else "START:25")
        }
        btn(col, "RESET") { handleFocusCmd("RESET") }
    }

    private fun handleFocusCmd(cmd: String) {
        when {
            cmd.startsWith("START:") -> {
                cmd.removePrefix("START:").toLongOrNull()?.takeIf { it > 0 }?.let { engine.kernel.focusRemainingSec = it * 60L }
                if (!engine.kernel.focusRunning) {
                    engine.kernel.focusRunning = true
                    focusTimer?.cancel()
                    focusTimer = object : CountDownTimer(engine.kernel.focusRemainingSec * 1000L, 1000L) {
                        override fun onTick(ms: Long) {
                            engine.kernel.focusRemainingSec = (ms / 1000L).coerceAtLeast(0L)
                            if (engine.kernel.activeView == "clock") render()
                        }
                        override fun onFinish() {
                            engine.kernel.focusRunning = false; engine.kernel.focusRemainingSec = 0L
                            engine.hal.vibrateHaptic("ALERT"); toast("focus done"); render()
                        }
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
        val col = page("netprobe")
        val hostIn = input(col, "authorized host/IP", "anishkushwaha.co.in")
        val portIn = input(col, "ports (common|22,80,443)", "common")
        btn(col, "RUN PROBE", bg, accent, accent) {
            netOut = "Probing..."
            render()
            worker.execute {
                val res = NetProbeEngine.probeHost(hostIn.text.toString(), portIn.text.toString())
                engine.kernel.audit.record("netprobe", "probe", hostIn.text.toString())
                runOnUiThread { netOut = res; if (engine.kernel.activeView == "netprobe") render() }
            }
        }
        termBox(col, netOut)
    }

    private fun renderVulnAudit() {
        val col = page("vulnaudit")
        val targetIn = input(col, "authorized URL/host", "anishkushwaha.co.in")
        btn(col, "LOCAL POSTURE", accent) {
            val vr = engine.kernel.audit.verify()
            val dbg = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            vulnOut = VulnAuditEngine.auditLocalHost(
                LocalPostureInput(
                    androidApi = Build.VERSION.SDK_INT,
                    securityPatch = Build.VERSION.SECURITY_PATCH,
                    debuggable = dbg,
                    deviceLocked = engine.kernel.locked,
                    hmacArmed = engine.hasPairingSecret(),
                    auditValid = vr.valid,
                    auditEntries = vr.entries,
                    localIp = engine.hal.readMetrics().localIp
                )
            )
            render()
        }
        btn(col, "AUDIT TARGET") {
            vulnOut = "Auditing..."
            render()
            worker.execute {
                val res = VulnAuditEngine.auditRemote(targetIn.text.toString())
                engine.kernel.audit.record("vulnaudit", "audit", targetIn.text.toString())
                runOnUiThread { vulnOut = res; if (engine.kernel.activeView == "vulnaudit") render() }
            }
        }
        termBox(col, vulnOut)
    }

    private fun renderCryptoLab() {
        val col = page("cryptolab")
        val inTxt = input(col, "text / jwt / base32")
        btn(col, "SHA-256", accent) { cryptoOut = CryptoToolkit.hash("sha256", inTxt.text.toString()); render() }
        btn(col, "B64 ENC") { cryptoOut = CryptoToolkit.b64Encode(inTxt.text.toString()); render() }
        btn(col, "ENTROPY") { cryptoOut = CryptoToolkit.estimateEntropy(inTxt.text.toString()); render() }
        btn(col, "JWT CHECK") { cryptoOut = CryptoToolkit.inspectJwt(inTxt.text.toString()); render() }
        engine.getTotpSecret()?.let { s ->
            runCatching { CryptoToolkit.generateTotp(s) }.getOrNull()?.let { (c, rem) ->
                termBox(col, "TOTP: $c (${rem}s)")
            }
        }
        termBox(col, cryptoOut)
    }

    private fun renderAuditLog() {
        val col = page("auditlog")
        val vr = engine.kernel.audit.verify()
        termBox(col, "STATUS: ${if (vr.valid) "INTACT" else "TAMPERED"}\nENTRIES: ${vr.entries}\nHEAD: ${vr.headHash}\n\n${engine.kernel.audit.recent(6).joinToString("\n")}")
        btn(col, "VERIFY CHAIN", accent) { toast(if (engine.kernel.audit.verify().valid) "chain OK" else "TAMPERED!") }
    }

    private fun renderPackages() {
        val col = page("apkg (${engine.kernel.listPackages().size})")
        engine.kernel.listPackages().forEach { p ->
            termBox(col, "${p.id} v${p.version} [${if (p.system) "CORE" else "USER"}]\n${p.description}")
        }
    }

    private fun renderPhoneLink() {
        val col = page("phone-link")
        val prefs = getSharedPreferences(WearDataLayerService.PREFS, MODE_PRIVATE)
        val linked = prefs.getBoolean(WearDataLayerService.KEY_LINKED, false)
        val btOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) false else runCatching { (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true }.getOrDefault(false)
        termBox(col, "LINK: ${if (linked) "PAIRED" else "UNPAIRED"}\nHMAC: ${if (engine.hasPairingSecret()) "ARMED" else "NONE"}\nBT  : ${if (btOk) "ON" else "CHECK"}")
        btn(col, if (linked) "SEND HEARTBEAT" else "REQUEST LINK", bg, accent, accent) {
            if (linked) { engine.publishTelemetry(); toast("sent") }
            else {
                Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
                    if (nodes.isEmpty()) toast("no phone")
                    else nodes.forEach { n ->
                        Wearable.getMessageClient(this).sendMessage(n.id, WearDataLayerService.REQUEST_PATH, byteArrayOf())
                        toast("confirm on phone")
                    }
                }
            }
        }
        if (linked) btn(col, "REVOKE LINK", red, red) {
            prefs.getString(WearDataLayerService.KEY_LINKED_NODE, null)?.let {
                Wearable.getMessageClient(this).sendMessage(it, WearDataLayerService.LINK_REVOKED_PATH, byteArrayOf())
            }
            prefs.edit().remove(WearDataLayerService.KEY_LINKED_NODE).putBoolean(WearDataLayerService.KEY_LINKED, false).apply()
            engine.clearPairingSecret()
            render()
        }
        btn(col, "BT Settings") { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }

    private fun renderSettings() {
        val col = page("settings")
        val pinIn = input(col, "new 4-8 digit PIN")
        btn(col, "SET PIN", accent) {
            engine.kernel.changePin(pinIn.text.toString()).onSuccess { toast("PIN updated") }.onFailure { toast(it.message ?: "err") }
        }
        btn(col, if (engine.kernel.aodEnabled) "AOD: ON" else "AOD: OFF") {
            engine.kernel.setAod(!engine.kernel.aodEnabled, "watch"); render()
        }
        OsTheme.entries.forEach { th ->
            btn(col, "Theme: ${th.displayName}", Color.parseColor(th.accentHex)) {
                engine.kernel.setTheme(th, "watch"); render()
            }
        }
        btn(col, "REBOOT OS") { engine.kernel.boot(engine.kernel.vfs.exportPersistableSnapshot()); renderBoot() }
        btn(col, "PANIC LOCKDOWN", red, red) { engine.kernel.setRunLevel(RunLevel.LOCKDOWN, "watch") }
    }

    private fun renderCustomScript(id: String) {
        val pkg = engine.kernel.getPackage(id)
        val col = page(pkg?.name ?: id)
        val out = if (pkg?.entryType == "SCRIPT" && pkg.scriptBody.isNotBlank()) engine.shell.execute(pkg.scriptBody)
        else pkg?.description ?: "Running."
        termBox(col, out)
    }
}
