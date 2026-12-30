@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.keys

import io.vogsphere.tetnic.wallet.ui.UnlockDeclinedException
import io.vogsphere.tetnic.wallet.wallet.AppleError
import io.vogsphere.tetnic.wallet.wallet.bytesToCFData
import io.vogsphere.tetnic.wallet.wallet.cfArrayOf
import io.vogsphere.tetnic.wallet.wallet.cfDataToBytes
import io.vogsphere.tetnic.wallet.wallet.to
import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.Security.*

/**
 * Seals the 32 bytes behind the 24 words with a Secure Enclave key that asks for Face ID / the code at
 * EVERY use (iOS port 2026-12-27, Prax). The asking is enforced by the key (.userPresence), not by this code.
 *
 * Android seals with an AES-GCM Keystore key (IV + GCM text + tag). iOS has no symmetric key in the
 * keychain, so per Claude we use a P-256 Secure Enclave key with ECIES:
 * `SecKeyCreateEncryptedData(..., kSecKeyAlgorithmECIESEncryptionCofactorVariableIVX963SHA256AESGCM, ...)`
 * — AES-GCM inside, and no secret key ever lies outside the chip. The sealed bytes are at rest only and
 * never leave the phone, so they need not match Android's byte form (Claude, 2026-12-27).
 *
 * Same public surface as the Android WalletSecureStore: seal / open, and WalletKeyInvalidatedException.
 * Android hands a Cipher to BiometricPrompt (encryptCipher / sealWith / decryptCipher / openWith); on iOS the
 * chip asks for itself when the private key is used, so there is no Cipher to pass around.
 *
 * Reworked on Claude's review card (f6e495c70158, 2026-12-27), points 3, 4, 5, 6, 10.
 */
object WalletSecureStore {
    private const val KEY_TAG = "TETNIC-WALLET-ENTROPY-v1"
    private const val EPHEMERAL_POINT = 65
    private const val TAG_BYTES = 16

    /**
     * The sealed length: the ECIES envelope is the 65-byte ephemeral point and the 16-byte GCM tag ON TOP of
     * the plain text, so 113 bytes for 32 (Claude's point 10, 2026-12-27 — the "+ 100, the chip's" guess is
     * gone). Android uses the exact length in decryptCipher as the check before it touches the key
     * (IV 12 + 32 + tag 16 = 60); this is the same check for the iOS envelope. KeysSelfTest compares it with a
     * real sealed text on the phone.
     */
    fun sealedLength(plain: Int): Int = plain + EPHEMERAL_POINT + TAG_BYTES

    private fun algorithm(): SecKeyAlgorithm = kSecKeyAlgorithmECIESEncryptionCofactorVariableIVX963SHA256AESGCM!!

    private fun tagData(): CFDataRef = KEY_TAG.encodeToByteArray().usePinned {
        CFDataCreate(kCFAllocatorDefault, it.addressOf(0).reinterpret<UByteVar>(), KEY_TAG.encodeToByteArray().size.toLong())!!
    }

    /**
     * The key in the keychain, or null when it is not there. Claude's point 1, same rule as LoginKey: only
     * errSecItemNotFound means "not there"; a locked phone (errSecInteractionNotAllowed) throws, it must never
     * be read as an empty keychain and answered with a new key.
     */
    private fun lookup(): SecKeyRef? = memScoped {
        val out = alloc<CFTypeRefVar>()
        val d = cfArrayOf(kSecClass to kSecClassKey, kSecAttrApplicationTag to tagData(), kSecReturnRef to kCFBooleanTrue)
        val ok = SecItemCopyMatching(d, out.ptr)
        CFRelease(d)
        when (ok) {
            errSecSuccess -> out.value as SecKeyRef?
            errSecItemNotFound -> null
            else -> throw IllegalStateException("WalletSecureStore: cannot look up the wallet key (${AppleError.ofStatus(ok)})")
        }
    }

