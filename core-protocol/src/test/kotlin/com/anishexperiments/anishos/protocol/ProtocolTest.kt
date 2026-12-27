package com.anishexperiments.anishos.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test
    fun wireCodecRoundTripsSpecialChars() {
        val input = linkedMapOf(
            "cmd" to "echo hello=world\nline2\\end",
            "unicode" to "AnishOS ⚚A⚚ • Secure",
            "empty" to ""
        )
        val encoded = WireCodec.encode(input)
        assertEquals(input, WireCodec.decode(encoded))
    }

    @Test
    fun remoteCommandAndTelemetryRoundTrip() {
        val cmd = RemoteCommand(
            id = "cmd-1",
            type = CommandType.PUSH_ALERT,
            args = mapOf("level" to "SEC", "msg" to "Audit=verified\nok")
        )
        val decodedCmd = RemoteCommand.decode(cmd.encode())
        assertEquals(cmd.id, decodedCmd.id)
        assertEquals(cmd.type, decodedCmd.type)
        assertEquals("Audit=verified\nok", decodedCmd.args["msg"])

        val telemetry = WatchTelemetry(
            timestampMs = 12345L,
            batteryPct = 88,
            charging = true,
            runLevel = RunLevel.FOCUS,
            locked = false,
            aod = false,
            activeView = "shell",
            theme = OsTheme.SOVEREIGN_TEAL,
            osVersion = AnishProtocol.OS_VERSION,
            hostAndroidApi = 35,
            hostKernelRelease = "5.15.148-android14",
            ramUsedMb = 92,
            ramTotalMb = 256,
            uptimeSec = 3600,
            processCount = 6,
            installedPkgCount = 8,
            focusRemainingSec = 1200,
            focusRunning = true,
            storageFreeMb = 4096,
            localIp = "192.168.1.44",
            auditHeadHash = "abc12345",
            processes = listOf(ProcessSnapshot(1, "anishd", "init", 12, "RUNNING", true)),
            installedPkgs = listOf("shell", "secops")
        )
        val decodedTel = WatchTelemetry.decode(telemetry.encode())
        assertEquals(telemetry, decodedTel)
    }

    @Test
    fun hmacSignerAcceptsValidAndRejectsTamperingAndReplay() {
        val secret = IpcSigner.generateSecretBase64()
        val seen = LinkedHashSet<String>()
        val frame = IpcSigner.signFrame("lock=true", secret, nowMs = 1_000_000L)

        val ok = IpcSigner.verifyAndExtract(frame, secret, nowMs = 1_001_000L, seenNonces = seen)
        assertTrue(ok.isSuccess)
        assertEquals("lock=true", ok.getOrNull())

        val replay = IpcSigner.verifyAndExtract(frame, secret, nowMs = 1_001_000L, seenNonces = seen)
        assertTrue(replay.isFailure)

        val tamperedBody = String(frame, Charsets.UTF_8).replace("b=", "b=A").toByteArray(Charsets.UTF_8)
        assertTrue(IpcSigner.verifyAndExtract(tamperedBody, secret, nowMs = 1_001_000L).isFailure)

        val tamperedSig = String(frame, Charsets.UTF_8).let { raw ->
            val sigStart = raw.indexOf("sig=") + 4
            val flipped = if (raw[sigStart] == 'A') 'B' else 'A'
            raw.substring(0, sigStart) + flipped + raw.substring(sigStart + 1)
        }.toByteArray(Charsets.UTF_8)
        val badSig = IpcSigner.verifyAndExtract(tamperedSig, secret, nowMs = 1_001_000L)
        assertTrue(badSig.isFailure)

        val wrongKey = IpcSigner.verifyAndExtract(frame, IpcSigner.generateSecretBase64(), nowMs = 1_001_000L)
        assertTrue(wrongKey.isFailure)

        val expired = IpcSigner.verifyAndExtract(frame, secret, nowMs = 2_000_000L)
        assertTrue(expired.isFailure)
    }
}
