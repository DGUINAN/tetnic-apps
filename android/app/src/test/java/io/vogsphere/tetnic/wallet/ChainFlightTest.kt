package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.screens.About
import io.vogsphere.tetnic.wallet.ui.screens.nameFor
import io.vogsphere.tetnic.wallet.ui.screens.sameGroup
import io.vogsphere.tetnic.wallet.ui.screens.sameHost
import io.vogsphere.tetnic.wallet.wallet.BlockRow
import io.vogsphere.tetnic.wallet.wallet.KnownTetnic
import io.vogsphere.tetnic.wallet.wallet.WalletSend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChainFlightTest {
    private fun block(vararg types: String) = BlockRow(1, "r", types.toList(), listOf(0), 3, 2)

    @Test fun theColourSaysWhatABlockIsAbout() {
        assertEquals(About.Nothing, About.of(block("Sha256Artifact", "BlockHeader")))
        assertEquals(About.Money, About.of(block("Sha256Artifact", "BlockHeader", "VogsBalance", "VogsBalance")))
        assertEquals(About.Memory, About.of(block("BlockHeader", "AIIntent", "VogsBalance")))
        assertEquals(About.Members, About.of(block("BlockHeader", "GroupCipherShare")))
        assertEquals("programs before all else", About.Code, About.of(block("VogsBalance", "Towel", "GroupCipherShare")))
        assertEquals(About.Other, About.of(block("SomethingNew")))
    }

    @Test fun oneTetnicIsKnownOnlyOnce() {
        assertTrue(sameHost("https://server-3.example.net:10000/v1", "https://SERVER-3.example.net:10000"))
        assertFalse(sameHost("https://a.example.net:10000", "https://a.example.net:10001"))
        assertFalse(sameHost("not an address", "not an address"))
    }

    @Test fun aTetnicIsKnownByItsGroupToo() {
        val root = "7eb17da6" + "11".repeat(28)
        val whole = WalletSend.base58Encode(root.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        assertTrue("as the trial tetnics write it, 9XZLwBxF4tbV", whole.startsWith("9XZLw"))
        assertTrue(sameGroup(root, whole.take(12)))
        assertFalse(sameGroup(root, "9XZLwBxF4tbW"))
        assertFalse(sameGroup("", whole.take(12)))
        assertFalse(sameGroup(root, ""))
    }

    @Test fun zerosInFrontLeadTheText() {
        val raw = ByteArray(32) { if (it < 2) 0 else 7 }
        assertTrue(WalletSend.base58Encode(raw).startsWith("11"))
        assertFalse(WalletSend.base58Encode(raw).endsWith("11"))
    }

    @Test fun aNewTetnicIsCalledLikeItsOnlyAgent() {
        fun k(name: String, vararg models: String) = KnownTetnic("9XZLwBxF4tbV", name, "https://server-3.example.net:10000/v1", models.toList(), true)
        assertEquals("Marvin", nameFor(k("server-3", "marvin"), listOf("server-3")))
        assertEquals("Marvin", nameFor(k("9XZLwBxF4tbV", "marvin"), emptyList()))
        assertEquals("a name that somebody gave stays", null, nameFor(k("Heart of Gold", "marvin"), emptyList()))
        assertEquals(null, nameFor(k("server-3", "marvin"), listOf("marvin")))
        assertEquals(null, nameFor(k("server-3", "marvin", "eddie"), emptyList()))
        assertEquals(null, nameFor(k("server-3"), emptyList()))
    }
}
