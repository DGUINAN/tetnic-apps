@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.wallet

import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.LocalAuthentication.*
import platform.Security.*

/**
 * One Apple error, read as BOTH its domain and its code (Claude, card f6e495c70158, 2026-12-27: "Look at the
 * domain and the code together, because the two lists overlap"). The LAError list and the OSStatus list both
 * contain -2, -5, -7, -8, -9 and -128 with quite different meanings, so a bare number is never enough.
 *
 * The names are Apple's, the numbers are Apple's, and nothing here guesses at a meaning: an unknown code keeps
 * its own number in the text we log and never the secret (Claude's rule).
 */
class AppleError(val code: Int, val domain: String) {

    /** From LocalAuthentication — the person, the face, the code. */
    val isLocalAuthentication: Boolean get() = domain == LA_DOMAIN

    /** From the keychain / Security.framework — the chip and the stored item. */
    val isSecurity: Boolean get() = domain == SEC_DOMAIN || domain.isEmpty()

    // ---- the LocalAuthentication cases, by NAME (Claude's list, card dac929eaf6d0) ----------------------
    /** LAErrorUserCancel (-2): the person pressed Cancel. */
    val userCancelled: Boolean get() = isLocalAuthentication && code == LAErrorUserCancel.toInt()
    /** LAErrorPasscodeNotSet (-5): no code on the phone. The only case that tells a person to set one up. */
    val passcodeNotSet: Boolean get() = isLocalAuthentication && code == LAErrorPasscodeNotSet.toInt()
    /** LAErrorBiometryNotAvailable (-6): no sensor. Not an obstacle with a code allowed. */
    val biometryNotAvailable: Boolean get() = isLocalAuthentication && code == LAErrorBiometryNotAvailable.toInt()
    /** LAErrorBiometryNotEnrolled (-7): no face or finger enrolled. Not an obstacle with a code allowed. */
    val biometryNotEnrolled: Boolean get() = isLocalAuthentication && code == LAErrorBiometryNotEnrolled.toInt()
    /** LAErrorBiometryLockout (-8): too many failed looks; the code clears it. */
    val biometryLockout: Boolean get() = isLocalAuthentication && code == LAErrorBiometryLockout.toInt()
    /** LAErrorAppCancel (-9): WE cancelled it — a fault of the app, never the person's doing. */
    val appCancelled: Boolean get() = isLocalAuthentication && code == LAErrorAppCancel.toInt()

    // ---- the Security / keychain cases, by NAME --------------------------------------------------------
    /** errSecUserCanceled (-128): cancelled, as seen by the chip. */
    val secUserCanceled: Boolean get() = code == errSecUserCanceled.toInt()
    /** errSecItemNotFound (-25300): the only answer that means "the key is not there". */
    val itemNotFound: Boolean get() = code == errSecItemNotFound.toInt()
    /** errSecInteractionNotAllowed (-25308): the phone is locked. NOT an empty keychain (Claude's point 1). */
    val interactionNotAllowed: Boolean get() = code == errSecInteractionNotAllowed.toInt()
    /** errSecMissingEntitlement (-34018): our signing is wrong, not the phone's setup (Claude's rule). */
    val missingEntitlement: Boolean get() = code == errSecMissingEntitlement.toInt()
    /** errSecAuthFailed (-25293): the answer did not match. */
    val authFailed: Boolean get() = code == errSecAuthFailed.toInt()

    /** True when this code has a sentence of its own below, so the caller knows it is not guessing. */
    val known: Boolean
        get() = userCancelled || secUserCanceled || appCancelled || passcodeNotSet || itemNotFound ||
            interactionNotAllowed || missingEntitlement

    /** Cancelled by the person, by either list. */
    val cancelled: Boolean get() = userCancelled || secUserCanceled

    override fun toString(): String = "code $code, domain ${if (domain.isEmpty()) "none" else domain}"

    companion object {
        const val LA_DOMAIN = "com.apple.LocalAuthentication"
        const val SEC_DOMAIN = "NSOSStatusErrorDomain"

        /** A CFError from Security.framework / LocalAuthentication. */
        fun of(err: CFErrorRef?): AppleError {
            if (err == null) return AppleError(0, "")
            val code = CFErrorGetCode(err).toInt()
            val domain = CFStringGetCStringPtr(CFErrorGetDomain(err) as CFStringRef?, kCFStringEncodingUTF8)?.toKString() ?: ""
            return AppleError(code, domain)
        }

        /** An NSError from LAContext.evaluatePolicy / canEvaluatePolicy. */
        fun of(e: NSError?): AppleError = if (e == null) AppleError(0, "") else AppleError(e.code.toInt(), e.domain ?: "")

        /** An OSStatus straight from a SecItem call. */
        fun ofStatus(status: Int): AppleError = AppleError(status, SEC_DOMAIN)
    }
}

/**
 * Can this phone ask the person at all, and if not, why — as the plain sentence Android's blockReason gives.
 * One place, used by PhoneUnlock and by the keys, so the two never tell the person different things.
 */
fun unlockBlockReason(): String? {
    val la = LAContext()
    memScoped {
        val err = alloc<ObjCObjectVar<NSError?>>()
        if (la.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, err.ptr)) return null
        val e = AppleError.of(err.value)
        return when {
            e.passcodeNotSet ->
                "This phone has no code set. Open Settings → Passcode and set one, then try again. Nothing was signed."
            e.biometryLockout ->
                "Face ID is locked after several failed looks. Enter your phone code, then try again. Nothing was signed."
            e.biometryNotAvailable || e.biometryNotEnrolled ->
                null // a phone with a code and no face works: deviceOwnerAuthentication falls back to the code.
            else ->
                "Unlock is not available on this phone (${e}). Set up a screen code in Settings → Passcode, then try again. Nothing was signed."
        }
    }
}
