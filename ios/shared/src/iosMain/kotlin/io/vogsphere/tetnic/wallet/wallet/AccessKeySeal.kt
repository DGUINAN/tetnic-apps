@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.wallet

import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.Security.*

/**
 * A Secure Enclave key that seals a small secret at rest and does NOT ask the person (iOS 2026-12-27, Prax).
 *
 * The access tokens a running app needs for its Bearer headers are read silently — a Face ID prompt per
 * request is not a usable app — so this key has `privateKeyUsage` only, `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`,
 * and NO user presence. The words behind the 24 words are the opposite case and ask every time; that is
 * keys/WalletSecureStore.
 *
 * Android seals these with an AES-256-GCM Keystore key; iOS has no symmetric key in the keychain, so per
 * Claude we use a P-256 key with ECIES (`kSecKeyAlgorithmECIESEncryptionCofactorVariableIVX963SHA256AESGCM`).
 * The sealed bytes are at rest only and never leave the phone, so they need not match Android's byte form.
 *
 * Claude's review points (card f6e495c70158, 2026-12-27) are the rules here, the same as in LoginKey:
 *  - point 1: only errSecItemNotFound means "not there"; a locked phone must never answer with a new key;
 *  - point 3: sealing takes the PUBLIC key (with the private one SecKeyCreateEncryptedData fails);
 *  - point 4: opening never makes a key — what was sealed with a lost key stays closed;
 *  - point 6: the tag, permanence and access control nest under kSecPrivateKeyAttrs.
 */
class AccessKeySeal(private val alias: String) {

    private fun tagBytes(): ByteArray = alias.encodeToByteArray()

    private fun tagData(): CFDataRef = tagBytes().usePinned {
        CFDataCreate(kCFAllocatorDefault, it.addressOf(0).reinterpret<UByteVar>(), tagBytes().size.toLong())!!
    }

    private val algorithm: SecKeyAlgorithm get() = kSecKeyAlgorithmECIESEncryptionCofactorVariableIVX963SHA256AESGCM!!

    /** The key in the keychain, or null only when it is not there. Any other answer throws (point 1). */
    private fun lookup(): SecKeyRef? = memScoped {
        val out = alloc<CFTypeRefVar>()
        val d = cfArrayOf(kSecClass to kSecClassKey, kSecAttrApplicationTag to tagData(), kSecReturnRef to kCFBooleanTrue)
        val ok = SecItemCopyMatching(d, out.ptr)
        CFRelease(d)
        when (ok) {
            errSecSuccess -> out.value as SecKeyRef?
            errSecItemNotFound -> null
            else -> throw IllegalStateException("AccessKeySeal($alias): cannot look up the key (${AppleError.ofStatus(ok)})")
        }
    }

    private fun makeKey(): SecKeyRef = memScoped {
        val acErr = alloc<CFErrorRefVar>()
        val ac = SecAccessControlCreateWithFlags(
            kCFAllocatorDefault, kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
            kSecAccessControlPrivateKeyUsage.toULong(), acErr.ptr,
        ) ?: throw IllegalStateException("AccessKeySeal($alias): cannot set the key's rules (${AppleError.of(acErr.value)})")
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
        (k as SecKeyRef?) ?: throw IllegalStateException("AccessKeySeal($alias): cannot make the key (${AppleError.of(err.value)})")
    }

    /** Seal [plain]. Makes the key on first use. No prompt: sealing uses the public key (point 3). */
    fun seal(plain: ByteArray): ByteArray {
        val priv = lookup() ?: makeKey()
        val pub = SecKeyCopyPublicKey(priv) ?: throw IllegalStateException("AccessKeySeal($alias): the chip gave no public key")
        return memScoped {
            val err = alloc<CFErrorRefVar>()
            val data = bytesToCFData(plain)
            val out = SecKeyCreateEncryptedData(pub, algorithm, data, err.ptr)
            CFRelease(data)
            CFRelease(pub)
            if (out == null) throw IllegalStateException("AccessKeySeal($alias): cannot seal (${AppleError.of(err.value)})")
            val res = cfDataToBytes(out)
            CFRelease(out)
            res
        }
    }

    /** Open [sealed]. Null when the key is gone — never makes one (point 4). */
    fun open(sealed: ByteArray): ByteArray? {
        val priv = lookup() ?: return null
        return memScoped {
            val err = alloc<CFErrorRefVar>()
            val data = bytesToCFData(sealed)
            val out = SecKeyCreateDecryptedData(priv, algorithm, data, err.ptr)
            CFRelease(data)
            if (out == null) {
                val e = AppleError.of(err.value)
                if (e.itemNotFound) return null
                throw IllegalStateException("AccessKeySeal($alias): cannot open ($e)")
            }
            val res = cfDataToBytes(out)
            CFRelease(out)
            res
        }
    }

    /** The sealed envelope for [plain] bytes: the plain length plus the 65-byte point and the 16-byte tag. */
    fun sealedLength(plain: Int): Int = plain + 65 + 16
}
