package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyFactory
import java.security.KeyStore
import java.security.Signature
import java.util.Arrays

/**
 * Review point 1 (Claude, 2026-12-16): the login key must demand an unlock on EVERY API level, and the
 * proof has to run on a real device, because only there does AndroidKeyStore enforce the rules. Two
 * measurements:
 *  1. KeyInfo.isUserAuthenticationRequired is true for the generated key.
 *  2. Signing with the key and NO authentication throws UserNotAuthenticatedException.
 * On the pre-fix build (98739a8) the API 30+ branch set setUserAuthenticationParameters but never
 * setUserAuthenticationRequired(true), so the key signed with no unlock and measurement 2 did NOT throw.
 * This test is red on 98739a8 and green after the fix.
 *
 * The migration check (review point 2) also prints what KeyInfo reports for a per-use key, so the
 * timeout value the migration compares against is measured here, not assumed.
 */
@RunWith(AndroidJUnit4::class)
class LoginKeyInstrumentedTest {

    private val alias = "tetnic-loginkey-itest"
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun keyInfo(key: java.security.Key): KeyInfo =
        KeyFactory.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo

    private fun deleteKey() {
        val ks = keyStore()
        if (ks.containsAlias(alias)) ks.deleteEntry(alias)
    }

    @Test
    fun loginKeyRequiresUnlockAndSignWithoutAuthFails() {
        deleteKey()
        val key = LoginKey(ctx, alias).loadOrCreate()

        val info = keyInfo(key)
        // Measurement 1: the key demands user authentication.
        assertTrue("KeyInfo.isUserAuthenticationRequired must be true", info.isUserAuthenticationRequired)
        // Measured, not assumed: what a per-use (timeout 0) key reports, so the migration compares the
        // right value. Printed so the log shows it even when the assertion below is the thing under test.
        val duration = info.userAuthenticationValidityDurationSeconds
        println("LoginKeyInstrumentedTest: isUserAuthenticationRequired=${info.isUserAuthenticationRequired} " +
                "validityDurationSeconds=$duration userAuthenticationType=" +
                runCatching { info.userAuthenticationType }.getOrNull())

        // Measurement 2: signing with NO authentication must fail. This is the red-on-98739a8 check.
        // The Signature comes from the default provider (as the app's LoginKey.signatureForUnlock does);
        // the AndroidKeyStore provider only manages keys, it does not provide the signing algorithm.
        // Measured on the emulator (API 35): the refusal surfaces as a SignatureException whose cause is
        // android.security.KeyStoreException "Key user not authenticated". Some devices/levels throw
        // UserNotAuthenticatedException directly; both mean the key demanded an unlock and got none.
        val sig = Signature.getInstance("SHA256withECDSA")
        try {
            sig.initSign(key)
            sig.update("tetnic login-key instrumented test".toByteArray())
            sig.sign()
            fail("Signing without authentication succeeded — the key does NOT require an unlock (point 1 bug)")
        } catch (e: UserNotAuthenticatedException) {
            println("LoginKeyInstrumentedTest: sign refused with UserNotAuthenticatedException")
        } catch (e: Exception) {
            val cause = e.cause
            val notAuthenticated = e is UserNotAuthenticatedException ||
                cause is UserNotAuthenticatedException ||
                (cause?.message?.contains("not authenticated") == true) ||
                (e.message?.contains("not authenticated") == true)
            if (!notAuthenticated) throw e
            println("LoginKeyInstrumentedTest: sign refused with ${e.javaClass.name}: ${e.message}")
        }
    }

    @Test
    fun loadOrCreateKeepsACurrentKeyAndReplacesAnOldOne() {
        deleteKey()
        val lk = LoginKey(ctx, alias)

        // A key made by this build carries the current rules; loadOrCreate must keep the SAME key.
        // Review point 2c (Claude, 2026-12-16): compare the PUBLIC KEY, not the alias. The alias is the
        // same for a regenerated key too, so an alias comparison cannot go red when the key is wrongly
        // replaced; the public key (SPKI DER) changes when a new key is generated. This assertion is RED
        // when rulesAreCurrent always returns false, because the key would then be replaced every time.
        lk.loadOrCreate()
        val firstPub = publicKeyEncoded()
        lk.loadOrCreate()
        val secondPub = publicKeyEncoded()
        assertArrayEquals("loadOrCreate must keep a key whose rules already match (public key unchanged)",
            firstPub, secondPub)

        // A key made with the OLD rules (no user authentication required) must be replaced. We build one
        // directly with the pre-fix parameters to stand in for an older build's key.
        val gen = java.security.KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        val spec = android.security.keystore.KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setInvalidatedByBiometricEnrollment(false)
            // Deliberately the OLD rule set: parameters without the required flag (the 98739a8 behaviour).
            .apply {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                }
            }
        gen.initialize(spec.build())
        gen.generateKeyPair().private
        val oldPub = publicKeyEncoded()
        // The stand-in old key now sits under the alias with the old rules (no required flag).
        assertFalse("the stand-in old key must NOT require an unlock",
            keyInfo(keyStore().getKey(alias, null) as java.security.PrivateKey).isUserAuthenticationRequired)

        lk.loadOrCreate()
        val replacedPub = publicKeyEncoded()
        assertFalse("loadOrCreate must replace a key whose rules differ (public key changed)",
            Arrays.equals(oldPub, replacedPub))
        assertTrue("the replacement key must require an unlock",
            keyInfo(keyStore().getKey(alias, null) as java.security.PrivateKey).isUserAuthenticationRequired)
    }

    /** The public key of the key under [alias], in SPKI DER (exportable; the private key is not). */
    private fun publicKeyEncoded(): ByteArray =
        (keyStore().getCertificate(alias) as java.security.cert.X509Certificate).publicKey.encoded
}