package io.vogsphere.tetnic.wallet.data

import io.vogsphere.tetnic.wallet.ui.screens.roleNames
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.Rights
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.using
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyChoicesTest {
    private fun e(id: String, url: String, root: String, token: String, others: List<String> = emptyList()) = TetnicEntry(id, url, root, id, token, others = others)

    @Test fun `the same tetnic first, then the group, and a key goes only to the tetnic it was made for`() {
        val a = e("a", "https://a.ts.net:10000", "g1", "k1", listOf("k0"))
        val again = e("a2", "https://A.ts.net:10000/", "g1", "k2")
        val b = e("b", "https://b.ts.net:10000", "g1", "k3", listOf("k-old-b"))
        val stranger = e("c", "https://c.ts.net:10000", "g2", "k4")
        val got = keyChoices(listOf(b, stranger, a, again), a)
        assertEquals(listOf("k0", "k2", "k3"), got.map { it.token })
        assertEquals(listOf("a", "a2", "b"), got.map { it.entry.id })
    }

    @Test fun `without a known group only the same tetnic counts, an empty key is none`() {
        val a = e("a", "https://a.ts.net", "", "k1")
        assertEquals(emptyList<KeyChoice>(), keyChoices(listOf(a, e("b", "https://b.ts.net", "", "k2"), e("a3", "https://a.ts.net", "", "")), a))
    }

    @Test fun `a new key keeps the old one, and choosing it again changes their places`() {
        val one = e("a", "https://a.ts.net", "g", "k1").using("k2")
        assertEquals("k2" to listOf("k1"), one.token to one.others)
        val back = one.using("k1")
        assertEquals("k1" to listOf("k2"), back.token to back.others)
        assertEquals(emptyList<String>(), e("a", "https://a.ts.net", "g", "").using("k1").others)
    }

    @Test fun `roles in plain words, also from a tetnic that names none`() {
        assertEquals(listOf("admin", "exchange", "user"), roleNames(AdminClient.parseRights("""{"admin":true,"label":"Anna","roles":["inference","exchange","admin"]}""")))
        assertEquals(listOf("user"), roleNames(AdminClient.parseRights("""{"admin":false,"label":"Anna"}""")))
        assertEquals(listOf("admin"), roleNames(Rights(true)))
    }
}
