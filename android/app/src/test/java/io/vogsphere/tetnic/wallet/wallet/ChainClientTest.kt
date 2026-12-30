package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChainClientTest {
    @Test fun `a page of blocks and where it goes on`() {
        val p = ChainClient.parsePage("""{"head":7,"blocks":[{"epoch":7,"root":"b64:abc","artifacts":2,"types":["CurrencyIssueArtifact","CurrencyIssueArtifact"],"signers":[0,2],"generation":1,"members":3,"consensus":2}],"next":6}""")
        assertEquals(7L, p.head); assertEquals(6L, p.next); assertEquals("abc", p.rows[0].root); assertEquals(listOf(0, 2), p.rows[0].signers)
        assertNull(ChainClient.parsePage("""{"head":null,"blocks":[],"next":null}""").head)
    }

    @Test fun `one block with its tree`() {
        val b = ChainClient.parseBlock("""{"epoch":3,"previous":"b64:p","root":"b64:r","merkle":{"leaves":3,"layers":[["b64:r"],["b64:x","b64:c"],["b64:a","b64:b",null,null]]},
            "artifacts":[{"ordinal":0,"type":"AIMemoryArtifact","hash":"b64:a","leaf":{"layer":2,"position":0},"ess":{"path_reaches_root":true},"json":{"text":"hi"}},
                         {"ordinal":2,"type":"X","hash":"b64:c","leaf":{"layer":1,"position":1},"ess":{"path_reaches_root":false},"label":"x"}],
            "signature":{"present":true,"signers":[1],"verified":true,"members":3,"consensus":2}}""")
        assertEquals(listOf("a", "b", null, null), b.layers[2]); assertEquals(true, b.verified); assertEquals("p", b.previous)
        assertTrue(b.items[0].proven && !b.items[1].proven); assertTrue(b.items[0].json!!.contains("hi")); assertNull(b.items[1].json)
        assertEquals(listOf(2 to 1, 1 to 0, 0 to 0), ChainClient.way(2 to 1))
        assertEquals(listOf(1 to 1, 0 to 0), ChainClient.way(b.items[1].leaf))
    }

    @Test fun `kinds read like words`() {
        assertEquals("Currency issue", ChainClient.kind("CurrencyIssueArtifact"))
        assertEquals("2 × Currency issue, Towel", io.vogsphere.tetnic.wallet.ui.screens.kinds(listOf("Towel", "CurrencyIssueArtifact", "CurrencyIssueArtifact")))
        assertEquals("Nothing new", io.vogsphere.tetnic.wallet.ui.screens.kinds(listOf("Sha256Artifact", "BlockHeader")))
    }

    @Test fun `a balance in words`() {
        val item = BlockItem("VogsBalance", "h", 1 to 0, true, """{"VogsBalance":{"binary":"b58:8Kw","uint60":480,"uint60_1":12}}""")
        val (a, n, sent) = ChainClient.balance(item)!!; assertEquals("8Kw", a); assertEquals("0.00000048", n.stripTrailingZeros().toPlainString()); assertEquals(12L, sent)
        assertNull(ChainClient.balance(item.copy(json = "{}")))
    }

    @Test fun `what was found and where the search goes on`() {
        val h = ChainClient.parseHits("""{"head":9,"hits":[{"epoch":4,"in":"content"}],"next":3}""")
        assertEquals(listOf(4L to "content"), h.hits); assertEquals(3L, h.next)
    }
}
