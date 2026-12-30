package io.vogsphere.tetnic.wallet.data

import io.vogsphere.tetnic.wallet.wallet.Bootstrap
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure selector helpers (Claude, #3, 2026-12-15): grouping by keychain, default selection, root prefix. */
class TetnicsHelpersTest {

    private fun entry(id: String, root: String, label: String = id) =
        TetnicEntry(id, "https://h$id.ts.net", root, label, "tok-$id")

    @Test
    fun groupsEntriesByKeychainRoot() {
        val a = entry("a", "root1", "Alpha")
        val b = entry("b", "root2", "Beta")
        val c = entry("c", "root1", "Gamma") // second access token on the same keychain
        val groups = groupTetnics(listOf(a, b, c))
        assertEquals(2, groups.size)
        assertEquals("root1", groups[0].keychainRoot)
        assertEquals(listOf("a", "c"), groups[0].entries.map { it.id })
        assertEquals("root2", groups[1].keychainRoot)
        assertEquals(listOf("b"), groups[1].entries.map { it.id })
    }

    @Test
    fun preservesFirstSeenOrder() {
        val groups = groupTetnics(listOf(entry("z", "r2"), entry("y", "r1")))
        assertEquals(listOf("r2", "r1"), groups.map { it.keychainRoot })
    }

    @Test
    fun defaultSelectionPrefersLastUsed() {
        val a = entry("a", "r1")
        val b = entry("b", "r1")
        assertEquals(b, defaultSelection(listOf(a, b), "b"))
        assertEquals(a, defaultSelection(listOf(a, b), "missing"))
        assertEquals(a, defaultSelection(listOf(a, b), null))
        assertNull(defaultSelection(emptyList(), null))
    }

    @Test
    fun rootPrefixTruncatesLongRoots() {
        assertEquals("abc", rootPrefix("abc"))
        val long = "e874ed9fe7b807a7ad24e6e351681bc5"
        assertEquals("e874ed9f\u2026", rootPrefix(long))
        assertEquals(9, rootPrefix(long).length)
    }

    // ---- Pre-seeded anchors ----

    @Test
    fun anchorEntriesAreTokenFreeAndMarked() {
        val entries = AnchorData.entries()
        assertEquals(1, entries.size)
        val amd = entries[0]
        assertEquals("anchor-amd5900", amd.id)
        assertEquals("amd5900", amd.tokenLabel)
        assertEquals("https://amd5900.tailbeedfb.ts.net:10000", amd.url)  // FQDN, not the MagicDNS-dependent short name (Prax, 2026-12-15); HTTPS on :10000 per review point D (Claude, 2026-12-16) — HTTPS on :40001 reaches nothing
        assertEquals("477a203301479f2ced049d42c039fa0bc2d49f67ad07df2d4c05588b6635336d", amd.keychainRoot)
        assertEquals("", amd.token)          // no token baked into the APK
        assertEquals(true, amd.isAnchor)     // built-in, not user-saved
    }

    @Test
    fun firstRunIgnoresAnchors() {
        val anchorOnly = AnchorData.entries()
        assertEquals(true, firstRun(anchorOnly))                       // fresh install → welcome shows
        val withSaved = anchorOnly + entry("saved", "r1")
        assertEquals(false, firstRun(withSaved))                       // a saved tetnic clears the gate
        assertEquals(true, firstRun(emptyList()))                      // no saved tetnic → still first run
    }

    @Test
    fun anchorIsDefaultSelectionOnFreshInstall() {
        val tetnics = AnchorData.entries() + entry("saved", "r1")
        assertEquals("anchor-amd5900", defaultSelection(tetnics, null)?.id)   // amd5900 is the default
        assertEquals("saved", defaultSelection(tetnics, "saved")?.id)         // last-used wins
    }

    // ---- Claude's repairs, 2026-12-17 (repair 2): one tetnic per address ----

    @Test
    fun normalizedAddressIgnoresTrailingSlashAndHostCase() {
        assertEquals("https://amd5900.tailbeedfb.ts.net:10000",
            normalizedAddress("https://amd5900.tailbeedfb.ts.net:10000/"))
        assertEquals(normalizedAddress("https://amd5900.tailbeedfb.ts.net:10000"),
            normalizedAddress("HTTPS://AMD5900.tailbeedfb.ts.net:10000"))
        assertTrue(sameAddress("https://amd5900.tailbeedfb.ts.net:10000", "https://amd5900.tailbeedfb.ts.net:10000/"))
        assertFalse(sameAddress("https://amd5900.tailbeedfb.ts.net:10000", "https://amd5900.tailbeedfb.ts.net:10001"))
    }

    @Test
    fun aSavedEntryHidesTheBuiltInAnchorOfTheSameAddress() {
        val anchor = AnchorData.anchors[0]   // https://amd5900.tailbeedfb.ts.net:10000
        val own = TetnicEntry("tetnic-1", "https://AMD5900.tailbeedfb.ts.net:10000/", "r1", "amd5900", "tok")
        assertEquals(emptyList<AnchorData.Anchor>(), withoutOwnEntry(listOf(anchor), listOf(own)))  // hidden — same address, other case and trailing slash
        assertEquals(listOf(anchor), withoutOwnEntry(listOf(anchor), emptyList()))             // nothing saved → the built-in stays
        val other = TetnicEntry("tetnic-2", "https://server-1.ts.net:10000", "r2", "server-1", "tok")
        assertEquals(listOf(anchor), withoutOwnEntry(listOf(anchor), listOf(other)))           // a different tetnic does not hide it
        assertEquals("an entry for another machine of the group hides it too", emptyList<AnchorData.Anchor>(),
            withoutOwnEntry(listOf(anchor.copy(more = listOf(other.url))), listOf(other)))
    }

    /** New users who scan nothing start with one of our nodes. */
    @Test
    fun aNewUserGetsAMachineOfOurGroupThatIsThere() {
        val ours = byteArrayOf(1, 2, 3)
        val a = AnchorData.Anchor("a", "ours", "https://one", Bootstrap.sha256Hex(ours), listOf("https://two", "https://three"))
        val there = { up: Set<String> -> { url: String -> if (up.any { url == "$it/auth/chain-root.json" }) (if (url.startsWith("https://four")) byteArrayOf(7) else ours) else throw java.io.IOException("away") } }
        val b = a.copy(id = "b", label = "second", url = "https://four", keychainRoot = Bootstrap.sha256Hex(byteArrayOf(7)), more = emptyList())
        val homes = homesOf(emptyList(), null, listOf(a, b)); val home = homes[0]
        val at = { up: Set<String> -> firstThere(homes, there(up))?.second }
        assertEquals("then our second group", "https://four", at(setOf("https://four")))
        assertTrue(standInWarning(homes, homes[1] to "https://four")!!.endsWith("in another group."))
        assertEquals("position zero first", "https://one", at(setOf("https://one", "https://two")))
        assertEquals("https://three", at(setOf("https://three")))
        assertEquals(null, at(emptySet()))
        assertEquals("another group at the first address", "https://two",
            firstThere(home.urls, home.root) { url -> if (url.startsWith("https://one")) byteArrayOf(9) else ours })
        val row = AnchorData.entries(mapOf("a" to "https://two"), listOf(a)).single()
        assertEquals(listOf("a", "https://two", a.keychainRoot, ""), listOf(row.id, row.url, row.keychainRoot, row.token))
        assertEquals("https://one", AnchorData.entries(from = listOf(a)).single().url)
        assertEquals(null, standInWarning(homes, home to "https://one"))
        assertTrue(standInWarning(homes, home to "https://maple.example.org")!!.startsWith("ours does not answer right now. You are on maple,"))
        assertTrue(standInWarning(homes, null)!!.startsWith("None of our machines"))
    }

    /** The remembered group first, then the built-in one, its first machine first. */
    @Test
    fun aPersonWithAGroupStartsThereAndIsToldWhenNot() {
        val one = TetnicEntry("1", "https://h1", "r1", "h1", "k1"); val two = TetnicEntry("2", "https://h2", "r2", "h2", "k2")
        val three = TetnicEntry("3", "https://h3", "r2", "h3", "k3"); val noKey = TetnicEntry("4", "https://h4", "r2", "h4", "")
        val homes = homesOf(listOf(one, two, three, noKey), "3", AnchorData.anchors); val home = homes[0]
        assertEquals(Home("r2", "h3", listOf("https://h3", "https://h2"), anchor = null), home)   // the last used, then the same group's, with a key
        assertEquals("then ours, primary and secondary", AnchorData.anchors.map { it.id }, homes.drop(1).map { it.anchor })
        assertEquals(null, standInWarning(homes, home to "https://h3"))
        assertEquals("h3 does not answer right now. You are on h2, another machine of the same group. Your wallets at h3 may not show until it answers again.",
            standInWarning(homes, home to "https://h2"))
        assertTrue(standInWarning(homes, homes[1] to homes[1].urls[0])!!.endsWith("in another group. Your wallets at h3 may not show until it answers again."))
        assertTrue(standInWarning(homes, null)!!.startsWith("h3 does not answer, and our machines do not either."))
        assertEquals(emptyList<Home>(), homesOf(listOf(one.copy(keychainRoot = "")), "1", AnchorData.anchors))
    }

    @Test
    fun aGroupShowsItsFaceOnlyWhenTheMachineProvesIt() {
        val root = byteArrayOf(4, 5); val b64 = java.util.Base64.getEncoder().encodeToString(root)
        val get = { url: String -> if (url == "https://h/auth/chain-root.json") """{"root_bytes_b64":"$b64"}"""
            else if (url == "https://h/landing-host.json") """{"name":"Our Home","ticker":"OQFG","members":4,"consensus":3}""" else throw java.io.IOException(url) }
        val face = io.vogsphere.tetnic.wallet.wallet.GroupFace.at("https://h/", Bootstrap.sha256Hex(root), get)!!
        assertEquals("Our Home", face.name); assertEquals("OQFG · 4 machines, 3 must agree", face.numbers)
        assertEquals(null, io.vogsphere.tetnic.wallet.wallet.GroupFace.at("https://h", Bootstrap.sha256Hex(byteArrayOf(6)), get))
    }

    @Test
    fun aRescannedAddressKeepsItsEntryIdAndName() {
        val saved = TetnicEntry("tetnic-keep", "https://amd5900.tailbeedfb.ts.net:10000", "r1", "My amd", "old-key")
        // The same address again (other case, trailing slash): the saved entry keeps its id — and its name.
        assertEquals("tetnic-keep", claimedEntryId(listOf(saved), "https://AMD5900.tailbeedfb.ts.net:10000/", "tetnic-new"))
        // A different address gets the fresh id.
        assertEquals("tetnic-new", claimedEntryId(listOf(saved), "https://server-1.ts.net:10000", "tetnic-new"))
        // A built-in anchor is never the person's own entry.
        val anchor = AnchorData.entries()[0]
        assertEquals("tetnic-new", claimedEntryId(listOf(anchor), anchor.url, "tetnic-new"))
    }

    @Test
    fun aBuiltInRowsKeyGoesIntoAnOwnEntry() {
        val anchor = AnchorData.entries()[0]
        val own = ownEntryForBuiltIn(anchor, "the-key", "tetnic-1")
        assertEquals("https://amd5900.tailbeedfb.ts.net:10000", own.url)
        assertEquals(anchor.keychainRoot, own.keychainRoot)
        assertEquals("amd5900", own.tokenLabel)   // the host's short name
        assertEquals("the-key", own.token)
        assertFalse(own.isAnchor)                 // the person's own, editable entry
    }

    @Test fun aGroupShowsOnlyAProperLogo() {
        val pic = io.vogsphere.tetnic.wallet.wallet.GroupFace.Companion::picture
        fun png(side: Int, bytes: Int) = ByteArray(bytes).also { byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()).copyInto(it); for (at in listOf(16, 20)) { it[at + 2] = (side / 256).toByte(); it[at + 3] = side.toByte() } }
        fun data(b: ByteArray) = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(b)
        assertEquals(32_768, pic(data(png(512, 32_768)))!!.size)
        for (bad in listOf("", "https://x/logo.png", "data:image/svg+xml;base64,AAAA", "data:image/png;base64,***", data(png(513, 100)), data(png(0, 100)), data(png(64, 32_769)), data(ByteArray(100))))
            assertEquals(bad.take(40), null, pic(bad))
    }
}
