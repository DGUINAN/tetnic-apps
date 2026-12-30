package io.vogsphere.tetnic.wallet.ui

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.wallet.LoginKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The phone's unlock for the login key (M-2 fault fix, 2026-12-16; review point A, Claude 2026-12-16).
 * The login key requires user authentication per use, but before this fix no code ever asked for the
 * fingerprint, so every sign threw and admin entry / approval could not work on a phone.
 *
 * The flow: a Signature bound to the Keystore key goes into a CryptoObject; BiometricPrompt asks for
 * the fingerprint (or the device credential, where no biometric is enrolled); after it succeeds the
 * signature is produced on Dispatchers.IO. The prompt itself must run on the UI thread — [signWithUnlock]
 * is a suspend function, so call it from a coroutine on the main dispatcher.
 *
 * Review point A (Claude, 2026-12-16), verified against androidx.biometric 1.1.0:
 *  - BIOMETRIC_WEAK together with a CryptoObject throws "Crypto-based authentication is not supported
 *    for Class 2 (Weak) biometrics", so WEAK is never in the allowed set.
 *  - The library forbids a negative button when device credential is allowed, and REQUIRES one when it
 *    is not ("Negative text must be set and non-empty").
 *  - DEVICE_CREDENTIAL|BIOMETRIC_STRONG is an unsupported combination below API 30.
 * So: API 30+ allows BIOMETRIC_STRONG or DEVICE_CREDENTIAL with no negative button; below API 30 it is
 * BIOMETRIC_STRONG only, with a negative button. The Keystore key must allow the same
 * (LoginKey.generateKey: setUserAuthenticationParameters on API 30+), or the device PIN cannot unlock it.
 * A phone with no screen lock and no finger enrolled is told in plain words what to set up — nobody is
 * locked out without an explanation.
 */
/**
 * Review point E (Claude, 2026-12-16): the declined unlock used to be an IllegalStateException, so
 * BootstrapScreen's catch showed it as "Keychain verification failed, do not bootstrap" — a wrong
 * accusation about the server. It gets a type of its own; callers map it to its own message.
 */
class UnlockDeclinedException(message: String) : Exception(message)

/** The phone has no screen lock and no enrolled finger (or no usable sensor). Carries the plain-words setup instruction. */
class UnlockNotSetupException(message: String) : Exception(message)

object PhoneUnlock {

    /** The authenticators this prompt allows, per API level (see the class doc for why). */
    fun allowedAuthenticators(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        else
            BiometricManager.Authenticators.BIOMETRIC_STRONG

    /**
     * Plain-language reason the unlock cannot run on this phone, or null when it can. Checked BEFORE the
     * prompt so a phone with nothing enrolled is told what to set up instead of getting a bare failure.
     *
     * Review point 3 (Claude, 2026-12-16, reworked — card 1797409976529): the advice must match what can
     * actually unlock the login key on that Android version. Below Android 11 the key is biometric-only
     * (the device credential cannot be bound to a Keystore key there), so a PIN does not help and the
     * message asks for a fingerprint; with no sensor there is nothing to add, so the phone simply cannot
     * be used and Android 11 or a sensor-equipped phone is needed. From Android 11 on the device
     * credential works, but when the sensor is unavailable the prompt is not shown, so "when the prompt
     * appears" is wrong — the fix is to set a PIN as the screen lock, which then works without the sensor.
     */
    fun blockReason(activity: FragmentActivity): String? {
        val below30 = Build.VERSION.SDK_INT < Build.VERSION_CODES.R
        return when (val status = BiometricManager.from(activity).canAuthenticate(allowedAuthenticators())) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                if (below30)
                    "This phone has no fingerprint set up, and on this Android version a PIN or pattern " +
                    "cannot unlock the login key — a fingerprint is required. Open Settings → Security → " +
                    "Fingerprint, add a fingerprint, then try again. Nothing was signed."
                else
                    "This phone has no screen lock and no fingerprint set up. Open Settings → Security → " +
                    "Screen lock, set a PIN, pattern or fingerprint, then try again. Nothing was signed."
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                if (below30)
                    "This phone has no fingerprint sensor, and on this Android version a PIN or pattern " +
                    "cannot unlock the login key. This phone cannot be used for signing in; Android 11 or " +
                    "a phone with a fingerprint sensor is needed. Nothing was signed."
                else
                    "This phone has no fingerprint sensor Android can use to unlock. Set a screen lock " +
                    "(PIN or pattern) in Settings → Security, then try again. Nothing was signed."
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                if (below30)
                    "The fingerprint sensor is unavailable right now, and on this Android version the " +
                    "prompt cannot fall back to a PIN — it is not shown in this case. Try again in a " +
                    "moment, or use a phone with a working fingerprint sensor. Nothing was signed."
                else
                    "The fingerprint sensor is unavailable right now. Set a PIN as screen lock, then it " +
                    "works without the sensor. Nothing was signed."
            else ->
                "Unlock is not available on this phone (status $status). Set up a screen lock in " +
                "Settings → Security, then try again. Nothing was signed."
        }
    }