    /** Make the sealing key. Claude's point 6: the tag, permanence and access control go under kSecPrivateKeyAttrs. */
    private fun makeKey(): SecKeyRef = memScoped {
        val acErr = alloc<CFErrorRefVar>()
        val flags = (kSecAccessControlPrivateKeyUsage.toInt() or kSecAccessControlUserPresence.toInt()).toULong()
        val ac = SecAccessControlCreateWithFlags(kCFAllocatorDefault, kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly, flags, acErr.ptr)
            ?: throw IllegalStateException("WalletSecureStore: cannot set the wallet key's rules (${AppleError.of(acErr.value)})")
        val err = alloc<CFErrorRefVar>()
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
        val k = SecKeyCreateRandomKey(attrs, err.ptr)
        CFRelease(attrs)
        CFRelease(priv)
        (k as SecKeyRef?) ?: throw IllegalStateException("WalletSecureStore: cannot make the wallet key (${AppleError.of(err.value)})")
    }

    /**
     * Seal the 32 entropy bytes.
     *
     * Claude's point 3 (2026-12-27): SecKeyCreateEncryptedData wants the PUBLIC key — with the private one it
     * fails — and sealing with a public key does NOT ask the person. Android asks when wallets are made (the
     * Cipher rides in a CryptoObject), so the caller shows the prompt first: see keys/WalletStore's finish and
     * restore, which call PhoneUnlock.confirm before sealing.
     */
    fun seal(entropy: ByteArray): ByteArray {
        require(entropy.size == RecoveryWords.ENTROPY_BYTES) { "there must be ${RecoveryWords.ENTROPY_BYTES} bytes, not ${entropy.size}" }
        val priv = lookup() ?: makeKey()
        val pub = SecKeyCopyPublicKey(priv) ?: throw IllegalStateException("WalletSecureStore: the chip gave no public key")
        return memScoped {
            val err = alloc<CFErrorRefVar>()
            val data = bytesToCFData(entropy)
            val out = SecKeyCreateEncryptedData(pub, algorithm(), data, err.ptr)
            CFRelease(data)
            CFRelease(pub)
            if (out == null) throw IllegalStateException("WalletSecureStore: cannot seal (${AppleError.of(err.value)})")
            val res = cfDataToBytes(out)
            CFRelease(out)
            res
        }
    }

    /**
     * Open [sealed] back to the 32 entropy bytes. The chip asks for Face ID / code by itself, because the
     * private key has user presence. Claude's point 4 (2026-12-27): NEVER makes a key — what was sealed with a
     * lost key stays closed, as on Android.
     *
     * Claude's point 5: a person who pressed Cancel is not a phone that lost its key. Cancelled ->
     * UnlockDeclinedException; not found -> the invalidated one; everything else is its own fault with the
     * number, never "cannot open any more".
     */
    fun open(sealed: ByteArray): ByteArray {
        require(sealed.size == sealedLength(RecoveryWords.ENTROPY_BYTES)) { "a sealed set has another length" }
        val priv = lookup() ?: throw WalletKeyInvalidatedException(null)
        return memScoped {
            val err = alloc<CFErrorRefVar>()
            val data = bytesToCFData(sealed)
            val out = SecKeyCreateDecryptedData(priv, algorithm(), data, err.ptr)
            CFRelease(data)
            if (out == null) {
                val e = AppleError.of(err.value)
                when {
                    e.cancelled -> throw UnlockDeclinedException("The unlock was declined — nothing was opened")
                    e.itemNotFound -> throw WalletKeyInvalidatedException(null)
                    else -> throw IllegalStateException("WalletSecureStore: cannot open (${e})")
                }
            }
            val res = cfDataToBytes(out)
            CFRelease(out)
            res
        }
    }
}

/** What was sealed on this phone can never be opened again (the screen lock was changed, or the data came from another phone). */
class WalletKeyInvalidatedException(cause: Throwable?) :
    Exception("This phone cannot open its wallets any more, because its screen lock was changed. Bring them back with the 24 words.", cause)
