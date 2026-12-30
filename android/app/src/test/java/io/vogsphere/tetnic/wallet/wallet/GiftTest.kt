package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

class GiftTest
{
    private val scope = "19f4be64"
    private val seed = ByteArray(32) { it.toByte() }
    private val k = Base64.getUrlEncoder().withoutPadding().encodeToString(seed)
    private val group = "61b4df63f1f3327bc70d0f99bfd79bb426f90bdd157eeae95665429563c6b550"

    @Test fun aCodeForEverybodyAndAGiftAreRead()
    {
        val c = Gift.parse("Look: tetnic://gift?v=1&h=a.example.net:8443&h=b.example.net&s=$scope&o=tree%201 !")!!
        assertEquals(listOf("https://a.example.net:8443", "https://b.example.net"), c.hosts)
        assertEquals("tree 1", c.offer); assertNull(c.seed)
        val g = Gift.parse("tetnic://gift?v=1&h=a.example.net&s=$scope&o=g1&k=$k&m=For%20you")!!
        assertArrayEquals(seed, g.seed); assertEquals("For you", g.words)
    }

    @Test fun whatIsNotWholeOrStrangeIsNoCode()
    {
        val good = "tetnic://gift?v=1&h=a.example.net&s=$scope&o=x"
        assertNotNull(Gift.parse(good))
        for (bad in listOf("", "tetnic:abc", "tetnic://gift", good.replace("v=1", "v=2"), good.replace("a.example.net", "a.example.net%2Fevil"), good.replace("a.example.net", "user@evil.net"),
            good.replace("h=a.example.net", "h="), good.replace(scope, "xyz"), good.replace("o=x", "o="), good.replace("o=x", "o=b58%3Aabc"), "$good&o=y", "$good&k=", "$good&k=AAAA", "$good&k=$k&k=$k",
            "$good&m=%", good + "&h=c.net".repeat(5)))
            assertNull(bad, Gift.parse(bad))
    }

    /** The bytes the group's own program makes of the same text (op bytes, 2026-12-29). */
    @Test fun theBytesAreThoseOfTheGroup()
    {
        val want = "DAYEa2luZAoRcHJvbW90aW9ucy9yZWRlZW0FZ3JvdXAKQDYxYjRkZjYzZjFmMzMyN2JjNzBkMGY5OWJmZDc5YmI0MjZmOTBiZGQxNTdlZWFlOTU2NjU0Mjk1NjNjNmI1NTAIb2ZmZXJfaWQKBnRyZWUgMQJ0bw0EAQIDBAJhdAoNMTc5ODQ5MjAwMDAwMApwdWJsaWNfa2V5DQMBAgM="
        val f = listOf("kind" to "promotions/redeem", "group" to group, "offer_id" to "tree 1", "to" to "b58:2VfUX", "at" to "1798492000000", "public_key" to "b64:AQID")
        assertEquals(want, Base64.getEncoder().encodeToString(Gift.bytesOf(f)))
    }

    @Test fun theAnswersOfTheDoor()
    {
        assertEquals(Gift.Offer(5_000_000_000, "public", 3, "open", "Hello"), Gift.parseOffer("""{"ok":true,"offer":{"id":"x","kind":"public","each":5000000000,"number":9,"left":3,"status":"open","note":"Hello"}}"""))
        assertEquals(Gift.Answer("paid", 7), Gift.parseAnswer("""{"ok":true,"state":"paid","each":7}"""))
        assertEquals("This code is used up.", Gift.refusal(409, """{"ok":false,"error":"this code is used up"}"""))
        assertTrue(Gift.refusal(503, "<html>").contains("Try again"))
    }

    /** With GIFT_OUT=file the texts are written down, and the group's own program checks the signatures. */
    @Test fun aClaimIsSignedByTheRightKeyAndNamesTheWallet()
    {
        assumeTrue(File("src/main/cpp/walletkeys/build/host/libtetnicwalletkeys.so").exists())
        val wallet = io.vogsphere.tetnic.wallet.keys.WalletVault.WalletRef(ByteArray(32) { 7 }, 3)
        val to = WalletSend.addressB58(wallet, PqSigning.unhex(group))
        val everybody = Gift.claim(wallet, group, "tree \"1\" ü", to, 1798492000000, ); val gift = Gift.claim(Gift.keyOf(seed), group, "g1", to, 1798492000000)
        val a = JSONObject(everybody).getJSONObject("payload"); val b = JSONObject(gift).getJSONObject("payload")
        assertEquals("b58:$to", a.getString("to")); assertEquals("b58:$to", b.getString("to"))
        assertEquals("tree \"1\" ü", a.getString("offer_id"))
        assertNotEquals(a.getString("public_key"), b.getString("public_key"))
        System.getenv("GIFT_OUT")?.let { File(it).writeText(everybody + "\n" + gift + "\n") }
    }
}
