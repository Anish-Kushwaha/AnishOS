package com.anishexperiments.anishos

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.AppPackageManifest
import com.anishexperiments.anishos.protocol.Capability
import com.anishexperiments.anishos.protocol.CommandAck
import com.anishexperiments.anishos.protocol.CommandType
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RunLevel
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.Executors

/**
 * AnishOS v1.0 Mother Phone Master Control Plane.
 * Controls every Watch Guest OS subsystem over HMAC-SHA256 signed Wear Data Layer IPC,
 * deploys OTA .aapp packages, provides remote watchctl shell, full SecOps workbench,
 * and retains encrypted Supabase account auth.
 */
class PhoneMainActivity : Activity(), PhoneOsController.Observer {
    private val black = Color.rgb(3, 6, 11)
    private val surface = Color.rgb(9, 15, 25)
    private val surfaceAlt = Color.rgb(14, 24, 39)
    private val blue = Color.rgb(0, 183, 255)
    private val cyan = Color.rgb(65, 224, 255)
    private val white = Color.rgb(239, 248, 255)
    private val muted = Color.rgb(122, 152, 176)
    private val border = Color.rgb(20, 68, 98)
    private val green = Color.rgb(34, 229, 139)
    private val red = Color.rgb(239, 68, 68)
    private val amber = Color.rgb(245, 158, 11)

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var sessionStore: SecureSessionStore
    private lateinit var auth: PhoneAuthRepository
    private lateinit var contentMount: LinearLayout
    private lateinit var tabBar: LinearLayout

    private var currentTab = "deck"
    private var shellTarget = "PHONE" // PHONE or WATCH
    private var shellLines = ArrayList<String>().apply {
        add("AnishOS watchctl v${AnishProtocol.OS_VERSION}")
        add("Toggle target between PHONE (local) and WATCH (signed RPC).")
    }
    private var secOutput = "Run any defensive/researcher check below. Network checks target only the host you enter."
    private var authStatus = "Checking session…"
    private var cachedSessionEmail = ""

