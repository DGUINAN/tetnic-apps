package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.wallet.DevKeys
import io.vogsphere.tetnic.wallet.wallet.DevRight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevKeysTest {
    // The answer of /admin/devkey-rights as DevKeyRightsRoutes writes it.
    private val json = """{"keys":[
        {"scope":"0A0B0C0D","rootKeySha256":"AA11BB22CC33DD44EE55FF6600112233445566778899AABBCCDDEEFF00112233","fingerprint":"AA11BB22CC33DD44","stored":false,"onChain":true,"trustAnchor":false,"sign":false,"memories":true,"towels":false,"memoriesChange":2,"sinceEpoch":812,"by":"7f3a9c"},
        {"scope":"01020304","rootKeySha256":"FF00FF00FF00FF00FF00FF00FF00FF00FF00FF00FF00FF00FF00FF00FF00FF00","fingerprint":"FF00FF00FF00FF00","stored":false,"onChain":true,"trustAnchor":true,"sign":false,"memories":true,"towels":false,"name":"tetnic build"},
        {"scope":"0A0B0C0D","rootKeySha256":"1234123412341234123412341234123412341234123412341234123412341234","fingerprint":"1234123412341234","stored":true,"onChain":false,"trustAnchor":false,"sign":true,"memories":false,"towels":false,"name":"zaphod"},
        {"scope":"","rootKeySha256":"","stored":true}]}"""

    @Test fun list() {
        val all = DevKeys.parse(json)
        // Stored here first, then the trust anchors, then the others; a row without scope and key is no key.
        assertEquals(listOf("zaphod", "tetnic build", "Key AA11BB22CC33DD44"), all.map { it.title })
        val (mine, anchor, other) = all
        assertTrue(mine.stored && mine.sign && !mine.onChain)
        assertTrue(anchor.anchor && anchor.memories)
        assertEquals(812L, other.sinceEpoch); assertEquals("7f3a9c", other.by); assertNull(mine.sinceEpoch)
        assertEquals("0A0B0C0D:1234123412341234123412341234123412341234123412341234123412341234", mine.id)
        assertEquals("stored here", DevKeys.whereWords(mine)); assertEquals("on the chain, trust anchor", DevKeys.whereWords(anchor))
        assertEquals("signs here", DevKeys.rightsWords(mine)); assertEquals("memories", DevKeys.rightsWords(other))
        assertTrue(DevKeys.parse("""{"keys":[]}""").isEmpty()); assertTrue(DevKeys.parse("{}").isEmpty())
    }

    @Test fun whatCanBeChanged() {
        val (mine, anchor, other) = DevKeys.parse(json)
        assertEquals(listOf(false, true, true), DevRight.values().map { it.groupWide })
        assertNull(DevKeys.fixed(mine, DevRight.Sign))
        assertTrue(DevKeys.fixed(other, DevRight.Sign)!!.contains("does not hold the secret key"))
        assertTrue(DevKeys.fixed(anchor, DevRight.Memories)!!.contains("trust anchor"))
        assertNull(DevKeys.fixed(anchor, DevRight.Towels)); assertNull(DevKeys.fixed(other, DevRight.Memories))
        assertTrue(DevKeys.fixed(mine, DevRight.Memories)!!.contains("not on the chain"))
        assertTrue(DevKeys.has(other, DevRight.Memories)); assertFalse(DevKeys.has(other, DevRight.Towels)); assertTrue(DevKeys.has(mine, DevRight.Sign))
    }

    @Test fun theChangeThatIsSent() {
        val (mine, _, other) = DevKeys.parse(json)
        val off = DevKeys.change(other, DevRight.Memories, false, "never sent")
        assertEquals("0A0B0C0D", off.getString("scope")); assertEquals(other.root, off.getString("rootKeySha256"))
        assertEquals("memories", off.getString("right")); assertFalse(off.getBoolean("allowed")); assertFalse(off.has("password"))
        // The password goes only with letting a tetnic sign; taking that away needs none.
        assertTrue(DevKeys.needsPassword(DevRight.Sign, true)); assertFalse(DevKeys.needsPassword(DevRight.Sign, false)); assertFalse(DevKeys.needsPassword(DevRight.Towels, true))
        assertEquals("secret", DevKeys.change(mine, DevRight.Sign, true, "secret").getString("password"))
        assertFalse(DevKeys.change(mine, DevRight.Sign, false, "secret").has("password"))
        val after = DevKeys.parseOne("""{"scope":"0A0B0C0D","rootKeySha256":"${other.root}","fingerprint":"AA11BB22CC33DD44","stored":false,"onChain":true,"trustAnchor":false,"sign":false,"memories":false,"towels":false,"memoriesChange":3,"sinceEpoch":815,"by":"7f3a9c","ok":true}""")
        assertEquals(other.id, after.id); assertFalse(after.memories); assertEquals(815L, after.sinceEpoch)
    }

    @Test fun refusalsInPlainWords() {
        assertEquals("This member does not hold the secret key, so it cannot sign with it.", DevKeys.refusal(409, "this member does not hold the secret key, so it cannot sign with it"))
        assertEquals("This tetnic does not have this page of developer keys yet.", DevKeys.refusal(404, null))
        assertEquals("The group has not answered yet. Look again in a moment.", DevKeys.refusal(504, " "))
        assertEquals("This tetnic cannot be reached.", DevKeys.refusal(null, null))
        assertTrue(DevKeys.refusal(403, null).contains("admin role"))
    }
}
