package digital.tonima.kairos.shared.google

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class PkceGeneratorTest {
    @Test
    fun `computes RFC 7636 S256 code challenge vector`() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expectedChallenge, PkceGenerator.codeChallengeS256(verifier))
    }

    @Test
    fun `generates unpadded URL-safe verifiers and distinct states`() {
        val v = PkceGenerator.generateCodeVerifier()
        assertEquals(64, v.length)
        assertFalse(v.contains('='))
        assertFalse(v.contains('+'))
        assertFalse(v.contains('/'))

        val s1 = PkceGenerator.generateOAuthState()
        val s2 = PkceGenerator.generateOAuthState()
        assertEquals(32, s1.length)
        assertNotEquals(s1, s2)
    }
}