    /** Show the unlock prompt with [crypto] attached. True when the user authenticated. */
    suspend fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        crypto: BiometricPrompt.CryptoObject,
    ): Boolean = suspendCancellableCoroutine { cont ->
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (cont.isActive) cont.resume(true)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (cont.isActive) cont.resume(false)
            }
            // onAuthenticationFailed: one attempt did not match; the prompt stays up for a retry.
        })
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(allowedAuthenticators())
            .setConfirmationRequired(false)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // Device credential is not allowed below API 30, and the library requires a negative
            // button then (and forbids it when device credential IS allowed — see the class doc).
            builder.setNegativeButtonText("Not now")
        }
        try {
            prompt.authenticate(builder.build(), crypto)
        } catch (e: IllegalArgumentException) {
            // The combination above is supported on every API level this app runs on, so this
            // should not fire; if a device still refuses, report it as a failed unlock, not a crash.
            if (cont.isActive) cont.resume(false)
        }
        cont.invokeOnCancellation { prompt.cancelAuthentication() }
    }

    /**
     * The finger or the PIN before something that cannot be taken back, when another machine holds the key (a payment from a
     * wallet that a tetnic keeps). A phone without any lock is not shut out: its owner chose that.
     */
    suspend fun confirm(activity: FragmentActivity, title: String, subtitle: String): Boolean {
        if (BiometricManager.from(activity).canAuthenticate(allowedAuthenticators()) != BiometricManager.BIOMETRIC_SUCCESS) return true
        return suspendCancellableCoroutine { cont ->
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (cont.isActive) cont.resume(true) }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { if (cont.isActive) cont.resume(false) }
            })
            val info = BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle(subtitle).setAllowedAuthenticators(allowedAuthenticators()).setConfirmationRequired(false)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) info.setNegativeButtonText("Not now")
            prompt.authenticate(info.build())
            cont.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }

    /**
     * Unlock with the fingerprint (or device credential), then sign [bytes] with [loginKey].
     * Returns the DER signature, base64. Throws [UnlockNotSetupException] when the phone has nothing
     * enrolled (the message says what to set up) and [UnlockDeclinedException] when the unlock was
     * declined or failed, so callers never submit an unsigned or half-signed artifact — and never show
     * a declined unlock as a keychain failure (review point E).
     */
    suspend fun signWithUnlock(activity: FragmentActivity, loginKey: LoginKey, bytes: ByteArray): String {
        blockReason(activity)?.let { throw UnlockNotSetupException(it) }
        val sig = withContext(Dispatchers.IO) { loginKey.signatureForUnlock() }
        val ok = authenticate(
            activity,
            "Unlock your login key",
            "Fingerprint or device credential to sign",
            BiometricPrompt.CryptoObject(sig),
        )
        if (!ok) throw UnlockDeclinedException("The unlock was declined or failed — nothing was signed")
        return withContext(Dispatchers.IO) { loginKey.signAfterUnlock(sig, bytes) }
    }
}