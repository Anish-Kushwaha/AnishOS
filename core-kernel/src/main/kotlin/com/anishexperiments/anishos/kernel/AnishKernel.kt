package com.anishexperiments.anishos.kernel

import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.AppPackageManifest
import com.anishexperiments.anishos.protocol.Capability
import com.anishexperiments.anishos.protocol.CommandAck
import com.anishexperiments.anishos.protocol.CommandType
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.ProcessSnapshot
import com.anishexperiments.anishos.protocol.RemoteCommand
import com.anishexperiments.anishos.protocol.RunLevel
import com.anishexperiments.anishos.protocol.WatchTelemetry
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

data class HostMetrics(
    val hostname: String,
    val deviceModel: String,
    val androidApi: Int,
    val kernelRelease: String,
    val cpuAbi: String,
    val cpuCores: Int,
    val batteryPct: Int,
    val charging: Boolean,
    val ramUsedMb: Int,
    val ramTotalMb: Int,
    val storageFreeMb: Long,
    val storageTotalMb: Long,
    val localIp: String,
    val hostUptimeSec: Long,
    val procVersion: String = "Linux version unavailable",
    val procMemInfo: String = "",
    val procCpuInfo: String = ""
)

interface HostBridge {
    fun readMetrics(): HostMetrics
    fun vibrateHaptic(pattern: String)
    fun setAodMode(enabled: Boolean)
    fun onAlert(level: String, message: String)
    fun onNavigate(viewId: String)
    fun onStateChanged()
}

data class ProcessEntry(
    val pid: Int,
    val name: String,
    val pkgId: String,
    var state: String,
    val ramMb: Int,
    val protected: Boolean,
    val startedAtMs: Long,
    val capabilities: Set<Capability>,
    val owner: String = "root"
) {
    fun snapshot(): ProcessSnapshot = ProcessSnapshot(pid, name, pkgId, ramMb, state, protected)
}

/**
 * AnishKernel v2 — Linux-structured microkernel hosting 16 standalone native OS apps
 * (Terminal, SysMon, Files, Trash, Gallery, Browser, Editor, Notes, Calc, Clock,
 * NetProbe, VulnAudit, CryptoLab, AuditLog, Packages, Settings) over AnishFS & HAL.
 */
