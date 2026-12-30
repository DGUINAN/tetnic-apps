package io.vogsphere.tetnic.wallet.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A choice arranges the app and must never lock anybody out of a page. */
class PersonaTest {
    private val simple = Persona.entries - Persona.Everything

    @Test fun everythingIsTheAppAsItWas() {
        assertEquals(listOf(Dest.Home, Dest.Markets, Dest.Wallet, Dest.Chat, Dest.Manage), Persona.Everything.tabs(null))
        assertEquals(null, Persona.Everything.shortMenu(null))
        assertEquals(Dest.Home, Persona.Everything.start(null))
    }

    @Test fun aSimpleChoiceHasFewTabsAndAlwaysTheMenu() = simple.forEach { p ->
        val tabs = p.tabs(null)
        assertTrue("$p: ${tabs.size} tabs", tabs.size in 3..4)
        assertEquals("$p", Dest.Manage, tabs.last())
        assertEquals("$p", tabs.toSet().size, tabs.size)
        assertTrue("$p", p.start(null) in tabs)
        assertTrue("$p: a menu of ${p.shortMenu(null)!!.size}", p.shortMenu(null)!!.size <= 7)
    }

    @Test fun theWayInAndTheSignInAreNeverHidden() = simple.forEach { p ->
        assertTrue("$p", (p.tabs(null) + p.shortMenu(null)!!).containsAll(Persona.ALWAYS))
    }

    @Test fun noAdminPageWithoutTheRight() = Persona.entries.forEach { p ->
        assertFalse("$p", (p.tabs(null) + p.shortMenu(null).orEmpty()).any { it == Dest.Admin || it.underAdmin() })
    }

    @Test fun everyPageHasADoorInTheWholeMenu() {
        val text = File("src/main/java/io/vogsphere/tetnic/wallet/ui/screens/ManageScreen.kt").readText()
        (Dest.values().toList() - Dest.Manage).forEach { assertTrue("no door to $it", Regex("Door\\(.*Dest\\.$it\\)").containsMatchIn(text)) }
    }

    @Test fun theLitTabIsAlwaysOneThatIsThere() = Persona.entries.forEach { p ->
        Dest.values().forEach { d -> assertTrue("$p $d", litTab(d, p.tabs(null)) in p.tabs(null)) }
    }
}
