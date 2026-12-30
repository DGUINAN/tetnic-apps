package io.vogsphere.tetnic.wallet.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pure phone-wallet index (Claude, 2026-12-17: "index add/remove/lowest free number, JSON both ways as JVM
 * tests"). These run the pure logic only — no Keystore, no SharedPreferences, no screen, nothing enabled.
 */
class WalletIndexTest {

    private fun wallet(set: String, root: String, number: Int, name: String = "w", address: String = "addr", createdMs: Long = 1L) =
        PhoneWallet(set, root, number, name, address, createdMs)

    @Test fun newSetIdIsEightHexChars() {
        val id = WalletIndex.newSetId()
        assertEquals(8, id.length)
        assertTrue("set id must be hex, got $id", id.all { it in "0123456789abcdef" })
        // two ids are (overwhelmingly likely) different
        assertNotEquals(id, WalletIndex.newSetId())
    }

    @Test fun lowestFreeNumberStartsAtZero() {
        assertEquals(0, WalletIndex.lowestFreeNumber(emptyList(), "rootA"))
    }

    @Test fun lowestFreeNumberSkipsUsedNumbers() {
        val wallets = listOf(wallet("s", "rootA", 0), wallet("s", "rootA", 1))
        assertEquals(2, WalletIndex.lowestFreeNumber(wallets, "rootA"))
    }

    @Test fun lowestFreeNumberFillsAGap() {
        // 1 and 2 used, 0 free -> 0
        val wallets = listOf(wallet("s", "rootA", 1), wallet("s", "rootA", 2))
        assertEquals(0, WalletIndex.lowestFreeNumber(wallets, "rootA"))
    }

    @Test fun lowestFreeNumberIsPerRoot() {
        val wallets = listOf(wallet("s", "rootA", 0), wallet("s", "rootA", 1))
        // rootB has nothing yet
        assertEquals(0, WalletIndex.lowestFreeNumber(wallets, "rootB"))
    }

    @Test fun addWalletAndSetAppend() {
        val sets = WalletIndex.addSet(emptyList(), WordSet("s1", "sealed1"))
        val wallets = WalletIndex.addWallet(emptyList(), wallet("s1", "rootA", 0))
        assertEquals(1, sets.size)
        assertEquals(1, wallets.size)
        assertEquals("s1", wallets[0].set)
    }

    @Test fun forgetRemovesTheWalletAndKeepsASharedSet() {
        val w1 = wallet("s1", "rootA", 0)
        val w2 = wallet("s1", "rootA", 1) // same set
        val wallets = listOf(w1, w2)
        val sets = listOf(WordSet("s1", "sealed"))
        val result = WalletIndex.forget(wallets, sets, w1)
        assertEquals(listOf(w2), result.wallets)
        // s1 still used by w2, so the set stays
        assertEquals(listOf(WordSet("s1", "sealed")), result.sets)
    }

    @Test fun forgetDropsTheSetWhenItWasTheLastWallet() {
        val w1 = wallet("s1", "rootA", 0)
        val wallets = listOf(w1)
        val sets = listOf(WordSet("s1", "sealed"))
        val result = WalletIndex.forget(wallets, sets, w1)
        assertTrue(result.wallets.isEmpty())
        assertTrue("the sealed set must go when its last wallet is forgotten", result.sets.isEmpty())
    }

    @Test fun forgetLeavesOtherSetsAlone() {
        val w1 = wallet("s1", "rootA", 0)
        val w2 = wallet("s2", "rootB", 0)
        val wallets = listOf(w1, w2)
        val sets = listOf(WordSet("s1", "sealedA"), WordSet("s2", "sealedB"))
        val result = WalletIndex.forget(wallets, sets, w1)
        assertEquals(listOf(w2), result.wallets)
        assertEquals(listOf(WordSet("s2", "sealedB")), result.sets)
    }

    @Test fun renameChangesOnlyTheName() {
        val w = wallet("s1", "rootA", 3, name = "old", address = "addr7", createdMs = 99L)
        val renamed = WalletIndex.rename(listOf(w), w, "new")
        assertEquals(1, renamed.size)
        assertEquals("new", renamed[0].name)
        assertEquals(w.copy(name = "new"), renamed[0]) // everything else identical
    }

    @Test fun jsonRoundTripsBothLists() {
        val sets = listOf(WordSet("ab12cd34", "c2VhbGVk"), WordSet("99ff00aa", "other"))
        val wallets = listOf(
            wallet("ab12cd34", "rootA", 0, name = "main", address = "7Csb...", createdMs = 1_700_000_000_000),
            wallet("ab12cd34", "rootA", 1, name = "second", address = "5Rzs...", createdMs = 1_700_000_001_000),
            wallet("99ff00aa", "rootB", 0, name = "work", address = "abc...", createdMs = 1_700_000_002_000),
        )
        val json = WalletIndex.toJson(sets, wallets)
        val back = WalletIndex.fromJson(json)
        assertEquals(IndexedWallets(sets, wallets), back)
    }

    @Test fun jsonHandlesEmptyLists() {
        val json = WalletIndex.toJson(emptyList(), emptyList())
        val back = WalletIndex.fromJson(json)
        assertTrue(back.sets.isEmpty())
        assertTrue(back.wallets.isEmpty())
    }

    @Test fun fromJsonSkipsMalformedEntriesWithoutCrashing() {
        // a wallet missing "number" and a set missing "sealed" are skipped; the good ones survive
        val json = """
            {"sets":[{"id":"s1"},{"id":"s2","sealed":"zz"}],
             "wallets":[{"set":"s1","root":"r","name":"n","address":"a","createdMs":5},
                        {"set":"s2","root":"r","number":0,"name":"n","address":"a","createdMs":6}]}
        """.trimIndent()
        val back = WalletIndex.fromJson(json)
        assertEquals(listOf(WordSet("s2", "zz")), back.sets)
        assertEquals(1, back.wallets.size)
        assertEquals("s2", back.wallets[0].set)
    }

    @Test fun fromJsonOfEmptyObjectIsEmpty() {
        val back = WalletIndex.fromJson("{}")
        assertTrue(back.sets.isEmpty())
        assertTrue(back.wallets.isEmpty())
    }

    @Test fun aDamagedListIsNeverTakenForAnEmptyOne() {
        val good = WalletIndex.toJson(listOf(WordSet("s", "x")), listOf(PhoneWallet("s", "r", 0, "n", "a", 1)))
        assertEquals(1, WalletIndex.fromJsonWhole(good).wallets.size)
        for (bad in listOf("{}", "", "{\"sets\":[{\"id\":\"s1\"}],\"wallets\":[]}", good.dropLast(3)))
            org.junit.Assert.assertTrue(bad, runCatching { WalletIndex.fromJsonWhole(bad) }.isFailure)
    }

    @Test fun theSameWordsAgainDoubleNothing() {
        val old = IndexedWallets(listOf(WordSet("old", "dead"), WordSet("other", "o")),
            listOf(PhoneWallet("old", "r", 0, "Daily", "a0", 1), PhoneWallet("old", "r", 1, "Trip", "a1", 2), PhoneWallet("other", "r", 0, "B", "b", 3)))
        val now = WalletIndex.put(old, WordSet("new", "seal"), PhoneWallet("new", "r", 0, "My wallet", "a0", 9))
        assertEquals(listOf("other", "new"), now.sets.map { it.id })
        assertEquals(listOf("new", "new", "other"), now.wallets.map { it.set })
        assertEquals("the names stay", listOf("Daily", "Trip", "B"), now.wallets.map { it.name })
        val more = WalletIndex.put(old, WordSet("n2", "seal"), PhoneWallet("n2", "r", 0, "C", "c", 9))
        assertEquals(3, more.sets.size); assertEquals(4, more.wallets.size)
    }
}
