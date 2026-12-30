@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.ui

import io.vogsphere.tetnic.wallet.wallet.AppleError
import io.vogsphere.tetnic.wallet.wallet.LoginKey
import io.vogsphere.tetnic.wallet.wallet.unlockBlockReason
import kotlinx.cinterop.*
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreFoundation.*
import platform.LocalAuthentication.*
import platform.Foundation.*
import platform.Security.*
import kotlin.coroutines.resume

/**
 * The phone's unlock for the login key, iOS side (M-2 fault fix, 2026-12-16; iOS port 2026-12-27, Prax).
 * The login key requires user authentication per use; on iOS the prompt is LAContext.evaluatePolicy and the
 * answer travels to the key as kSecUseAuthenticationContext (LoginKey.signWith) — the iOS shape of Android's
 * Signature inside a CryptoObject. A phone with no code is told in plain words what to set up.
 *
 * Same public surface as the Android PhoneUnlock: allowedAuthenticators, blockReason, authenticate,
 * confirm, signWithUnlock, and the two exception types. The Android FragmentActivity is the iOS context
 * (an opaque Any?; the prompt needs no activity on iOS).
 *
 * Reworked on Claude's review card (f6e495c70158, 2026-12-27), points 8 and 11.
 */
class UnlockDeclinedException(message: String) : Exception(message)
class UnlockNotSetupException(message: String) : Exception(message)

object PhoneUnlock {

    /** iOS uses device-owner authentication: Face ID / Touch ID, falling back to the device code. */
    fun allowedAuthenticators(): LAPolicy = LAPolicyDeviceOwnerAuthentication

    /**
     * Plain-language reason the unlock cannot run, or null when it can. Checked before the prompt.
     * Claude's point 8 (2026-12-27): with deviceOwnerAuthentication a phone with a code and no face works, so
     * only LAErrorPasscodeNotSet may tell a person to set something up. The old -7 / -9 branches said "set a
     * code" for a missing face, which is not the phone's problem.
     */
    fun blockReason(context: Any?): String? = unlockBlockReason()

    /** Show the unlock prompt on the LAContext in [context] (a fresh one when none is given). True when the person authenticated. */
    suspend fun authenticate(context: Any?, title: String, subtitle: String): Boolean {
        val la = (context as? LAContext) ?: LAContext()
        return when (evaluate(la, if (subtitle.isNotEmpty()) subtitle else title)) {
            is Yes -> true
            else -> false
        }
    }

    /** The finger or the code before something that cannot be taken back. A phone without any lock is not shut out. */
    suspend fun confirm(context: Any?, title: String, subtitle: String): Boolean {
        if (blockReason(context) != null) return true
        return authenticate(context, title, subtitle)
    }

    /**
     * Unlock with Face ID / code, then sign [bytes] with [loginKey]. Returns the DER signature, base64.
     * Throws [UnlockNotSetupException] when the phone has nothing to unlock with and
     * [UnlockDeclinedException] when the person declined, so callers never submit an unsigned artifact and
     * never show a declined unlock as a keychain failure (review point E). Claude's point 11 (2026-12-27):
     * a phone that refuses is its own fault with its number, kept apart from a person who pressed Cancel.
     *
     * One LAContext for the prompt and the key (Claude's point 2): the same object that answered goes to
     * LoginKey.signAfterUnlock, which hands it to the key as kSecUseAuthenticationContext.
     */
    suspend fun signWithUnlock(context: Any?, loginKey: LoginKey, bytes: ByteArray): String {
        blockReason(context)?.let { throw UnlockNotSetupException(it) }
        val la = loginKey.signatureForUnlock() as LAContext
        when (val outcome = evaluate(la, "Face ID or code to sign")) {
            is Yes -> return loginKey.signAfterUnlock(la, bytes)
            is Declined -> throw UnlockDeclinedException("The unlock was declined — nothing was signed")
            is Refused -> throw IllegalStateException(
                "PhoneUnlock: the phone refused the unlock (${outcome.error}) — nothing was signed",
            )
        }
    }

    // ---- the prompt itself -------------------------------------------------------------------------------

    private sealed class Outcome
    private object Yes : Outcome()
    private object Declined : Outcome()
    private class Refused(val error: AppleError) : Outcome()

    /**
     * Ask the person once with [la]. Claude's point 11 (2026-12-27): when the coroutine goes away the prompt
     * goes away with it — la.invalidate(), the iOS shape of Android's prompt.cancelAuthentication().
     */
    private suspend fun evaluate(la: LAContext, reason: String): Outcome = suspendCancellableCoroutine { cont ->
        la.localizedReason = reason
        la.localizedCancelTitle = "Not now"
        la.touchIDAuthenticationAllowableReuseDuration = 0.0 // each use asks
        la.evaluatePolicy(LAPolicyDeviceOwnerAuthentication, reason) { success, error ->
            if (!cont.isActive) return@evaluatePolicy
            if (success) cont.resume(Yes)
            else {
                val e = AppleError.of(error as NSError?)
                cont.resume(if (e.cancelled) Declined else Refused(e))
            }
        }
        cont.invokeOnCancellation { la.invalidate() }
    }
}
