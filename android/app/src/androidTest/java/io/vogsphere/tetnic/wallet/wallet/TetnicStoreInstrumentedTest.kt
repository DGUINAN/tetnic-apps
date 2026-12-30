package io.vogsphere.tetnic.wallet.wallet

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Review point 3 (Claude, 2026-12-16, IMPORTANT): TetnicStore.encryptToken supplied its own IV
 * (SecureRandom + GCMParameterSpec), which AndroidKeyStore refuses on API 31+ — "Caller-provided IV not
 * permitted" — so on every modern phone a saved tetnic's access token could not be stored at all. This
 * test is RED on the pre-fix build (the store throws inside add) and GREEN after the fix: the Keystore
 * generates the IV, read back through cipher.iv, the same way PhoneTokenStore.encrypt does it. Tokens
 * stored earlier stay readable because decryptToken is unchanged (it decrypts with the stored IV).
 */
@RunWith(AndroidJUnit4::class)
class TetnicStoreInstrumentedTest {

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun aStoredTokenRoundTripsThroughTheKeystore() {
        val store = TetnicStore(ctx)
        val id = "itest-tetnic-token"
        val token = "the-secret-token-value"
        store.remove(id) // clean slate in case a prior run left one behind
        // Pre-fix this throws inside add(): encryptToken supplies its own IV, refused on API 31+.
        store.add(TetnicEntry(id, "http://tetnic.example:45001", "root123", "label", token))
        val entry = store.all().firstOrNull { it.id == id }
        assertNotNull("the token must be stored and readable after add", entry)
        assertEquals("the stored token must read back exactly", token, entry!!.token)
        store.remove(id) // leave no test data behind
    }
}