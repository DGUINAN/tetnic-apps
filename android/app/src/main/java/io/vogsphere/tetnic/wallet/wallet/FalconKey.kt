package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import java.security.Key
import java.security.Signature
import javax.crypto.Cipher
import javax.crypto.SecretKey
import java.util.Base64

/**
 * Falcon-512 key sealed at rest under a Keystore AES-GCM key (Claude's PQ apps task, 2026-12-07).
 *
 * The Falcon secret key is generated on the phone (via PqSigning.kt) and sealed under an AES-GCM key
 * in the Android Keystore. The AES-GCM key is non-exportable and user-auth required. The sealed Falcon
 * secret key is stored in app storage (encrypted). The Falcon public key is stored in plaintext (it is public).
 *
 * Android-only (Keystore). Not JVM-testable.
 */
class FalconKey(private val context: Context, private val alias: String = "tetnic-falcon-512-v1") {

    /** Generate a Falcon-512 keypair and seal the secret key. Returns the public key (raw bytes). */
    fun generateAndSeal(): ByteArray {
        val keypair = io.vogsphere.crypto.pq.oqs.OqsJNI.sigKeypair("Falcon-512")
        val pk = keypair[0]
        val sk = keypair[1]
        val sealed = seal(sk)
        saveSealed(sealed)
        savePublicKey(pk)
        return pk
    }

    /** Load the sealed Falcon secret key from app storage. */
    fun loadSealed(): ByteArray? = loadSealedFromStorage()

    /** Unseal the Falcon secret key. Returns null if not found. */
    fun unseal(sealed: ByteArray): ByteArray? {
        val key = getOrCreateAesGcmKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key)
        return cipher.doFinal(sealed)
    }

    /** Seal the Falcon secret key under the Keystore AES-GCM key. */
    fun seal(secretKey: ByteArray): ByteArray {
        val key = getOrCreateAesGcmKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.doFinal(secretKey)
    }

    /** Get the Falcon public key (raw bytes). Returns null if not found. */
    fun publicKey(): ByteArray? = loadPublicKeyFromStorage()

    /** Sign [bytes] with the Falcon-512 key. Returns the raw signature. */
    fun sign(bytes: ByteArray, seed: ByteArray? = null): ByteArray? {
        val sealed = loadSealed() ?: return null
        val sk = unseal(sealed) ?: return null
        val sig = io.vogsphere.crypto.pq.oqs.OqsJNI.sigSign("Falcon-512", sk, bytes, seed)
        return sig
    }

    private fun getOrCreateAesGcmKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .build()
        gen.`init`(spec)
        return gen.generateKey()
    }

    private fun saveSealed(sealed: ByteArray) {
        context.getSharedPreferences("tetnic-falcon", Context.MODE_PRIVATE)
            .edit().putString("sealed_sk", Base64.getEncoder().encodeToString(sealed)).apply()
    }

    private fun loadSealedFromStorage(): ByteArray? {
        val b64 = context.getSharedPreferences("tetnic-falcon", Context.MODE_PRIVATE)
            .getString("sealed_sk", null) ?: return null
        return Base64.getDecoder().decode(b64)
    }

    private fun savePublicKey(pk: ByteArray) {
        context.getSharedPreferences("tetnic-falcon", Context.MODE_PRIVATE)
            .edit().putString("pk", Base64.getEncoder().encodeToString(pk)).apply()
    }

    private fun loadPublicKeyFromStorage(): ByteArray? {
        val b64 = context.getSharedPreferences("tetnic-falcon", Context.MODE_PRIVATE)
            .getString("pk", null) ?: return null
        return Base64.getDecoder().decode(b64)
    }
}