class AnishKernel(
    private val role: String,
    val host: HostBridge,
    val vfs: AnishVfs = AnishVfs(),
    val audit: AuditChain = AuditChain(vfs)
) {
    val bootLogs = CopyOnWriteArrayList<String>()
    val env = ConcurrentHashMap<String, String>()
    val sovereign: SovereignStore = SovereignStore(vfs)
    private val processes = ConcurrentHashMap<Int, ProcessEntry>()
    private val packages = ConcurrentHashMap<String, AppPackageManifest>()
    private val nextPid = AtomicInteger(100)

    @Volatile var runLevel: RunLevel = RunLevel.BOOT
        private set
    @Volatile var theme: OsTheme = OsTheme.SOVEREIGN_TEAL
        private set
    @Volatile var locked: Boolean = false
        private set
    @Volatile var aodEnabled: Boolean = false
        private set
    @Volatile var activeView: String = "home"
    @Volatile var focusRemainingSec: Long = 25 * 60L
    @Volatile var focusRunning: Boolean = false
    @Volatile var bootedAtMs: Long = System.currentTimeMillis()
        private set
    @Volatile var vaultPinHash: String = AuditChain.sha256Hex("2026")
    @Volatile var failedPinAttempts: Int = 0
        private set
    @Volatile var pinLockoutUntilMs: Long = 0L
        private set

    fun isDefaultPin(): Boolean = vaultPinHash == AuditChain.sha256Hex("2026")
    fun pinLockoutRemainingSec(nowMs: Long = System.currentTimeMillis()): Long =
        ((pinLockoutUntilMs - nowMs) / 1000L).coerceAtLeast(0L)

    var shellExecutor: ((String) -> String)? = null
    var onFocusAction: ((String) -> Unit)? = null

    init {
        initDefaultPackages()
    }

    fun boot(persistedVfsSnapshot: String? = null): List<String> {
        bootLogs.clear()
        processes.clear()
        bootedAtMs = System.currentTimeMillis()
        runLevel = RunLevel.BOOT

        logBoot("[0.00] POST  ${AnishProtocol.OS_NAME} ${AnishProtocol.OS_VERSION} (${AnishProtocol.OS_CODENAME})")
        val metrics = host.readMetrics()
        logBoot("[0.03] HAL   ${metrics.deviceModel} API-${metrics.androidApi} ${metrics.cpuAbi} x${metrics.cpuCores}")
        logBoot("[0.06] LINUX ${metrics.kernelRelease}")

        mountBaseVfs(metrics)
        if (!persistedVfsSnapshot.isNullOrBlank()) {
            vfs.importPersistableSnapshot(persistedVfsSnapshot)
            audit.reloadFromVfs()
            loadPersistedPackages()
            vfs.read("/etc/shadow.hash").getOrNull()?.trim()?.takeIf { it.length == 64 }?.let {
                vaultPinHash = it
            }
            logBoot("[0.11] VFS   mounted AnishFS (restored snapshot)")
        } else {
            logBoot("[0.11] VFS   mounted AnishFS + Trash")
        }

        spawnDaemon(1, "anishd", "init", 12, Capability.entries.toSet())
        spawnDaemon(2, "hald", "hal", 16, setOf(Capability.CAP_HAL_HAPTIC, Capability.CAP_HAL_SENSORS))
        spawnDaemon(3, "ipcd", "ipc", 14, setOf(Capability.CAP_PHONE_RPC, Capability.CAP_ALERT_PUSH))
        spawnDaemon(4, "auditd", "audit", 8, setOf(Capability.CAP_SEC_AUDIT, Capability.CAP_VFS_WRITE))
        spawnDaemon(5, "trashd", "trash", 6, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE))
        spawnDaemon(6, "secd", "sec", 10, setOf(Capability.CAP_CRYPTO, Capability.CAP_SEC_AUDIT, Capability.CAP_NET_DIAG))
        logBoot("[0.18] INIT  6 core daemons active")

        env["OS"] = "${AnishProtocol.OS_NAME}/${AnishProtocol.OS_VERSION}"
        env["USER"] = "anish"
        env["HOME"] = "/home/anish"
        env["HOSTNAME"] = metrics.hostname
        env["ROLE"] = role
        env["ORG"] = AnishProtocol.ORG_NAME
        env["MODE"] = RunLevel.NORMAL.label
        env["THEME"] = theme.id

        runLevel = RunLevel.NORMAL
        audit.record("anishd", "boot.complete", "role=$role api=${metrics.androidApi} kern=${metrics.kernelRelease}")
        logBoot("[0.24] SEC   audit=${audit.head().take(8)} mode=STRICT")
        logBoot("[0.28] READY ${AnishProtocol.OWNER_NAME} · tty1")
        host.onStateChanged()
        return bootLogs.toList()
    }

    private fun logBoot(line: String) { bootLogs.add(line) }

    private fun mountBaseVfs(initial: HostMetrics) {
        vfs.seed(
            "/boot/manifest",
            "os=${AnishProtocol.OS_NAME}\nversion=${AnishProtocol.OS_VERSION}\ncodename=${AnishProtocol.OS_CODENAME}\nrole=$role\nhost_api=${initial.androidApi}\nverified=true",
            mode = "0444", readOnly = true
        )
        vfs.seed(
            "/etc/identity",
            "OWNER=${AnishProtocol.OWNER_NAME}\nROLE=Founder & CEO, ${AnishProtocol.ORG_NAME}\nMOTTO=${AnishProtocol.MOTTO}\nQUOTE=${AnishProtocol.SIGNATURE_QUOTE}\nWEB=https://anishkushwaha.co.in",
            mode = "0444", readOnly = true
        )
        vfs.seed("/etc/hostname", initial.hostname, mode = "0644")
        vfs.seed(
            "/etc/fstab",
            "anishfs   /           memfs+aes   rw,nodev  0 0\nproc      /proc       linux-hal   ro        0 0\nsysfs     /sys        linux-hal   ro        0 0\ndevtmpfs  /dev        linux-hal   ro        0 0\ntrashfs   /home/anish/.local/share/Trash rw 0 0",
            mode = "0444", readOnly = true
        )
        vfs.seed(
            "/etc/os-release",
            "NAME=\"AnishOS\"\nPRETTY_NAME=\"AnishOS ${AnishProtocol.OS_VERSION} (${AnishProtocol.OS_CODENAME})\"\nID=anishos\nHOME_URL=\"https://anishkushwaha.co.in\"",
            mode = "0444", readOnly = true
        )
        vfs.seed(
            "/home/anish/welcome.txt",
            "AnishOS Linux-styled Guest OS\nTry: ls /, ps, free, df, cat /etc/os-release, trash list, calc 255*4, sec help",
            mode = "0644", owner = "anish"
        )
        vfs.seed(
            "/home/anish/Notes/checklist.md",
            "# AnishOS Research Notes\n- Verify HTTP headers & TLS posture\n- Check AuditChain integrity weekly\n- Keep keys strictly in Keystore",
            mode = "0644", owner = "anish"
        )
        vfs.seed(
            "/home/anish/Scripts/sysinfo.sh",
            "uname -a\nuptime\nfree\ndf\naudit verify",
            mode = "0755", owner = "anish"
        )
        vfs.seed(
            "/home/anish/.bookmarks",
            "Anish Enterprises|https://anishkushwaha.co.in\nAnish Portfolio|https://anish-kushwaha.online\nGitHub|https://github.com/Anish-Kushwaha\nOWASP|https://owasp.org",
            mode = "0644", owner = "anish"
        )
        vfs.seed("/home/anish/.history", "", mode = "0644", owner = "anish")
        vfs.seed(
            "/vault/security_policy.txt",
            "Rule 1: Keys stay in Android Keystore, never on the wrist.\nRule 2: NetProbe & VulnAudit target authorized hosts only.\nRule 3: Verify HMAC-SHA256 & AuditChain regularly.",
            mode = "0600", owner = "anish"
        )

        // Live Linux /proc, /sys, /dev virtual mounts wired to real host HAL
        vfs.mountVirtual("/proc/version") { host.readMetrics().procVersion }
        vfs.mountVirtual("/proc/uptime") {
            val m = host.readMetrics()
            "os_uptime=${uptimeSec()}s host_uptime=${m.hostUptimeSec}s"
        }
        vfs.mountVirtual("/proc/meminfo") {
            val m = host.readMetrics()
            m.procMemInfo.ifBlank { "HostMemTotal: ${m.ramTotalMb} MB\nHostMemUsed: ${m.ramUsedMb} MB\nGuestRamUsed: ${totalRamUsedMb()} MB" }
        }
        vfs.mountVirtual("/proc/cpuinfo") {
            val m = host.readMetrics()
            m.procCpuInfo.ifBlank { "Arch: ${m.cpuAbi}\nCores: ${m.cpuCores}\nModel: ${m.deviceModel}" }
        }
        vfs.mountVirtual("/proc/ps") {
            listProcesses().joinToString("\n") { "${it.pid}\t${it.state}\t${it.ramMb}M\t${it.name}" }
        }
        vfs.mountVirtual("/sys/power/battery") {
            val m = host.readMetrics()
            "capacity=${m.batteryPct}%\ncharging=${m.charging}\naod=$aodEnabled"
        }
        vfs.mountVirtual("/sys/os/runlevel") { "${runLevel.code} ${runLevel.label}" }
        vfs.mountVirtual("/sys/os/theme") { "${theme.id} (${theme.displayName})" }
        vfs.mountVirtual("/dev/net0") {
            val m = host.readMetrics()
            "ip=${m.localIp}\nhost=${m.hostname}\nrole=$role"
        }
        vfs.mountVirtual("/dev/disk0") {
            val m = host.readMetrics()
            "free_mb=${m.storageFreeMb}\ntotal_mb=${m.storageTotalMb}"
        }
        packages.values.forEach { writePackageManifest(it) }
    }

    private fun initDefaultPackages() {
        listOf(
            AppPackageManifest("terminal", "Terminal", ">_", "2.0.0", "POSIX shell & script runner", "SYSTEM", 10, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE, Capability.CAP_PROC_ADMIN, Capability.CAP_SEC_AUDIT), system = true),
            AppPackageManifest("sysmon", "SysMon", "##", "2.0.0", "htop CPU/RAM/disk/PID monitor", "SYSTEM", 9, setOf(Capability.CAP_PROC_ADMIN), system = true),
            AppPackageManifest("files", "Files", "[]", "2.0.0", "File manager + CRUD + search", "SYSTEM", 10, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE), system = true),
            AppPackageManifest("trash", "Trash", "XX", "2.0.0", "Recycle bin (restore & empty)", "SYSTEM", 6, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE), system = true),
            AppPackageManifest("gallery", "Gallery", "<>", "2.0.0", "Image viewer, hash & import", "MEDIA", 14, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE), system = false),
            AppPackageManifest("browser", "Browser", "@@", "2.0.0", "Embedded WebView + bookmarks", "NET", 24, setOf(Capability.CAP_NET_DIAG), system = false),
            AppPackageManifest("editor", "Editor", "ed", "2.0.0", "nano-style text & .sh editor", "APPS", 8, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE), system = false),
            AppPackageManifest("notes", "Notes", "nt", "2.0.0", "Persistent markdown notes", "APPS", 7, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE), system = false),
            AppPackageManifest("calc", "Calc", "+=", "2.0.0", "Math + HEX/BIN programmer calc", "APPS", 5, emptySet(), system = false),
            AppPackageManifest("clock", "Clock", "00", "2.0.0", "Clock, stopwatch & focus timer", "APPS", 6, setOf(Capability.CAP_HAL_HAPTIC), system = false),
            AppPackageManifest("netprobe", "NetProbe", "np", "2.0.0", "Authorized TCP/port & DNS probe", "SECOPS", 14, setOf(Capability.CAP_NET_DIAG, Capability.CAP_SEC_AUDIT), system = true),
            AppPackageManifest("vulnaudit", "VulnAudit", "va", "2.0.0", "Defensive config & posture scan", "SECOPS", 16, setOf(Capability.CAP_NET_DIAG, Capability.CAP_SEC_AUDIT), system = true),
            AppPackageManifest("cryptolab", "CryptoLab", "cr", "2.0.0", "Hash, B64, JWT, entropy & TOTP", "SECOPS", 10, setOf(Capability.CAP_CRYPTO), system = true),
            AppPackageManifest("auditlog", "AuditLog", "au", "2.0.0", "Hash-chained log verifier", "SECOPS", 8, setOf(Capability.CAP_SEC_AUDIT), system = true),
            AppPackageManifest("apkg", "Packages", "pk", "2.0.0", "OTA .aapp manager", "SYSTEM", 7, setOf(Capability.CAP_VFS_WRITE), system = true),
            AppPackageManifest("settings", "Settings", "::", "2.0.0", "Themes, PIN, pairing & info", "SYSTEM", 7, setOf(Capability.CAP_SEC_AUDIT, Capability.CAP_HAL_HAPTIC), system = true)
        ).forEach { packages[it.id] = it }
    }

    private fun writePackageManifest(pkg: AppPackageManifest) {
        vfs.seed("/apps/${pkg.id}.aapp", pkg.encode(), mode = if (pkg.system) "0444" else "0644", owner = "apkg", readOnly = false)
    }

    private fun loadPersistedPackages() {
        vfs.ls("/apps").filter { it.endsWith(".aapp") }.forEach { file ->
            val raw = vfs.read("/apps/$file").getOrNull() ?: return@forEach
            runCatching { AppPackageManifest.decode(raw) }.getOrNull()?.let { packages[it.id] = it }
        }
    }

    private fun spawnDaemon(pid: Int, name: String, pkgId: String, ramMb: Int, caps: Set<Capability>) {
        processes[pid] = ProcessEntry(pid, name, pkgId, "RUNNING", ramMb, protected = true, System.currentTimeMillis(), caps, "root")
    }

    fun uptimeSec(): Long = ((System.currentTimeMillis() - bootedAtMs) / 1000L).coerceAtLeast(0L)
    fun listProcesses(): List<ProcessEntry> = processes.values.sortedBy { it.pid }
    fun listPackages(): List<AppPackageManifest> = packages.values.sortedWith(compareBy({ it.category }, { it.name }))
    fun getPackage(id: String): AppPackageManifest? = packages[id]
    fun totalRamUsedMb(): Int = processes.values.filter { it.state != "KILLED" }.sumOf { it.ramMb }

    fun spawnProcess(pkgId: String, actor: String = "shell"): Result<ProcessEntry> {
        if (runLevel == RunLevel.LOCKDOWN && pkgId != "settings" && pkgId != "auditlog" && pkgId != "vulnaudit") {
            audit.record(actor, "proc.spawn.denied", "$pkgId blocked in LOCKDOWN")
            return Result.failure(SecurityException("Denied: OS is in LOCKDOWN mode"))
        }
        val pkg = packages[pkgId] ?: return Result.failure(NoSuchElementException("Package not installed: $pkgId"))
        processes.values.firstOrNull { it.pkgId == pkgId && it.state == "RUNNING" }?.let { return Result.success(it) }
        val pid = nextPid.incrementAndGet()
        val entry = ProcessEntry(pid, pkg.id, pkg.id, "RUNNING", pkg.ramBudgetMb, protected = false, System.currentTimeMillis(), pkg.capabilities, actor)
        processes[pid] = entry
        audit.record(actor, "proc.spawn", "pid=$pid pkg=$pkgId")
        host.onStateChanged()
        return Result.success(entry)
    }

    fun killProcess(pid: Int, actor: String = "shell"): Result<String> {
        val entry = processes[pid] ?: return Result.failure(NoSuchElementException("PID $pid not found"))
        if (entry.protected) {
            audit.record(actor, "proc.kill.denied", "pid=$pid (${entry.name})")
            return Result.failure(SecurityException("Denied: ${entry.name} (PID $pid) is a protected daemon"))
        }
        processes.remove(pid)
        audit.record(actor, "proc.kill", "pid=$pid (${entry.name})")
        if (activeView == entry.pkgId) {
            activeView = "home"
            host.onNavigate("home")
        }
        host.onStateChanged()
        return Result.success("Terminated PID $pid (${entry.name})")
    }

    fun installPackage(pkg: AppPackageManifest, actor: String = "mother-phone"): Result<String> {
        if (pkg.id.isBlank() || !pkg.id.matches(Regex("[a-z0-9_-]{2,24}"))) {
            return Result.failure(IllegalArgumentException("Invalid package id '${pkg.id}'"))
        }
        packages[pkg.id] = pkg
        writePackageManifest(pkg)
        audit.record(actor, "pkg.install", "${pkg.id}.aapp v${pkg.version}")
        host.onStateChanged()
        return Result.success("Installed ${pkg.id}.aapp v${pkg.version}")
    }

    fun removePackage(pkgId: String, actor: String = "mother-phone"): Result<String> {
        val pkg = packages[pkgId] ?: return Result.failure(NoSuchElementException("Package not installed: $pkgId"))
        if (pkg.system) return Result.failure(SecurityException("Cannot remove core system package: $pkgId"))
        packages.remove(pkgId)
        processes.entries.removeIf { !it.value.protected && it.value.pkgId == pkgId }
        vfs.rm("/apps/$pkgId.aapp")
        if (activeView == pkgId) {
            activeView = "home"
            host.onNavigate("home")
        }
        audit.record(actor, "pkg.remove", "$pkgId.aapp")
        host.onStateChanged()
        return Result.success("Removed $pkgId.aapp")
    }

    fun changePin(newPin: String, actor: String = "user"): Result<String> {
        if (!newPin.matches(Regex("\\d{4,8}"))) return Result.failure(IllegalArgumentException("PIN must be 4-8 digits"))
        vaultPinHash = AuditChain.sha256Hex(newPin)
        failedPinAttempts = 0
        pinLockoutUntilMs = 0L
        vfs.write("/etc/shadow.hash", vaultPinHash, mode = "0600", owner = "root")
        audit.record(actor, "sec.pin.changed", "length=${newPin.length}")
        return Result.success("PIN updated")
    }

    fun setTheme(newTheme: OsTheme, actor: String = "user") {
        theme = newTheme
        env["THEME"] = newTheme.id
        audit.record(actor, "sys.theme", newTheme.id)
        host.onStateChanged()
    }

    fun setRunLevel(level: RunLevel, actor: String = "user") {
        runLevel = level
        env["MODE"] = level.label
        if (level == RunLevel.LOCKDOWN) {
            locked = true
            processes.entries.removeIf { !it.value.protected }
            activeView = "lock"
            host.onNavigate("lock")
        }
        audit.record(actor, "sys.runlevel", level.label)
        host.onStateChanged()
    }

    fun lock(actor: String = "user") {
        locked = true
        activeView = "lock"
        audit.record(actor, "sec.lock", "vault locked")
        host.onNavigate("lock")
        host.onStateChanged()
    }

    fun unlockWithPin(pin: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (nowMs < pinLockoutUntilMs) {
            audit.record("unknown", "sec.unlock.locked_out", "remaining=${pinLockoutRemainingSec(nowMs)}s")
            host.vibrateHaptic("ERROR")
            return false
        }
        return if (AuditChain.sha256Hex(pin) == vaultPinHash) {
            failedPinAttempts = 0
            pinLockoutUntilMs = 0L
            locked = false
            if (runLevel == RunLevel.LOCKDOWN) runLevel = RunLevel.NORMAL
            activeView = "home"
            audit.record("anish", "sec.unlock", "method=PIN")
            host.onNavigate("home")
            host.onStateChanged()
            true
        } else {
            failedPinAttempts += 1
            if (failedPinAttempts >= 5) {
                pinLockoutUntilMs = nowMs + 30_000L
                audit.record("unknown", "sec.unlock.lockout", "cooldown=30s attempts=$failedPinAttempts")
            } else {
                audit.record("unknown", "sec.unlock.failed", "attempt=$failedPinAttempts")
            }
            host.vibrateHaptic("ERROR")
            false
        }
    }

    fun forceUnlock(actor: String = "mother-phone") {
        failedPinAttempts = 0
        locked = false
        if (runLevel == RunLevel.LOCKDOWN) runLevel = RunLevel.NORMAL
        activeView = "home"
        audit.record(actor, "sec.unlock", "method=signed-remote-rpc")
        host.onNavigate("home")
        host.onStateChanged()
    }

    fun setAod(enabled: Boolean, actor: String = "user") {
        aodEnabled = enabled
        host.setAodMode(enabled)
        audit.record(actor, "hal.aod", enabled.toString())
        host.onStateChanged()
    }

    fun dispatchCommand(cmd: RemoteCommand): CommandAck {
        val actor = cmd.issuedBy
        return try {
            when (cmd.type) {
                CommandType.PING_HAPTIC -> {
                    host.vibrateHaptic(cmd.args["pattern"] ?: "PULSE")
                    audit.record(actor, "rpc.ping", "haptic pulse")
                    CommandAck(cmd.id, true, "Haptic ping delivered")
                }
                CommandType.LAUNCH_MODULE -> {
                    val target = cmd.args["module"] ?: "home"
                    if (packages.containsKey(target)) spawnProcess(target, actor).getOrThrow()
                    activeView = target
                    host.onNavigate(target)
                    host.onStateChanged()
                    CommandAck(cmd.id, true, "Launched $target")
                }
                CommandType.KILL_PROCESS -> {
                    val pid = cmd.args["pid"]?.toIntOrNull() ?: return CommandAck(cmd.id, false, "Missing pid")
                    CommandAck(cmd.id, true, killProcess(pid, actor).getOrThrow())
                }
                CommandType.SET_THEME -> {
                    val th = OsTheme.fromId(cmd.args["theme"])
                    setTheme(th, actor)
                    CommandAck(cmd.id, true, "Theme -> ${th.displayName}")
                }
                CommandType.SET_RUNLEVEL -> {
                    val rl = RunLevel.fromLabel(cmd.args["runlevel"])
                    setRunLevel(rl, actor)
                    CommandAck(cmd.id, true, "RunLevel -> ${rl.label}")
                }
                CommandType.LOCK_WATCH -> { lock(actor); CommandAck(cmd.id, true, "Watch vault locked") }
                CommandType.UNLOCK_WATCH -> { forceUnlock(actor); CommandAck(cmd.id, true, "Watch vault unlocked") }
                CommandType.SET_AOD -> {
                    val en = cmd.args["enabled"].toBoolean()
                    setAod(en, actor)
                    CommandAck(cmd.id, true, "AOD -> $en")
                }
                CommandType.FOCUS_START -> {
                    spawnProcess("clock", actor)
                    onFocusAction?.invoke("START:${cmd.args["minutes"] ?: ""}")
                    activeView = "clock"
                    host.onNavigate("clock")
                    CommandAck(cmd.id, true, "Focus timer started")
                }
                CommandType.FOCUS_PAUSE -> { onFocusAction?.invoke("PAUSE"); CommandAck(cmd.id, true, "Paused") }
                CommandType.FOCUS_RESET -> { onFocusAction?.invoke("RESET"); CommandAck(cmd.id, true, "Reset") }
                CommandType.PUSH_ALERT -> {
                    val level = cmd.args["level"] ?: "OPS"
                    val msg = cmd.args["msg"] ?: "Signal"
                    host.onAlert(level, msg)
                    host.vibrateHaptic(if (level == "CRITICAL" || level == "SEC") "ALERT" else "PULSE")
                    audit.record(actor, "ui.alert", "[$level] $msg")
                    CommandAck(cmd.id, true, "Alert shown")
                }
                CommandType.WRITE_VFS -> {
                    val path = cmd.args["path"] ?: return CommandAck(cmd.id, false, "Missing path")
                    val content = cmd.args["content"].orEmpty()
                    val written = vfs.write(path, content, owner = actor).getOrThrow()
                    audit.record(actor, "vfs.write", written)
                    host.onStateChanged()
                    CommandAck(cmd.id, true, "Wrote $written (${content.length} bytes)")
                }
                CommandType.DELETE_VFS -> {
                    val path = cmd.args["path"] ?: return CommandAck(cmd.id, false, "Missing path")
                    val trashed = vfs.trash(path).getOrThrow()
                    audit.record(actor, "vfs.trash", trashed.originalPath)
                    host.onStateChanged()
                    CommandAck(cmd.id, true, "Moved ${trashed.originalPath} to Trash")
                }
                CommandType.INSTALL_PKG -> {
                    val raw = cmd.args["manifest"] ?: return CommandAck(cmd.id, false, "Missing manifest")
                    val pkg = AppPackageManifest.decode(raw)
                    val msg = installPackage(pkg, actor).getOrThrow()
                    host.onAlert("OPS", "Installed ${pkg.name}")
                    CommandAck(cmd.id, true, msg)
                }
                CommandType.REMOVE_PKG -> {
                    val id = cmd.args["id"] ?: return CommandAck(cmd.id, false, "Missing package id")
                    CommandAck(cmd.id, true, removePackage(id, actor).getOrThrow())
                }
                CommandType.EXEC_SHELL -> {
                    val line = cmd.args["cmd"] ?: return CommandAck(cmd.id, false, "Missing command")
                    val exec = shellExecutor ?: return CommandAck(cmd.id, false, "Shell unavailable")
                    audit.record(actor, "shell.rpc", line)
                    CommandAck(cmd.id, true, exec(line))
                }
                CommandType.REQUEST_TELEMETRY -> CommandAck(cmd.id, true, telemetry().encode())
                CommandType.REBOOT_OS -> {
                    boot(vfs.exportPersistableSnapshot())
                    activeView = "boot"
                    host.onNavigate("boot")
                    CommandAck(cmd.id, true, "Rebooted AnishOS")
                }
                CommandType.PANIC_LOCKDOWN -> {
                    setRunLevel(RunLevel.LOCKDOWN, actor)
                    host.onAlert("CRITICAL", "LOCKDOWN ACTIVE")
                    host.vibrateHaptic("ALERT")
                    CommandAck(cmd.id, true, "PANIC LOCKDOWN ENGAGED")
                }
            }
        } catch (e: Exception) {
            audit.record(actor, "rpc.error", "${cmd.type}: ${e.message}")
            CommandAck(cmd.id, false, e.message ?: "Command failed")
        }
    }

    fun telemetry(): WatchTelemetry {
        val m = host.readMetrics()
        return WatchTelemetry(
            timestampMs = System.currentTimeMillis(),
            batteryPct = m.batteryPct,
            charging = m.charging,
            runLevel = runLevel,
            locked = locked,
            aod = aodEnabled,
            activeView = activeView,
            theme = theme,
            osVersion = AnishProtocol.OS_VERSION,
            hostAndroidApi = m.androidApi,
            hostKernelRelease = m.kernelRelease,
            ramUsedMb = totalRamUsedMb(),
            ramTotalMb = m.ramTotalMb,
            uptimeSec = uptimeSec(),
            processCount = processes.size,
            installedPkgCount = packages.size,
            focusRemainingSec = focusRemainingSec,
            focusRunning = focusRunning,
            storageFreeMb = m.storageFreeMb,
            localIp = m.localIp,
            auditHeadHash = audit.head(),
            processes = listProcesses().map { it.snapshot() },
            installedPkgs = listPackages().map { it.id }
        )
    }
}
