package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.Dest
import io.vogsphere.tetnic.wallet.ui.Panes
import io.vogsphere.tetnic.wallet.ui.SizeClass
import io.vogsphere.tetnic.wallet.ui.engineBesideWallets
import io.vogsphere.tetnic.wallet.ui.menuBeside
import io.vogsphere.tetnic.wallet.ui.panesFor
import io.vogsphere.tetnic.wallet.ui.railFor
import io.vogsphere.tetnic.wallet.ui.sizeClassOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The room the app has, and what stands side by side in it. */
class WindowSizeTest {
    @Test fun sizes() {
        // Folded, about 360 to 400 dp; unfolded, about 721; a tablet, also lying down.
        assertEquals(SizeClass.Compact, sizeClassOf(360f)); assertEquals(SizeClass.Compact, sizeClassOf(411f)); assertEquals(SizeClass.Compact, sizeClassOf(599.9f))
        assertEquals(SizeClass.Medium, sizeClassOf(600f)); assertEquals(SizeClass.Medium, sizeClassOf(721f)); assertEquals(SizeClass.Medium, sizeClassOf(839f))
        assertEquals(SizeClass.Expanded, sizeClassOf(840f)); assertEquals(SizeClass.Expanded, sizeClassOf(1280f))
        assertFalse(railFor(SizeClass.Compact)); assertTrue(railFor(SizeClass.Medium)); assertTrue(railFor(SizeClass.Expanded))
    }

    @Test fun panes() {
        // A phone stays as it is: one pane everywhere, no menu beside anything.
        Dest.values().forEach { d -> assertEquals(d.name, Panes.One, panesFor(SizeClass.Compact, d)); assertFalse(d.name, menuBeside(SizeClass.Compact, d)) }
        for (size in listOf(SizeClass.Medium, SizeClass.Expanded)) {
            assertEquals(Panes.Split, panesFor(size, Dest.Home))
            listOf(Dest.Wallet, Dest.Chat, Dest.Markets, Dest.Manage, Dest.Admin, Dest.Memories, Dest.Conversations, Dest.Live).forEach { assertEquals(it.name, Panes.ListDetail, panesFor(size, it)) }
            // The menu stands beside its own pages only.
            listOf(Dest.Manage, Dest.Admin, Dest.Usage, Dest.Keys, Dest.Conversations, Dest.Messages, Dest.Live, Dest.Telemetry, Dest.AllConversations).forEach { assertTrue(it.name, menuBeside(size, it)) }
            listOf(Dest.Home, Dest.Wallet, Dest.Chat, Dest.Markets, Dest.Memories, Dest.DevKeys, Dest.Decisions, Dest.Chain).forEach { assertFalse(it.name, menuBeside(size, it)) }
        }
        assertFalse(engineBesideWallets(SizeClass.Compact)); assertFalse(engineBesideWallets(SizeClass.Medium)); assertTrue(engineBesideWallets(SizeClass.Expanded))
    }

    @Test fun loadKeyColumns() {
        assertEquals(listOf(false, false, true), listOf(SizeClass.Compact, SizeClass.Medium, SizeClass.Expanded).map { io.vogsphere.tetnic.wallet.ui.loadInTwoColumns(it) })
        // The pages added since: each stands beside the Manage menu when unfolded, except the memories, which bring their own list.
        assertEquals(listOf(true, true, false), listOf(Dest.Messages, Dest.Conversations, Dest.Memories).map { menuBeside(SizeClass.Medium, it) })
        assertEquals(listOf(false, false, false), listOf(Dest.Messages, Dest.Conversations, Dest.Memories).map { menuBeside(SizeClass.Compact, it) })
    }
}