    private val ctrl get() = PhoneOsController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ctrl.ensureStarted(this)
        ctrl.addObserver(this)
        sessionStore = SecureSessionStore(this)
        auth = PhoneAuthRepository(sessionStore)
        window.statusBarColor = black
        window.navigationBarColor = black

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(black)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(10))
            setBackgroundColor(Color.rgb(5, 10, 18))
        }
        val topRow = hrow()
        topRow.addView(tv("⚚A⚚ ANISHOS", 14f, blue, true, true), LinearLayout.LayoutParams(0, -2, 1f))
        topRow.addView(tv("MASTER CTRL", 10f, cyan, true, true))
        header.addView(topRow)
        header.addView(tv("${AnishProtocol.OWNER_NAME} · ${AnishProtocol.ORG_NAME}", 10f, muted))
        outer.addView(header)

        val tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.rgb(5, 10, 18))
            setPadding(dp(14), dp(4), dp(14), dp(10))
        }
        tabBar = hrow()
        tabScroll.addView(tabBar)
        outer.addView(tabScroll)

        val pageScroll = ScrollView(this).apply {
            isFillViewport = true
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        contentMount = vcol()
        pageScroll.addView(contentMount)
        outer.addView(pageScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(outer)
        refreshAuthAsync()
        renderTab()
    }

    override fun onDestroy() {
        ctrl.removeObserver(this)
        executor.shutdown()
        super.onDestroy()
    }

    override fun onControllerUpdate() = runOnUiThread {
        if (currentTab == "deck" || currentTab == "ipc") renderTab()
    }

    override fun onAckReceived(ack: CommandAck) = runOnUiThread {
        if (currentTab == "shell") {
            shellLines.add("[WATCH ${if (ack.ok) "OK" else "ERR"}] ${ack.output}")
            while (shellLines.size > 50) shellLines.removeAt(0)
            renderTab()
        }
    }

    private fun refreshAuthAsync() {
        executor.execute {
            val session = auth.currentSession()
            runOnUiThread {
                if (session != null) {
                    cachedSessionEmail = session.email.ifBlank { session.userId.take(8) }
                    authStatus = "Signed in: $cachedSessionEmail"
                } else {
                    cachedSessionEmail = ""
                    authStatus = "Not signed in (local watch control still works after pairing)"
                }
                if (currentTab == "auth") renderTab()
            }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun vcol() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun gap(parent: LinearLayout, h: Int) = parent.addView(View(this), LinearLayout.LayoutParams(1, dp(h)))

    private fun box(fill: Int = surface, stroke: Int = border, r: Int = 14) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(r).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun tv(text: String, size: Float, color: Int = white, bold: Boolean = false, mono: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            typeface = when {
                mono && bold -> Typeface.create("monospace", Typeface.BOLD)
                mono -> Typeface.MONOSPACE
                bold -> Typeface.create("sans-serif-black", Typeface.BOLD)
                else -> Typeface.DEFAULT
            }
            includeFontPadding = false
        }

    private fun field(hint: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint
        setHintTextColor(muted)
        setTextColor(white)
        textSize = 13f
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = box(surfaceAlt, border, 10)
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }

    private fun card(title: String, subtitle: String? = null): LinearLayout {
        val c = vcol().apply {
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = box()
        }
        c.addView(tv(title.uppercase(), 10f, cyan, true, true))
        subtitle?.let { gap(c, 3); c.addView(tv(it, 11f, muted)) }
        gap(c, 9)
        contentMount.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        return c
    }

    private fun primaryBtn(label: String, bg: Int = blue, fg: Int = black, onClick: () -> Unit): TextView =
        tv(label.uppercase(), 11f, fg, true, true).apply {
            gravity = Gravity.CENTER
            background = box(bg, bg, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
        }

    private fun ghostBtn(label: String, stroke: Int = border, fg: Int = white, onClick: () -> Unit): TextView =
        tv(label.uppercase(), 10.5f, fg, true, true).apply {
            gravity = Gravity.CENTER
            background = box(surfaceAlt, stroke, 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { onClick() }
        }

    private fun renderTabs() {
        tabBar.removeAllViews()
        listOf(
            "deck" to "DECK",
            "apps" to ".AAPP",
            "vfs" to "ANISHFS",
            "shell" to "WATCHCTL",
            "secops" to "SECOPS",
            "ipc" to "IPC",
            "auth" to "AUTH"
        ).forEach { (id, label) ->
            val active = currentTab == id
            val b = tv(label, 10.5f, if (active) black else cyan, true, true).apply {
                background = box(if (active) blue else surface, border, 16)
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setOnClickListener { currentTab = id; renderTab() }
            }
            tabBar.addView(b, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
        }
    }

    private fun renderTab() {
        renderTabs()
        contentMount.removeAllViews()
        when (currentTab) {
            "deck" -> buildDeck()
            "apps" -> buildApps()
            "vfs" -> buildVfs()
            "shell" -> buildShell()
            "secops" -> buildSecOps()
            "ipc" -> buildIpc()
            "auth" -> buildAuth()
        }
    }

    private fun buildDeck() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val linked = prefs.getBoolean(PhoneDataLayerService.KEY_LINKED, false)
        val tel = ctrl.latestTelemetry

        val twin = card(
            "Watch Digital Twin",
            if (linked) "HMAC-SHA256 channel ${if (ctrl.hasSecret()) "ARMED" else "NEEDS RE-PAIR"}"
            else "No watch linked — open AUTH tab to pair."
        )
        if (tel != null) {
            twin.addView(
                tv(
                    "BAT: ${tel.batteryPct}%${if (tel.charging) " ⚡" else ""}   VIEW: ${tel.activeView}   RL: ${tel.runLevel.label}\n" +
                        "RAM: ${tel.ramUsedMb}/${tel.ramTotalMb}MB   PIDs: ${tel.processCount}   PKGs: ${tel.installedPkgCount}\n" +
                        "KERN: ${tel.hostKernelRelease} (API ${tel.hostAndroidApi})\n" +
                        "IP: ${tel.localIp}   DISK FREE: ${tel.storageFreeMb}MB\n" +
                        "AUDIT HEAD: ${tel.auditHeadHash}",
                    11f, white, mono = true
                )
            )
        } else {
            twin.addView(tv("Awaiting watch telemetry heartbeat…", 11.5f, muted, mono = true))
        }
        gap(twin, 8)
        twin.addView(primaryBtn("Pull Live Telemetry") { ctrl.sendCommand(CommandType.REQUEST_TELEMETRY) })
        gap(twin, 6)
        twin.addView(tv("Last: ${ctrl.lastAckLog}", 10f, muted, mono = true))

        val rpc = card("Instant Kernel Controls", "Signed RPCs executed directly by Watch AnishKernel")
        val r1 = hrow()
        r1.addView(ghostBtn("Ping Watch") { ctrl.sendCommand(CommandType.PING_HAPTIC) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        r1.addView(ghostBtn("Lock") { ctrl.sendCommand(CommandType.LOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        r1.addView(ghostBtn("Unlock") { ctrl.sendCommand(CommandType.UNLOCK_WATCH) }, LinearLayout.LayoutParams(0, -2, 1f))
        rpc.addView(r1)
        gap(rpc, 6)
        val r2 = hrow()
        r2.addView(ghostBtn("Focus 25m") { ctrl.sendCommand(CommandType.FOCUS_START, mapOf("minutes" to "25")) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        r2.addView(ghostBtn("AOD On") { ctrl.sendCommand(CommandType.SET_AOD, mapOf("enabled" to "true")) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        r2.addView(ghostBtn("Reboot") { ctrl.sendCommand(CommandType.REBOOT_OS) }, LinearLayout.LayoutParams(0, -2, 1f))
        rpc.addView(r2)
        gap(rpc, 6)
        rpc.addView(primaryBtn("PANIC LOCKDOWN", red, white) { ctrl.sendCommand(CommandType.PANIC_LOCKDOWN) })

        val alertCard = card("Push Watch Alert Overlay")
        val msgIn = field("Alert message…").apply { setText("SecOps check complete — all green") }
        alertCard.addView(msgIn)
        gap(alertCard, 6)
        val ar = hrow()
        listOf("OPS" to blue, "SEC" to amber, "CRITICAL" to red).forEach { (lvl, col) ->
            ar.addView(ghostBtn(lvl, col, col) {
                ctrl.sendCommand(CommandType.PUSH_ALERT, mapOf("level" to lvl, "msg" to msgIn.text.toString()))
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        }
        alertCard.addView(ar)

        val themeCard = card("Live Theme Engine & RunLevel")
        val tr = hrow()
        OsTheme.entries.take(3).forEach { th ->
            tr.addView(ghostBtn(th.id, Color.parseColor(th.accentHex), Color.parseColor(th.glowHex)) {
                ctrl.sendCommand(CommandType.SET_THEME, mapOf("theme" to th.id))
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        }
        themeCard.addView(tr)
        gap(themeCard, 5)
        val tr2 = hrow()
        listOf(RunLevel.NORMAL, RunLevel.FOCUS, RunLevel.STEALTH).forEach { rl ->
            tr2.addView(ghostBtn(rl.label) {
                ctrl.sendCommand(CommandType.SET_RUNLEVEL, mapOf("runlevel" to rl.label))
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        }
        themeCard.addView(tr2)

        val procCard = card("Remote Watch Processes (${tel?.processes?.size ?: 0})")
        if (tel?.processes.isNullOrEmpty()) {
            procCard.addView(tv("Pull telemetry to inspect watch PIDs.", 11f, muted))
        } else {
            tel!!.processes.forEach { p ->
                val row = hrow()
                row.addView(tv("${p.pid} · ${p.name} (${p.ramMb}M)", 11f, white, mono = true), LinearLayout.LayoutParams(0, -2, 1f))
                if (p.protected) row.addView(tv("SYS", 9.5f, muted, true, true))
                else row.addView(ghostBtn("Kill", red, red) { ctrl.sendCommand(CommandType.KILL_PROCESS, mapOf("pid" to p.pid.toString())) })
                procCard.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
            }
        }
    }

    private fun buildApps() {
        val c = card("OTA Package Repository (.aapp)", "Deploy live script apps onto Watch /apps — no APK rebuild needed.")
        ctrl.catalog.forEach { pkg ->
            val installed = ctrl.latestTelemetry?.installedPkgs?.contains(pkg.id) == true
            val row = hrow()
            val copy = vcol()
            copy.addView(tv("${pkg.iconGlyph} ${pkg.name} v${pkg.version}", 12f, white, true, true))
            copy.addView(tv(pkg.description, 10.5f, muted))
            row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(
                if (installed) ghostBtn("Remove", red, red) { ctrl.sendCommand(CommandType.REMOVE_PKG, mapOf("id" to pkg.id)) }
                else primaryBtn("Deploy") { ctrl.sendCommand(CommandType.INSTALL_PKG, mapOf("manifest" to pkg.encode())) }
            )
            c.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }

        val custom = card("Build & Push Custom .aapp Script")
        val idIn = field("id (lowercase, e.g. mycheck)")
        val nameIn = field("Display name")
        val scriptIn = field("AnishShell script (e.g. uname -a; audit verify)")
        custom.addView(idIn); gap(custom, 5)
        custom.addView(nameIn); gap(custom, 5)
        custom.addView(scriptIn); gap(custom, 8)
        custom.addView(primaryBtn("Deploy Custom App to Watch") {
            val id = idIn.text.toString().trim().lowercase()
            if (id.isNotBlank()) {
                val pkg = AppPackageManifest(
                    id = id,
                    name = nameIn.text.toString().ifBlank { id },
                    iconGlyph = ">>",
                    version = "1.0.0",
                    description = "Custom script deployed from Mother Phone",
                    category = "CUSTOM",
                    ramBudgetMb = 6,
                    capabilities = setOf(Capability.CAP_VFS_READ, Capability.CAP_SEC_AUDIT),
                    entryType = "SCRIPT",
                    scriptBody = scriptIn.text.toString().ifBlank { "uname -a" }
                )
                ctrl.sendCommand(CommandType.INSTALL_PKG, mapOf("manifest" to pkg.encode()))
            }
        })
    }

    private fun buildVfs() {
        val pushCard = card("Push File into Watch AnishFS")
        val pathIn = field("/vault/note.txt").apply { setText("/vault/from_phone.txt") }
        val bodyIn = field("File content…").apply { setText("Mission sync from Anish Mother Phone.") }
        pushCard.addView(pathIn); gap(pushCard, 5)
        pushCard.addView(bodyIn); gap(pushCard, 8)
        pushCard.addView(primaryBtn("Write to Watch VFS") {
            ctrl.sendCommand(CommandType.WRITE_VFS, mapOf("path" to pathIn.text.toString(), "content" to bodyIn.text.toString()))
        })

        val phoneVfs = card("Local Phone /proc & AnishFS")
        listOf("/proc/version", "/proc/uptime", "/sys/power/battery", "/dev/net0", "/etc/identity").forEach { path ->
            val content = ctrl.kernel.vfs.read(path).getOrElse { it.message.orEmpty() }
            phoneVfs.addView(tv(path, 10.5f, cyan, true, true))
            phoneVfs.addView(tv(content, 10f, white, mono = true))
            gap(phoneVfs, 6)
        }
    }

    private fun buildShell() {
        val c = card("watchctl · Dual-Target Shell", "Target: $shellTarget")
        val modeRow = hrow()
        modeRow.addView(
            if (shellTarget == "PHONE") primaryBtn("Phone Local") { shellTarget = "PHONE"; renderTab() }
            else ghostBtn("Phone Local") { shellTarget = "PHONE"; renderTab() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) }
        )
        modeRow.addView(
            if (shellTarget == "WATCH") primaryBtn("Watch Remote") { shellTarget = "WATCH"; renderTab() }
            else ghostBtn("Watch Remote") { shellTarget = "WATCH"; renderTab() },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        c.addView(modeRow)
        gap(c, 8)

        val logTv = tv(shellLines.takeLast(24).joinToString("\n"), 10.5f, white, mono = true).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = box(Color.rgb(4, 8, 14), border, 10)
            setTextIsSelectable(true)
        }
        c.addView(logTv)
        gap(c, 8)

        val cmdIn = field("ps | free | audit verify | sec cidr 10.0.0.0/8")
        c.addView(cmdIn)
        gap(c, 6)
        c.addView(primaryBtn("Execute on $shellTarget") {
            val line = cmdIn.text.toString().trim()
            if (line.isBlank()) return@primaryBtn
            cmdIn.setText("")
            shellLines.add("[$shellTarget]$ $line")
            if (shellTarget == "PHONE") {
                executor.execute {
                    val out = ctrl.shell.execute(line)
                    runOnUiThread {
                        if (out == "__CLEAR__") shellLines.clear() else if (out.isNotBlank()) shellLines.add(out)
                        while (shellLines.size > 50) shellLines.removeAt(0)
                        renderTab()
                    }
                }
            } else {
                ctrl.sendCommand(CommandType.EXEC_SHELL, mapOf("cmd" to line))
                renderTab()
            }
        })
    }

    private fun buildSecOps() {
        val c = card("Cybersecurity Researcher Workbench", "Authorized defensive & diagnostic utilities (real executions).")
        val targetIn = field("Target host / URL / IP / CIDR / JWT / text").apply { setText("anishkushwaha.co.in") }
        val portIn = field("Port (optional, default 443)").apply { setText("443") }
        c.addView(targetIn); gap(c, 5)
        c.addView(portIn); gap(c, 8)

        fun runSec(cmd: String) {
            secOutput = "Running: $cmd …"
            renderTab()
            executor.execute {
                val out = ctrl.shell.execute(cmd)
                runOnUiThread {
                    secOutput = out
                    if (currentTab == "secops") renderTab()
                }
            }
        }

        val r1 = hrow()
        r1.addView(ghostBtn("HTTP Headers") { runSec("sec headers ${targetIn.text}") }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r1.addView(ghostBtn("TLS Cert") { runSec("sec tls ${targetIn.text} ${portIn.text.ifBlank { "443" }}") }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r1); gap(c, 5)

        val r2 = hrow()
        r2.addView(ghostBtn("DNS") { runSec("sec dns ${targetIn.text}") }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        r2.addView(ghostBtn("TCP Check") { runSec("sec tcp ${targetIn.text} ${portIn.text.ifBlank { "443" }}") }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r2); gap(c, 5)

        val r3 = hrow()
        r3.addView(ghostBtn("SHA-256") { runSec("sec hash sha256 \"${targetIn.text}\"") }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r3.addView(ghostBtn("CIDR") { runSec("sec cidr ${targetIn.text}") }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r3.addView(ghostBtn("JWT") { runSec("sec jwt ${targetIn.text}") }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r3); gap(c, 5)

        val r4 = hrow()
        r4.addView(ghostBtn("PW Entropy") { runSec("sec pw \"${targetIn.text}\"") }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r4.addView(ghostBtn("Audit Verify") { runSec("audit verify") }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        r4.addView(ghostBtn("OWASP Ref") { runSec("sec ref owasp") }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(r4); gap(c, 8)

        val outView = tv(secOutput, 10.5f, white, mono = true).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = box(Color.rgb(4, 8, 14), border, 10)
            setTextIsSelectable(true)
        }
        c.addView(outView); gap(c, 6)
        c.addView(primaryBtn("Push Summary to Watch Alert") {
            ctrl.sendCommand(CommandType.PUSH_ALERT, mapOf("level" to "SEC", "msg" to secOutput.lines().firstOrNull().orEmpty().take(48)))
        })
    }

    private fun buildIpc() {
        val c = card("Signed IPC & Syscall Stream", "HMAC-SHA256 Watch ↔ Mother Phone frames")
        if (ctrl.ipcLogs.isEmpty()) c.addView(tv("No IPC frames captured yet.", 11f, muted, mono = true))
        else ctrl.ipcLogs.forEach { line ->
            c.addView(tv(line, 10f, white, mono = true), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        }
        gap(c, 6)
        c.addView(ghostBtn("Clear Log") { ctrl.ipcLogs.clear(); renderTab() })
    }

    private fun buildAuth() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val pending = prefs.getBoolean(PhoneDataLayerService.KEY_PENDING, false)
        val linked = prefs.getBoolean(PhoneDataLayerService.KEY_LINKED, false)

        val pairCard = card("Watch Pairing & HMAC Key Exchange")
        pairCard.addView(
            tv(
                when {
                    linked -> "STATUS: LINKED\nHMAC-SHA256 Key: ${if (ctrl.hasSecret()) "ARMED" else "MISSING — RE-PAIR"}"
                    pending -> "STATUS: PENDING WATCH REQUEST\nTap Accept to exchange a fresh 256-bit HMAC key."
                    else -> "STATUS: NOT LINKED\nOpen AnishOS on your watch → Phone Link → Request Link."
                },
                11.5f, if (linked) green else cyan, mono = true
            )
        )
        gap(pairCard, 8)
        if (pending) pairCard.addView(primaryBtn("Accept Watch & Arm HMAC") { acceptRequest() })
        if (linked) pairCard.addView(ghostBtn("Revoke Watch Link", red, red) { revokeLink() })

        val acctCard = card("Supabase Cloud Account", authStatus)
        val emailIn = field("Email").apply { if (cachedSessionEmail.isNotBlank()) setText(cachedSessionEmail) }
        val passIn = field("Password", password = true)
        acctCard.addView(emailIn); gap(acctCard, 5)
        acctCard.addView(passIn); gap(acctCard, 8)
        val ar = hrow()
        ar.addView(primaryBtn("Sign In") {
            executor.execute {
                try {
                    val s = auth.signIn(emailIn.text.toString().trim(), passIn.text.toString())
                    runOnUiThread { authStatus = "Signed in: ${s.email}"; renderTab() }
                } catch (e: Exception) {
                    runOnUiThread { authStatus = "Error: ${e.message}"; renderTab() }
                }
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        ar.addView(ghostBtn("Sign Out") {
            executor.execute { auth.signOut(); runOnUiThread { authStatus = "Signed out"; cachedSessionEmail = ""; renderTab() } }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        acctCard.addView(ar)
    }

    private fun acceptRequest() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val nodeId = prefs.getString(PhoneDataLayerService.KEY_PENDING_NODE, null) ?: return
        val secretB64 = ctrl.generateAndStoreSecret()
        Wearable.getMessageClient(this)
            .sendMessage(nodeId, PhoneDataLayerService.LINK_ACCEPTED_PATH, secretB64.toByteArray(Charsets.UTF_8))
            .addOnSuccessListener {
                prefs.edit()
                    .putString(PhoneDataLayerService.KEY_LINKED_NODE, nodeId)
                    .putBoolean(PhoneDataLayerService.KEY_LINKED, true)
                    .putBoolean(PhoneDataLayerService.KEY_PENDING, false)
                    .apply()
                ctrl.logIpc("SEC: Sent HMAC key & accepted node $nodeId")
                sessionStore.load()?.let { session ->
                    executor.execute { runCatching { auth.registerPendingWatch(session, "AnishOS Watch", "Wear OS") } }
                }
                renderTab()
            }
    }

    private fun revokeLink() {
        val prefs = getSharedPreferences(PhoneDataLayerService.PREFS, MODE_PRIVATE)
        val nodeId = prefs.getString(PhoneDataLayerService.KEY_LINKED_NODE, null)
        if (!nodeId.isNullOrBlank()) {
            Wearable.getMessageClient(this).sendMessage(nodeId, PhoneDataLayerService.LINK_REVOKED_PATH, byteArrayOf())
        }
        prefs.edit().remove(PhoneDataLayerService.KEY_LINKED_NODE).putBoolean(PhoneDataLayerService.KEY_LINKED, false).putBoolean(PhoneDataLayerService.KEY_PENDING, false).apply()
        ctrl.clearSecret()
        renderTab()
    }
}
