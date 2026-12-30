package io.vogsphere.tetnic.wallet.wallet

import android.os.Build
import android.security.keystore.KeyProperties
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review point 2c (Claude, 2026-12-16): the login-key rule decision is a pure function of
 * (required, seconds, type, apiLevel), so it is unit-tested here without a device. The constants are
 * inlined compile-time ints, so this runs on the JVM with no AndroidKeyStore.
 *
 * The measured facts it encodes (emulator-5554, API 35, and Claude's below-11 measurement):
 *  - a per-use key on API 30+ (setUserAuthenticationParameters(0, …)) reports seconds = 0;
 *  - a per-use key below API 30 (setUserAuthenticationRequired(true) alone) reports seconds = -1;
 *  - the old check was != 0, true for -1, so every loadOrCreate below Android 11 deleted the key.
 *    The fix tests > 0, so 0 and -1 both count as per-use.
 */
class LoginKeyRulesTest {

    private val wantType = KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL

    /** Claude's explicit case: API 28, a per-use key reports -1 — it must count as current. */
    @Test
    fun api28PerUseKeyWithMinusOneIsCurrent() {
        assertTrue(
            "below Android 11 a per-use key reports -1 and must be kept",
            rulesAreCurrent(required = true, seconds = -1, type = 0, apiLevel = 28),
        )
    }

    /** API 35 (Android 15): a per-use key reports 0 and the matched auth type — current. */
    @Test
    fun api35PerUseKeyWithZeroIsCurrent() {
        assertTrue(
            "a per-use key on API 30+ reports 0 and must be kept",
            rulesAreCurrent(required = true, seconds = 0, type = wantType, apiLevel = 35),
        )
    }

    /** Only a value ABOVE 0 means "not per use" — a positive timeout is not the current rule. */
    @Test
    fun positiveValidityIsNotPerUse() {
        assertFalse(
            "a positive validity duration means the key is not per-use",
            rulesAreCurrent(required = true, seconds = 30, type = wantType, apiLevel = 35),
        )
    }

    /** The key must demand an unlock (point 1); without it the rules are not current. */
    @Test
    fun keyWithoutUserAuthIsRequiredIsNotCurrent() {
        assertFalse(
            "a key that does not require an unlock is not current",
            rulesAreCurrent(required = false, seconds = 0, type = wantType, apiLevel = 35),
        )
    }

    /** On API 30+ the auth type must be exactly BIOMETRIC_STRONG|DEVICE_CREDENTIAL. */
    @Test
    fun wrongAuthTypeOnApi30IsNotCurrent() {
        assertFalse(
            "a key allowing only BIOMETRIC_STRONG (no device credential) differs on API 30+",
            rulesAreCurrent(required = true, seconds = 0, type = KeyProperties.AUTH_BIOMETRIC_STRONG, apiLevel = 35),
        )
    }

    /** Below API 30 the device credential cannot be bound, so the type is not compared there. */
    @Test
    fun authTypeIsNotCheckedBelowApi30() {
        assertTrue(
            "below API 30 the type is not part of the decision; a per-use key is kept",
            rulesAreCurrent(required = true, seconds = -1, type = 0, apiLevel = Build.VERSION_CODES.P - 1),
        )
    }
}