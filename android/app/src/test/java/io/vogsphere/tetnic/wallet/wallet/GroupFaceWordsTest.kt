package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The description is free text that anybody can register: it must fit into the title and not break it. */
class GroupFaceWordsTest {
    @Test fun theDescriptionIsRead() =
        assertEquals("The home of the makers.", GroupFace.of("""{"name":"Magrathea","description":"The home of the makers."}""").description)

    @Test fun aGroupWithoutOneHasNone() = assertEquals("", GroupFace.of("""{"name":"Magrathea"}""").description)

    @Test fun linesAndControlCharactersBecomeOneLine() = assertEquals("a b c", GroupFace.words("  a\n\n\tb\u0007 c "))

    @Test fun aLongOneIsCut() = GroupFace.words("x".repeat(5000)).let { assertEquals(200, it.length); assertTrue(it.endsWith("\u2026")) }
}
