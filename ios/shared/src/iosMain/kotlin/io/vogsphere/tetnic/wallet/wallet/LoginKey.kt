@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.wallet

import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.LocalAuthentication.*
import platform.Security.*

/**
 * The phone's ES256 login key, iOS side (plan §3, 2026-12-06; iOS port 2026-12-27, Prax).
 * P-256 in the Secure Enclave, non-exportable, user-auth required per use (Face ID, falling back to the
 * device code), only this device, only while a code is set. One key per paired tetnic. The private key
 * never leaves the phone.
 *
 * Same public surface as the Android LoginKey: exists, forget, loadOrCreate, publicKeyHex,
 * publicKeySpkiB64, sign, signatureForUnlock, signAfterUnlock. The signature is SHA-256 + ECDSA as
 * ASN.1 DER (kSecKeyAlgorithmECDSASignatureMessageX962SHA256), matching Android's SHA256withECDSA. The
 * public key is X.509 SubjectPublicKeyInfo DER, the same bytes Android sends (review point B).
 *
 * Reworked on Claude's review card (f6e495c70158, 2026-12-27), points 1, 2, 6, 7, 8, 9. Each of those shows
 * only on a real phone, so compiling says nothing about them.
 *
 * Three cases stay distinct, with the sentences Android has: a cancelled prompt, no code set on the phone,
 * and a key that is gone.
 */
class LoginKey(private val context: Any?, private val alias: String) {

    private fun tagBytes(): ByteArray = alias.encodeToByteArray()

    private fun tagData(): CFDataRef = tagBytes().usePinned {
        CFDataCreate(kCFAllocatorDefault, it.addressOf(0).reinterpret<UByteVar>(), tagBytes().size.toLong())!!
    }

    /**
     * The key in the keychain, [ctx] being the LAContext that already answered the prompt (null: no prompt yet).
     *
     * Claude's point 1 (2026-12-27): ONLY errSecItemNotFound means "not there". A locked phone answers
     * errSecInteractionNotAllowed, and treating that as "not there" lets loadOrCreate() make a NEW key over an
     * administrator's. Any other answer throws. This is the same rule as point 2b in the Android file: what
     * cannot be read never deletes a key.
     */
    private fun lookup(ctx: Any?): SecKeyRef? = memScoped {
        val ctxRef = if (ctx != null) CFBridgingRetain(ctx) else null
        val pairs = mutableListOf(
            kSecClass to kSecClassKey,
            kSecAttrApplicationTag to tagData(),
            kSecReturnRef to kCFBooleanTrue,
        )
        if (ctxRef != null) pairs.add(kSecUseAuthenticationContext to ctxRef)
        val d = cfArrayOf(*pairs.toTypedArray())
        val out = alloc<CFTypeRefVar>()
        val ok = SecItemCopyMatching(d, out.ptr)
        CFRelease(d)
        if (ctxRef != null) CFBridgingRelease(ctxRef)
        when (ok) {
            errSecSuccess -> out.value as SecKeyRef?
            errSecItemNotFound -> null
            else -> throw IllegalStateException(fault("look up the sign-in key", AppleError.ofStatus(ok)))
        }
    }

    private fun findKey(): SecKeyRef? = lookup(null)

    fun exists(): Boolean = memScoped {
        val d = cfArrayOf(kSecClass to kSecClassKey, kSecAttrApplicationTag to tagData())
        val ok = SecItemCopyMatching(d, null)
        CFRelease(d)
        when (ok) {
            errSecSuccess -> true
            errSecItemNotFound -> false
            else -> throw IllegalStateException(fault("look up the sign-in key", AppleError.ofStatus(ok)))
        }
    }

    /** Drop a key that no tetnic took. */
    fun forget(): Boolean = memScoped {
        val d = cfArrayOf(kSecClass to kSecClassKey, kSecAttrApplicationTag to tagData())
        val ok = SecItemDelete(d)
        CFRelease(d)
        when (ok) {
            errSecSuccess -> true
            errSecItemNotFound -> false
            else -> throw IllegalStateException(fault("delete the sign-in key", AppleError.ofStatus(ok)))
        }
    }

