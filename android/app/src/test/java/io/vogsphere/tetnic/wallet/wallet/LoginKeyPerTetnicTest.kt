package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

/** One sign-in key per pairing (security list 2026-12-25, point 3). */
class LoginKeyPerTetnicTest {
    private fun key(vararg now: String?) = loginKeyFor(now.toList()) { "new" }

    @Test fun aNewTetnicGetsAKeyOfItsOwn() = assertEquals("new", key(null))

    @Test fun connectingAgainKeepsTheKey() = assertEquals("a", key("a", "a"))

    /** A code that names somebody else's address beside its own must not get the key of that address. */
    @Test fun aCodeThatNamesAnotherTetnicsAddressDoesNotGetItsKey() {
        assertEquals("new", key("a", null))
        assertEquals("new", key(null, "a"))
        assertEquals("new", key("a", "b"))
    }

    @Test fun theOldSharedKeyIsLeftBehind() = assertEquals("new", key(SHARED_LOGIN_KEY))
}
