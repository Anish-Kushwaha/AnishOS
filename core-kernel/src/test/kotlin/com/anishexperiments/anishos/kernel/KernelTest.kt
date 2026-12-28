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
        override fun readMetrics() = HostMetrics(
            hostname = "anish-watch",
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
        override fun vibrateHaptic(pattern: String) {}
        override fun setAodMode(enabled: Boolean) {}
        override fun onAlert(level: String, message: String) {}
        override fun onNavigate(viewId: String) {}
        override fun onStateChanged() {}
    }

    @Test
    fun bootVfsTrashSchedulerAndAuditChainWork() {
        val kernel = AnishKernel("watch", FakeHost())
        kernel.boot()
        assertEquals(6, kernel.listProcesses().size)
        assertTrue(kernel.listPackages().size >= 16)
        assertEquals(OsTheme.SOVEREIGN_TEAL, kernel.theme)
        assertTrue(kernel.vfs.read("/etc/os-release").getOrThrow().contains("AnishOS"))

        // Soft delete -> Trash -> Restore -> Empty
        kernel.vfs.write("/home/anish/Notes/tmp.txt", "secret-note").getOrThrow()
        val trashed = kernel.vfs.trash("/home/anish/Notes/tmp.txt").getOrThrow()
        assertFalse(kernel.vfs.exists("/home/anish/Notes/tmp.txt"))
        assertEquals(1, kernel.vfs.listTrash().size)
        kernel.vfs.restoreFromTrash(trashed.id).getOrThrow()
        assertEquals("secret-note", kernel.vfs.read("/home/anish/Notes/tmp.txt").getOrThrow())
        kernel.vfs.trash("/home/anish/Notes/tmp.txt").getOrThrow()
        assertEquals(1, kernel.vfs.emptyTrash())

        // CalcEngine
        assertEquals(1022.0, CalcEngine.evaluate("(0xFF*4)+2").getOrThrow(), 0.0001)

        val proc = kernel.spawnProcess("calc").getOrThrow()
        assertTrue(kernel.killProcess(1).isFailure)
        assertTrue(kernel.killProcess(proc.pid).isSuccess)
        assertTrue(kernel.audit.verify().valid)

        kernel.sovereign.setDailyMission("Ship ANISH_OS v2.2")
        assertEquals("Ship ANISH_OS v2.2", kernel.sovereign.getDailyMission())
        kernel.sovereign.addTask("Verify HMAC pairing")
        assertTrue(kernel.sovereign.getTasks().any { it.title == "Verify HMAC pairing" })
        kernel.sovereign.addGoal("Build Sovereign Watch", "High")
        assertTrue(kernel.sovereign.getGoals().any { it.title == "Build Sovereign Watch" })
        kernel.sovereign.addFinance("Domain Renewal", 12.0, "EXPENSE")
        assertTrue(kernel.sovereign.netBalance() <= -12.0)

        // VFS write size bound
        val tooBig = "x".repeat(130 * 1024)
        assertTrue(kernel.vfs.write("/home/anish/big.txt", tooBig).isFailure)

        // PIN brute-force lockout after 5 failures
        assertTrue(kernel.isDefaultPin())
        kernel.changePin("4829").getOrThrow()
        assertFalse(kernel.isDefaultPin())
        repeat(5) { assertFalse(kernel.unlockWithPin("0000", nowMs = 10_000L)) }
        assertTrue(kernel.pinLockoutRemainingSec(nowMs = 15_000L) > 0L)
        assertFalse(kernel.unlockWithPin("4829", nowMs = 15_000L))
        assertTrue(kernel.unlockWithPin("4829", nowMs = 45_000L))
    }

    @Test
    fun shellSupportsPipesTrashAndRemoteRpc() {
        val kernel = AnishKernel("watch", FakeHost())
        kernel.boot()
        val shell = AnishShell(kernel)
        kernel.shellExecutor = { shell.execute(it) }

        assertTrue(shell.execute("ps | grep trashd").contains("trashd"))
        shell.execute("echo data > /vault/op.txt")
        assertTrue(shell.execute("cp /vault/op.txt /home/anish/op2.txt").contains("copied"))
        assertTrue(shell.execute("rm /home/anish/op2.txt").contains("Trash"))
        assertTrue(shell.execute("trash list").contains("op2.txt"))
        assertTrue(shell.execute("calc 6*7").contains("42"))

        val pkg = AppPackageManifest("netmon", "NetMon", "nm", "1.0.0", "Scripted net check", "NET", 6, setOf(Capability.CAP_NET_DIAG), entryType = "SCRIPT", scriptBody = "net info")
        assertTrue(kernel.dispatchCommand(RemoteCommand("c1", CommandType.INSTALL_PKG, mapOf("manifest" to pkg.encode()))).ok)
        assertTrue(shell.execute("run netmon").contains("10.0.0.5"))

        assertTrue(kernel.dispatchCommand(RemoteCommand("c2", CommandType.PANIC_LOCKDOWN)).ok)
        assertEquals(RunLevel.LOCKDOWN, kernel.runLevel)
        assertTrue(kernel.unlockWithPin("2026"))
        assertFalse(kernel.locked)
    }
}