    /**
     * The access control for the sign-in key: private-key use + user presence, this device only, code set.
     * Claude's point 9 (2026-12-27): a phone with no code does NOT show up here — this call succeeds and it is
     * SecKeyCreateRandomKey that fails — so a null here is a fault of ours and says so, never "set a code".
     */
    private fun accessControl(): SecAccessControlRef = memScoped {
        val err = alloc<CFErrorRefVar>()
        val flags = (kSecAccessControlPrivateKeyUsage.toInt() or kSecAccessControlUserPresence.toInt()).toULong()
        SecAccessControlCreateWithFlags(kCFAllocatorDefault, kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly, flags, err.ptr)
            ?: throw IllegalStateException(fault("set the sign-in key's rules", AppleError.of(err.value)))
    }

    /**
     * True only when the phone has no code set (Claude's point 9): asked of canEvaluatePolicy, because the
     * access control is made anyway and the key creation is what fails. A phone with a code and no enrolled
     * face is NOT this case — point 8: "biometry not enrolled" is not "no code".
     */
    private fun noCodeSet(): Boolean {
        val la = LAContext()
        memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (la.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, err.ptr)) return false
            return AppleError.of(err.value).passcodeNotSet
        }
    }

    /** Load the Secure Enclave key, making it if it is not there. Null only when no code is set on the phone. */
    fun loadOrCreate(): SecKeyRef? {
        findKey()?.let { return it }
        if (noCodeSet()) return null
        val ac = accessControl()
        memScoped {
            val err = alloc<CFErrorRefVar>()
            // Claude's point 6 (2026-12-27) and Apple's "Protecting keys with the Secure Enclave": the tag,
            // the permanence and the access control belong in a dictionary of their own under
            // kSecPrivateKeyAttrs, not loose at the top level.
            val priv = cfArrayOf(
                kSecAttrIsPermanent to kCFBooleanTrue,
                kSecAttrApplicationTag to tagData(),
                kSecAttrAccessControl to ac,
            )
            val attrs = cfArrayOf(
                kSecAttrKeyType to kSecAttrKeyTypeECSECPrimeRandom,
                kSecAttrKeySizeInBits to CFNumberCreate(kCFAllocatorDefault, kCFNumberIntType, cValuesOf(256)),
                kSecAttrTokenID to kSecAttrTokenIDSecureEnclave,
                kSecPrivateKeyAttrs to priv,
            )
            val key = SecKeyCreateRandomKey(attrs, err.ptr)
            CFRelease(attrs)
            CFRelease(priv)
            if (key == null) {
                val e = AppleError.of(err.value)
                if (e.passcodeNotSet) return null
                throw IllegalStateException(fault("make the sign-in key", e))
            }
            return key as SecKeyRef
        }
    }

    /** The public key of the sign-in key, or null when there is none. Never makes one (Claude's point 7). */
    fun publicKeyRef(): SecKeyRef? = findKey()?.let { SecKeyCopyPublicKey(it) }

    /** Public key in SPKI DER bytes (hex), matching Android's publicKeyHex(). "" when there is no key. */
    fun publicKeyHex(): String = publicKeySpkiBytes()?.toHex() ?: ""

    /** Public key in SPKI DER bytes, base64, matching Android's publicKeySpkiB64(). "" when there is no key. */
    fun publicKeySpkiB64(): String = publicKeySpkiBytes()?.let { java.util.Base64.getEncoder().encodeToString(it) } ?: ""

    /** The 65-byte X9.62 point wrapped in the fixed P-256 SPKI header -> 91-byte SPKI DER. */
    private fun publicKeySpkiBytes(): ByteArray? {
        val pub = publicKeyRef() ?: return null
        memScoped {
            val err = alloc<CFErrorRefVar>()
            val rep = SecKeyCopyExternalRepresentation(pub, err.ptr) ?: return null
            val point = cfDataToBytes(rep)
            CFRelease(rep)
            if (point.size != 65) return null
            return SPKI_P256_HEADER + point
        }
    }

    /** Sign [bytes] with the ES256 key, asking for Face ID / code. DER, base64. */
    fun sign(bytes: ByteArray): String {
        val la = unlockContext("Sign in to Tetnic")
        loadOrCreate() ?: throw IllegalStateException(NO_CODE)
        return signWith(bytes, la)
    }

    /**
     * The Face ID / code context for the unlock flow (the iOS shape of Android's Signature-in-a-CryptoObject).
     * One LAContext for the prompt AND the key — Claude's point 2 — so the person is asked once, not twice.
     */
    fun signatureForUnlock(): Any? {
        loadOrCreate() ?: throw IllegalStateException(NO_CODE)
        return unlockContext("Sign in to Tetnic")
    }

    /** Sign [bytes] with an unlock context whose user authentication already succeeded. DER, base64. */
    fun signAfterUnlock(sig: Any?, bytes: ByteArray): String = signWith(bytes, sig)

    /**
     * Claude's point 2 (2026-12-27): the LAContext that answered the prompt goes to the KEY, under
     * kSecUseAuthenticationContext, when it is looked up — before this the attrs dictionary was built and never
     * used, so the chip asked a second time. An Objective-C object needs CFBridgingRetain to stand in a CF
     * dictionary ("as CFTypeRef" does not work at run time); it is released after the lookup.
     * Signing never makes a key: signatureForUnlock / sign made it already.
     */
    private fun signWith(bytes: ByteArray, ctx: Any?): String = memScoped {
        val key = lookup(ctx) ?: throw IllegalStateException(KEY_GONE)
        val err = alloc<CFErrorRefVar>()
        val data = bytesToCFData(bytes)
        val sig = SecKeyCreateSignature(key, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, data, err.ptr)
        CFRelease(data)
        if (sig == null) {
            val e = AppleError.of(err.value)
            throw IllegalStateException(if (e.known) classify(e) else fault("sign", e))
        }
        val out = java.util.Base64.getEncoder().encodeToString(cfDataToBytes(sig))
        CFRelease(sig)
        out
    }

    private fun unlockContext(reason: String): LAContext {
        val la = LAContext()
        la.localizedReason = reason
        la.localizedCancelTitle = "Cancel"
        la.touchIDAuthenticationAllowableReuseDuration = 0.0 // used once: each use asks
        return la
    }

    /** The cases stay distinct, with the sentences Android has. Point 8: no biometry is NOT "no code". */
    private fun classify(e: AppleError): String = when {
        e.cancelled -> CANCELLED
        e.passcodeNotSet -> NO_CODE
        e.itemNotFound -> KEY_GONE
        e.missingEntitlement -> APP_FAULT
        e.interactionNotAllowed -> LOCKED
        else -> fault("sign", e)
    }

    private fun fault(what: String, e: AppleError): String = "LoginKey: cannot $what ($e)"

    companion object {
        const val CANCELLED = "Sign-in was cancelled."
        const val NO_CODE = "Set a code on this phone to use the sign-in key."
        const val KEY_GONE = "The sign-in key is gone; pair this phone again."
        const val LOCKED = "Unlock the phone first, then sign in again."
        const val APP_FAULT = "The app is not signed correctly for the Secure Enclave; report this to the app developer."
        // The fixed SPKI header for a P-256 public key: SEQUENCE{ SEQUENCE{ id-ecPublicKey, prime256v1 }, BIT STRING(65) }.
        private val SPKI_P256_HEADER = byteArrayOf(
            0x30.toByte(), 0x59.toByte(), 0x30.toByte(), 0x13.toByte(), 0x06.toByte(), 0x07.toByte(),
            0x2A.toByte(), 0x86.toByte(), 0x48.toByte(), 0xCE.toByte(), 0x3D.toByte(), 0x02.toByte(),
            0x01.toByte(), 0x06.toByte(), 0x08.toByte(), 0x2A.toByte(), 0x86.toByte(), 0x48.toByte(),
            0xCE.toByte(), 0x3D.toByte(), 0x03.toByte(), 0x01.toByte(), 0x07.toByte(), 0x03.toByte(),
            0x42.toByte(), 0x00.toByte(),
        )
    }
}

/** The one key that all pairings shared until app 35. */
const val SHARED_LOGIN_KEY = "tetnic-bootstrap-v1"

/** The key for a pairing with the addresses of one code (same rule as Android). */
fun loginKeyFor(now: List<String?>, fresh: () -> String): String {
    val one = now.distinct().singleOrNull()
    return if (one == null || one == SHARED_LOGIN_KEY) fresh() else one
}
