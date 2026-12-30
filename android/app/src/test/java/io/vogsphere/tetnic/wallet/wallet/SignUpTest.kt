package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SignUpTest {
    private val rootBytes = "the first generation".toByteArray()
    private val chain = Bootstrap.sha256Hex(rootBytes)
    private val asked = mutableListOf<Triple<String, Map<String, String>?, String?>>()

    private fun code(of: String = chain) = Bootstrap.parseQr("tetnic-bootstrap://v1?chain=$of&k=https%3A%2F%2Fa.ts.net&u=https%3A%2F%2Fa.ts.net")!!
    private fun signUp(of: String = chain, account: SignUp.Answer = SignUp.Answer(200, "{\"ok\":true}", listOf("tetnic_user=abc; Path=/; HttpOnly"))) =
        SignUp(code(of)) { url, form, cookie ->
            asked += Triple(url, form, cookie)
            when (url.substringAfter("a.ts.net")) {
                "/auth/chain-root.json" -> SignUp.Answer(200, "{\"root_bytes_b64\":\"${Base64.getEncoder().encodeToString(rootBytes)}\"}")
                "/user/api/register", "/user/api/login" -> account
                "/user/api/tokens/create" -> SignUp.Answer(200, "{\"ok\":true,\"token\":\"tk-1\"}")
                else -> SignUp.Answer(200, "{}")
            }
        }

    @Test fun aNewPersonGetsAKey() {
        assertEquals("tk-1", signUp().firstKey(" Ada ", " ada@example.org ", "long enough", "Ada's phone", existing = false))
        assertEquals(listOf("/auth/chain-root.json", "/user/api/register", "/user/api/tokens/create", "/user/api/logout"), asked.map { it.first.substringAfter("a.ts.net") })
        assertEquals("Ada", asked[1].second!!["name"])
        assertEquals("ada@example.org", asked[1].second!!["email"])
        assertEquals("tetnic_user=abc", asked[2].third)
        assertEquals("Ada's phone", asked[2].second!!["label"])
    }

    @Test fun someoneWithAnAccountSignsIn() {
        signUp().firstKey("", "ada@example.org", "long enough", "phone", existing = true)
        assertTrue(asked[1].first.endsWith("/user/api/login"))
        assertFalse("name" in asked[1].second!!)
    }

    @Test fun anotherGroupNeverSeesThePassword() {
        assertThrows(IllegalStateException::class.java) { signUp(of = "00".repeat(32)).firstKey("Ada", "ada@example.org", "long enough", "phone", false) }
        assertEquals(1, asked.size)
    }

    @Test fun aRefusalIsToldInTheWordsOfTheTetnic() {
        fun says(a: SignUp.Answer) = assertThrows(IllegalStateException::class.java) { signUp(account = a).firstKey("Ada", "a@b", "x", "phone", false) }.message!!
        assertEquals("The password must be at least 8 characters.", says(SignUp.Answer(400, "{\"error\":\"the password must be at least 8 characters\"}")))
        assertTrue("I have an account" in says(SignUp.Answer(409, "{}")))
        assertEquals("The tetnic did not sign you in.", says(SignUp.Answer(200, "{\"ok\":true}")))
    }
}
