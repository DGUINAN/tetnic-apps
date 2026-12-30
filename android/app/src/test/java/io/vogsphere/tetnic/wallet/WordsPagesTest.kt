package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.keys.RecoveryWords
import io.vogsphere.tetnic.wallet.ui.screens.wordsOf
import io.vogsphere.tetnic.wallet.ui.screens.wordsTrouble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsPagesTest {
    private val good = RecoveryWords.encode(ByteArray(32) { it.toByte() })

    @Test fun readsWhatPeopleType() = assertEquals(good, wordsOf("  1. " + good.joinToString(",\n") { it.uppercase() } + " "))

    @Test fun saysWhatIsWrong() {
        assertNull(wordsTrouble(good))
        assertTrue(wordsTrouble(good.drop(1))!!.startsWith("These are 23 words"))
        assertTrue(wordsTrouble(listOf("tetnic") + good.drop(1))!!.startsWith("Word 1, "))
        // Two words changed places: the check sum finds it (it misses one in 256; this pair it does not).
        val i = good.indices.first { j -> j > 0 && good[j] != good[0] && runCatching { RecoveryWords.decode(good.toMutableList().also { l -> l[0] = good[j]; l[j] = good[0] }) }.isFailure }
        assertTrue(wordsTrouble(good.toMutableList().also { l -> l[0] = good[i]; l[i] = good[0] })!!.contains("order"))
    }
}
