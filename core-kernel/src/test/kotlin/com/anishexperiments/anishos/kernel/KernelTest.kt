package com.anishexperiments.anishos.kernel

import com.anishexperiments.anishos.protocol.AppPackageManifest
import com.anishexperiments.anishos.protocol.Capability
import com.anishexperiments.anishos.protocol.CommandType
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RemoteCommand
import com.anishexperiments.anishos.protocol.RunLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KernelTest {
    private class FakeHost : HostBridge {
        var vibrated = false
        var lastAlert = ""
        override fun readMetrics() = HostMetrics(
            hostname = "anish-watch4",
            deviceModel = "Galaxy Watch4",
            androidApi = 35,
            kernelRelease = "5.15.test",
            cpuAbi = "arm64-v8a",
            cpuCores = 2,
            batteryPct = 82,
            charging = false,
            ramUsedMb = 512,
            ramTotalMb = 1536,
            storageFreeMb = 4096,
            storageTotalMb = 16384,
            localIp = "10.0.0.5",
            hostUptimeSec = 1234,
            procVersion = "Linux version 5.15.test"
        )
        override fun vibrateHaptic(pattern: String) { vibrated = true }
        override fun setAodMode(enabled: Boolean) {}
        override fun onAlert(level: String, message: String) { lastAlert = "$level:$message" }
        override fun onNavigate(viewId: String) {}
        override fun onStateChanged() {}
    }

    @Test
    fun bootVfsSchedulerAndAuditChainWork() {
        val host = FakeHost()
        val kernel = AnishKernel("watch", host)
        val boot = kernel.boot()
        assertTrue(boot.any { it.contains("POST") })
        assertEquals(6, kernel.listProcesses().size)
        assertTrue(kernel.vfs.read("/proc/version").getOrThrow().contains("5.15.test"))

        val proc = kernel.spawnProcess("focus").getOrThrow()
        assertFalse(proc.protected)
        assertTrue(kernel.killProcess(1).isFailure) // PID 1 protected
        assertTrue(kernel.killProcess(proc.pid).isSuccess)

        val verifyOk = kernel.audit.verify()
        assertTrue(verifyOk.valid)

        // Tamper with audit chain directly
        val tampered = kernel.vfs.read(AuditChain.CHAIN_PATH).getOrThrow().replace("boot.complete", "boot.hacked")
        assertFalse(kernel.audit.verify(tampered).valid)
    }

    @Test
    fun shellSupportsPipesRedirectsAndRemoteCommands() {
        val host = FakeHost()
        val kernel = AnishKernel("watch", host)
        kernel.boot()
        val shell = AnishShell(kernel)
        kernel.shellExecutor = { shell.execute(it) }

        val piped = shell.execute("ps | grep auditd")
        assertTrue(piped.contains("auditd"))

        shell.execute("echo mission-ok > /vault/op.txt")
        assertEquals("mission-ok", kernel.vfs.read("/vault/op.txt").getOrThrow())

        val pkg = AppPackageManifest("netmon", "NetMon", "<~>", "1.0.0", "Scripted net check", "NET", 8, setOf(Capability.CAP_NET_DIAG), system = false, entryType = "SCRIPT", scriptBody = "net info")
        val ack = kernel.dispatchCommand(RemoteCommand("c1", CommandType.INSTALL_PKG, mapOf("manifest" to pkg.encode())))
        assertTrue(ack.ok)
        assertTrue(shell.execute("run netmon").contains("10.0.0.5"))

        val thAck = kernel.dispatchCommand(RemoteCommand("c2", CommandType.SET_THEME, mapOf("theme" to "green")))
        assertTrue(thAck.ok)
        assertEquals(OsTheme.MATRIX_GREEN, kernel.theme)

        val lockAck = kernel.dispatchCommand(RemoteCommand("c3", CommandType.PANIC_LOCKDOWN))
        assertTrue(lockAck.ok)
        assertEquals(RunLevel.LOCKDOWN, kernel.runLevel)
        assertTrue(kernel.locked)
        assertTrue(kernel.spawnProcess("focus").isFailure)
        assertTrue(kernel.unlockWithPin("2026"))
        assertFalse(kernel.locked)
    }
}
