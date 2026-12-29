package com.anishexperiments.anishos.secops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecOpsTest {
    @Test
    fun cryptoToolkitHashesEncodesJwtAndTotp() {
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            CryptoToolkit.hash("sha256", "hello")
        )
        assertEquals("anishos", CryptoToolkit.b64Decode(CryptoToolkit.b64Encode("anishos")))
        assertEquals("AEGIS", CryptoToolkit.hexDecode(CryptoToolkit.hexEncode("AEGIS")))

        val fakeNoneHeader = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"none","typ":"JWT"}""".toByteArray())
        val fakePayload = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"sub":"anish"}""".toByteArray())
        val report = CryptoToolkit.inspectJwt("$fakeNoneHeader.$fakePayload.")
        assertTrue(report.contains("alg=none"))
        assertTrue(report.contains("Missing exp"))

        val (totp, rem) = CryptoToolkit.generateTotp("JBSWY3DPEHPK3PXP", epochSec = 1_700_000_000L)
        assertEquals(6, totp.length)
        assertTrue(rem in 1..30)

        assertTrue(CryptoToolkit.estimateEntropy("Anish!2026#Secure").contains("EXCELLENT"))
        val pw = CryptoToolkit.generatePassword(24, symbols = true)
        assertEquals(24, pw.length)
        assertTrue(pw.any { it.isUpperCase() } && pw.any { it.isDigit() })
        assertEquals(64, CryptoToolkit.hmacSha256("anish-key", "payload").length)
        assertEquals("hello", CryptoToolkit.rot13(CryptoToolkit.rot13("hello")))
    }

    @Test
    fun cidrAndReferenceWorkOffline() {
        val res = NetDiagnostics.calcCidr("192.168.1.42/24")
        assertTrue(res.contains("Network   : 192.168.1.0"))
        assertTrue(res.contains("Broadcast : 192.168.1.255"))
        assertTrue(res.contains("254 usable"))
        assertTrue(SecurityReference.lookup("owasp").contains("Broken Access Control"))
        assertTrue(SecurityReference.lookup("api").contains("BOLA"))
        assertTrue(SecurityReference.lookup("cloud").contains("RLS"))
        assertTrue(SecurityReference.lookup("crypto").contains("Argon2id"))
        assertTrue(SecurityReference.lookup("mitre").contains("ATT&CK"))
        assertTrue(SecurityReference.lookup("ctf").contains("ROT13"))
    }

    @Test
    fun netProbePortParserEnforcesCapAndLocalAuditWorks() {
        assertEquals(listOf(22, 80, 443), NetProbeEngine.parsePorts("443,22,80").getOrThrow())
        assertEquals(listOf(80, 81, 82), NetProbeEngine.parsePorts("80-82").getOrThrow())
        assertTrue(NetProbeEngine.parsePorts("1-100").isFailure)

        val local = VulnAuditEngine.auditLocalHost(
            LocalPostureInput(
                androidApi = 35,
                securityPatch = "2026-12-01",
                debuggable = true,
                deviceLocked = false,
                hmacArmed = true,
                auditValid = true,
                auditEntries = 12,
                localIp = "192.168.1.5"
            )
        )
        assertTrue(local.contains("INTACT"))
        assertTrue(local.contains("debuggable"))
    }
}
