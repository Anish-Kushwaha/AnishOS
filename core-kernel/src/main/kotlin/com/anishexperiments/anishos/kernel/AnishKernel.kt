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

/** Hardware telemetry snapshot provided by the underlying Android Linux host HAL. */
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

/**
 * Hardware Abstraction Layer contract implemented by AndroidWatchHal (wear)
 * and AndroidPhoneHal (phone), plus FakeHostBridge in JVM tests.
 */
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
 * AnishKernel — the APK-hosted Guest OS microkernel coordinating boot stages,
 * systemd-like daemons, PID scheduler, AnishFS, capability enforcement, dynamic
 * .aapp package manager, audit chain, and Mother Phone remote RPC execution.
 */
class AnishKernel(
    private val role: String,
    val host: HostBridge,
    val vfs: AnishVfs = AnishVfs(),
    val audit: AuditChain = AuditChain(vfs)
) {
    val bootLogs = CopyOnWriteArrayList<String>()
    val env = ConcurrentHashMap<String, String>()
    private val processes = ConcurrentHashMap<Int, ProcessEntry>()
    private val packages = ConcurrentHashMap<String, AppPackageManifest>()
    private val nextPid = AtomicInteger(100)

    @Volatile var runLevel: RunLevel = RunLevel.BOOT
        private set
    @Volatile var theme: OsTheme = OsTheme.CYBER_CYAN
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

        logBoot("[0.00] POST · ${AnishProtocol.OS_NAME} ${AnishProtocol.OS_VERSION} (${AnishProtocol.OS_CODENAME})")
        val metrics = host.readMetrics()
        logBoot("[0.04] HAL  · Host ${metrics.deviceModel} · API ${metrics.androidApi} · ${metrics.cpuAbi} x${metrics.cpuCores}")
        logBoot("[0.08] KERN · ${metrics.kernelRelease}")

        mountBaseVfs(metrics)
        if (!persistedVfsSnapshot.isNullOrBlank()) {
            vfs.importPersistableSnapshot(persistedVfsSnapshot)
            audit.reloadFromVfs()
            loadPersistedPackages()
            logBoot("[0.14] VFS  · Restored persisted AnishFS snapshot")
        } else {
            logBoot("[0.14] VFS  · Mounted fresh AnishFS tree")
        }

        // Start protected core daemons (PID 1..6)
        spawnDaemon(1, "anishd", "init", 12, Capability.entries.toSet())
        spawnDaemon(2, "wear-hald", "hal", 16, setOf(Capability.CAP_HAL_HAPTIC, Capability.CAP_HAL_SENSORS))
        spawnDaemon(3, "mother-ipcd", "ipc", 14, setOf(Capability.CAP_PHONE_RPC, Capability.CAP_ALERT_PUSH))
        spawnDaemon(4, "auditd", "audit", 8, setOf(Capability.CAP_SEC_AUDIT, Capability.CAP_VFS_WRITE))
        spawnDaemon(5, "anish-wm", "wm", 20, setOf(Capability.CAP_VFS_READ, Capability.CAP_ALERT_PUSH))
        spawnDaemon(6, "secd", "sec", 10, setOf(Capability.CAP_CRYPTO, Capability.CAP_SEC_AUDIT, Capability.CAP_NET_DIAG))
        logBoot("[0.21] INIT · Started 6 protected system daemons")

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
        logBoot("[0.28] SEC  · AuditChain head ${audit.head().take(8)} · Policy STRICT")
        logBoot("[0.34] OK   · Owner: ${AnishProtocol.OWNER_NAME} · Ready")
        host.onStateChanged()
        return bootLogs.toList()
    }

    private fun logBoot(line: String) {
        bootLogs.add(line)
    }

    private fun mountBaseVfs(initial: HostMetrics) {
        vfs.seed(
            "/boot/manifest",
            "os=${AnishProtocol.OS_NAME}\nversion=${AnishProtocol.OS_VERSION}\ncodename=${AnishProtocol.OS_CODENAME}\nrole=$role\nhost_api=${initial.androidApi}\nverified=true",
            mode = "0444",
            readOnly = true
        )
        vfs.seed(
            "/etc/identity",
            "OWNER=${AnishProtocol.OWNER_NAME}\nROLE=Founder & CEO, ${AnishProtocol.ORG_NAME}\nMOTTO=${AnishProtocol.MOTTO}\nQUOTE=${AnishProtocol.SIGNATURE_QUOTE}\nWEB=https://anishkushwaha.co.in",
            mode = "0444",
            readOnly = true
        )
        vfs.seed(
            "/etc/hostname",
            initial.hostname,
            mode = "0644"
        )
        vfs.seed(
            "/etc/kernel.conf",
            "os_mode=guest_apk_os\nipc_signing=HMAC-SHA256\naudit_chain=SHA-256\nauto_lock=true\nsecrets_on_watch=false",
            mode = "0644"
        )
        vfs.seed(
            "/home/anish/welcome.txt",
            "Welcome to AnishOS, Anish.\nUse 'help' in AnishShell or 'sec help' for cybersecurity tools.\nType 'audit verify' to validate tamper-evident OS logs.",
            mode = "0644",
            owner = "anish"
        )
        vfs.seed(
            "/home/anish/healthcheck.sh",
            "uname -a\nfree\ndf\naudit verify\nnet info",
            mode = "0755",
            owner = "anish"
        )
        vfs.seed(
            "/vault/security_notes.txt",
            "Rule 1: Keep Supabase & AI keys off the watch.\nRule 2: Only authorized targets for network checks.\nRule 3: Verify HMAC & AuditChain regularly.",
            mode = "0600",
            owner = "anish"
        )

        // Live virtual /proc, /sys, /dev mounts wired directly to Android Linux host HAL
        vfs.mountVirtual("/proc/version") { host.readMetrics().procVersion }
        vfs.mountVirtual("/proc/uptime") {
            val m = host.readMetrics()
            "os_uptime=${uptimeSec()}s host_uptime=${m.hostUptimeSec}s"
        }
        vfs.mountVirtual("/proc/meminfo") {
            val m = host.readMetrics()
            val guestUsed = totalRamUsedMb()
            m.procMemInfo.ifBlank {
                "HostMemTotal: ${m.ramTotalMb} MB\nHostMemUsed: ${m.ramUsedMb} MB\nGuestRamUsed: $guestUsed MB"
            }
        }
        vfs.mountVirtual("/proc/cpuinfo") {
            val m = host.readMetrics()
            m.procCpuInfo.ifBlank { "Architecture: ${m.cpuAbi}\nCores: ${m.cpuCores}\nModel: ${m.deviceModel}" }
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
            AppPackageManifest("shell", "Shell", ">_", "1.0.0", "POSIX-style root@anish shell", "CORE", 10, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE, Capability.CAP_PROC_ADMIN, Capability.CAP_SEC_AUDIT), system = true),
            AppPackageManifest("files", "AnishFS", "[]", "1.0.0", "Virtual filesystem browser", "CORE", 9, setOf(Capability.CAP_VFS_READ, Capability.CAP_VFS_WRITE), system = true),
            AppPackageManifest("proc", "PID Mgr", "##", "1.0.0", "Scheduler & daemon manager", "CORE", 8, setOf(Capability.CAP_PROC_ADMIN), system = true),
            AppPackageManifest("secops", "SecOps", "<>", "1.0.0", "Crypto, CIDR, TOTP & audit suite", "SECURITY", 14, setOf(Capability.CAP_SEC_AUDIT, Capability.CAP_CRYPTO, Capability.CAP_NET_DIAG), system = true),
            AppPackageManifest("focus", "Focus", "()", "1.0.0", "FocusRoom deep-work daemon", "PRODUCTIVITY", 12, setOf(Capability.CAP_HAL_HAPTIC), system = false),
            AppPackageManifest("sys", "SysCfg", "::", "1.0.0", "Runlevels, themes, AOD & vault", "CORE", 8, setOf(Capability.CAP_HAL_HAPTIC, Capability.CAP_SEC_AUDIT), system = true),
            AppPackageManifest("health", "BioHAL", "~~", "1.0.0", "Opt-in Health Services status", "BIO", 10, setOf(Capability.CAP_HAL_SENSORS), system = false),
            AppPackageManifest("jarvis", "JARVIS", "**", "0.9.0", "Phone-bridged AI command shell", "AI", 14, setOf(Capability.CAP_PHONE_RPC), system = false)
        ).forEach { packages[it.id] = it }
    }

    private fun writePackageManifest(pkg: AppPackageManifest) {
        vfs.seed("/apps/${pkg.id}.aapp", pkg.encode(), mode = if (pkg.system) "0444" else "0644", owner = "apkg", readOnly = false)
    }

    private fun loadPersistedPackages() {
        vfs.ls("/apps").filter { it.endsWith(".aapp") }.forEach { file ->
            val raw = vfs.read("/apps/$file").getOrNull() ?: return@forEach
            runCatching { AppPackageManifest.decode(raw) }.getOrNull()?.let { pkg ->
                packages[pkg.id] = pkg
            }
        }
    }

    private fun spawnDaemon(pid: Int, name: String, pkgId: String, ramMb: Int, caps: Set<Capability>) {
        processes[pid] = ProcessEntry(pid, name, pkgId, "RUNNING", ramMb, protected = true, System.currentTimeMillis(), caps, "root")
    }

    fun uptimeSec(): Long = ((System.currentTimeMillis() - bootedAtMs) / 1000L).coerceAtLeast(0L)

    fun listProcesses(): List<ProcessEntry> = processes.values.sortedBy { it.pid }

    fun listPackages(): List<AppPackageManifest> = packages.values.sortedWith(compareByDescending<AppPackageManifest> { it.system }.thenBy { it.name })

    fun getPackage(id: String): AppPackageManifest? = packages[id]

    fun totalRamUsedMb(): Int = processes.values.filter { it.state != "KILLED" }.sumOf { it.ramMb }

    fun spawnProcess(pkgId: String, actor: String = "shell"): Result<ProcessEntry> {
        if (runLevel == RunLevel.LOCKDOWN && pkgId != "secops" && pkgId != "sys") {
            audit.record(actor, "proc.spawn.denied", "$pkgId blocked in LOCKDOWN")
            return Result.failure(SecurityException("Denied: OS is in LOCKDOWN mode"))
        }
        val pkg = packages[pkgId] ?: return Result.failure(NoSuchElementException("Package not installed: $pkgId"))
        processes.values.firstOrNull { it.pkgId == pkgId && it.state == "RUNNING" }?.let { return Result.success(it) }
        val pid = nextPid.incrementAndGet()
        val entry = ProcessEntry(pid, "${pkg.id}.aapp", pkg.id, "RUNNING", pkg.ramBudgetMb, protected = false, System.currentTimeMillis(), pkg.capabilities, actor)
        processes[pid] = entry
        audit.record(actor, "proc.spawn", "pid=$pid pkg=$pkgId")
        host.onStateChanged()
        return Result.success(entry)
    }

    fun killProcess(pid: Int, actor: String = "shell"): Result<String> {
        val entry = processes[pid] ?: return Result.failure(NoSuchElementException("PID $pid not found"))
        if (entry.protected) {
            audit.record(actor, "proc.kill.denied", "pid=$pid (${entry.name})")
            return Result.failure(SecurityException("Denied: ${entry.name} (PID $pid) is a protected kernel daemon"))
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

    fun checkCapability(pkgId: String, cap: Capability): Boolean {
        val pkg = packages[pkgId] ?: return false
        return pkg.capabilities.contains(cap)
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

    fun unlockWithPin(pin: String): Boolean {
        return if (AuditChain.sha256Hex(pin) == vaultPinHash) {
            failedPinAttempts = 0
            locked = false
            if (runLevel == RunLevel.LOCKDOWN) runLevel = RunLevel.NORMAL
            activeView = "home"
            audit.record("anish", "sec.unlock", "method=PIN")
            host.onNavigate("home")
            host.onStateChanged()
            true
        } else {
            failedPinAttempts += 1
            audit.record("unknown", "sec.unlock.failed", "attempt=$failedPinAttempts")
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
                    if (target != "home" && target != "launcher" && target != "shade" && target != "switcher") {
                        spawnProcess(target, actor).getOrThrow()
                    }
                    activeView = target
                    host.onNavigate(target)
                    host.onStateChanged()
                    CommandAck(cmd.id, true, "Launched $target")
                }
                CommandType.KILL_PROCESS -> {
                    val pid = cmd.args["pid"]?.toIntOrNull() ?: return CommandAck(cmd.id, false, "Missing pid")
                    val msg = killProcess(pid, actor).getOrThrow()
                    CommandAck(cmd.id, true, msg)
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
                CommandType.LOCK_WATCH -> {
                    lock(actor)
                    CommandAck(cmd.id, true, "Watch vault locked")
                }
                CommandType.UNLOCK_WATCH -> {
                    forceUnlock(actor)
                    CommandAck(cmd.id, true, "Watch vault unlocked")
                }
                CommandType.SET_AOD -> {
                    val en = cmd.args["enabled"].toBoolean()
                    setAod(en, actor)
                    CommandAck(cmd.id, true, "AOD -> $en")
                }
                CommandType.FOCUS_START -> {
                    spawnProcess("focus", actor)
                    onFocusAction?.invoke("START:${cmd.args["minutes"] ?: ""}")
                    activeView = "focus"
                    host.onNavigate("focus")
                    CommandAck(cmd.id, true, "Focus daemon started")
                }
                CommandType.FOCUS_PAUSE -> {
                    onFocusAction?.invoke("PAUSE")
                    CommandAck(cmd.id, true, "Focus daemon paused")
                }
                CommandType.FOCUS_RESET -> {
                    onFocusAction?.invoke("RESET")
                    CommandAck(cmd.id, true, "Focus timer reset")
                }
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
                    val removed = vfs.rm(path).getOrThrow()
                    audit.record(actor, "vfs.rm", removed)
                    host.onStateChanged()
                    CommandAck(cmd.id, true, "Removed $removed")
                }
                CommandType.INSTALL_PKG -> {
                    val raw = cmd.args["manifest"] ?: return CommandAck(cmd.id, false, "Missing manifest")
                    val pkg = AppPackageManifest.decode(raw)
                    val msg = installPackage(pkg, actor).getOrThrow()
                    host.onAlert("OPS", "Installed ${pkg.name} v${pkg.version}")
                    CommandAck(cmd.id, true, msg)
                }
                CommandType.REMOVE_PKG -> {
                    val id = cmd.args["id"] ?: return CommandAck(cmd.id, false, "Missing package id")
                    val msg = removePackage(id, actor).getOrThrow()
                    CommandAck(cmd.id, true, msg)
                }
                CommandType.EXEC_SHELL -> {
                    val line = cmd.args["cmd"] ?: return CommandAck(cmd.id, false, "Missing command")
                    val exec = shellExecutor ?: return CommandAck(cmd.id, false, "Shell unavailable")
                    audit.record(actor, "shell.rpc", line)
                    CommandAck(cmd.id, true, exec(line))
                }
                CommandType.REQUEST_TELEMETRY -> {
                    CommandAck(cmd.id, true, telemetry().encode())
                }
                CommandType.REBOOT_OS -> {
                    val snap = vfs.exportPersistableSnapshot()
                    boot(snap)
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
