package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The phone_token store (Claude, 2026-12-16): a token claimed from an admin QR is stored encrypted
 * with a Keystore key, per tetnic address, and read back — on a real device, because only there does
 * AndroidKeyStore enforce the rules. Test addresses only, cleaned up afterwards so the app's own
 * store is left as it was.
 */
@RunWith(AndroidJUnit4::class)
class PhoneTokenStoreInstrumentedTest {

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = PhoneTokenStore(ctx)

    @Test
    fun tokenRoundTripsPerAddressAndIsEncryptedAtRest() {
        val a = "http://10.0.2.2:45001"
        val b = "http://10.0.2.2:45002/"
        try {
            store.store(a, "token-for-45001")
            store.store(b, "token-for-45002")
            assertEquals("token-for-45001", store.get(a))
            // The lookup key is normalised the same way the bootstrap stores it: a trailing slash and
            // surrounding space agree with the stored key.
            assertEquals("token-for-45002", store.get("http://10.0.2.2:45002"))
            assertNull(store.get("http://10.0.2.2:45003"))
            // At rest the token is ciphertext, never clear: the raw preferences hold no piece of it.
            val raw = ctx.getSharedPreferences("phone_tokens", Context.MODE_PRIVATE).getString("tokens", "") ?: ""
            assertFalse("the token must not be stored in clear", raw.contains("token-for-45001"))
            assertFalse("the token must not be stored in clear", raw.contains("token-for-45002"))
        } finally {
            store.remove(a)
            store.remove(b)
        }
    }
}
