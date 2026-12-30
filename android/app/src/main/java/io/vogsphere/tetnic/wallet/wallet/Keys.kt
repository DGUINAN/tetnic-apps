package io.vogsphere.tetnic.wallet.wallet

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.vogsphere.collections.ImmutableBytes
import io.vogsphere.crypto.bls.BLSKeyPair
import io.vogsphere.crypto.bls.herumi.MCLCryptoContext
import io.vogsphere.util.CommandEnvironment
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The tetnic crypto context on the phone (client SDK only: tetnic-apis + vog-mcl). The members' canonical curve
 * generators are bundled as resources (app/src/main/resources/curves), so this context never generates its own.
 */
object Crypto {
    val context: MCLCryptoContext by lazy { MCLCryptoContext("tetnic-wallet", null, CommandEnvironment(), false) }
}

/** Key pair <-> bytes, with the SDK's own encoding (BLSKeyPair.writeTo / BLSKeyPair(PoetryReader)). Pure: JVM-testable. */
object KeyMaterial {
    fun create(ctx: MCLCryptoContext = Crypto.context): BLSKeyPair = ctx.createKeyPair()
    fun encode(kp: BLSKeyPair, ctx: MCLCryptoContext = Crypto.context): ByteArray = kp.toBytes(ctx).inputStream.readBytes()
    fun decode(bytes: ByteArray, ctx: MCLCryptoContext = Crypto.context): BLSKeyPair =
        BLSKeyPair(ctx.makeBinaryPoetryReader(ImmutableBytes(bytes)))
}

/**
 * The wallet's private key at rest (APP-R9, replaces vog-wallet's hard-coded password): the encoded key pair is
 * encrypted with AES-256-GCM under a key that lives in the Android Keystore (hardware-backed where the phone has it)
 * and never leaves it. The ciphertext sits in app-private storage. Plaintext key bytes exist only in memory.
 *
 * v1: no user-auth binding on the Keystore key (setUserAuthenticationRequired) so the app can sign without a prompt
 * per call; the unlock UX (biometric / device credential) is a decision for the app's security pass.
 */
class KeyVault(context: Context, private val alias: String = "tetnic-wallet-v1") {
    private val file = File(context.filesDir, "$alias.key.enc")

    fun exists(): Boolean = file.exists()

    /** Load the wallet key pair, creating and storing a new one on first use. */
    fun loadOrCreate(): BLSKeyPair {
        if (file.exists()) return KeyMaterial.decode(decrypt(file.readBytes()))
        val kp = KeyMaterial.create()
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(encrypt(KeyMaterial.encode(kp)))
        check(tmp.renameTo(file)) { "could not store the wallet key" }
        return kp
    }

    private fun aes(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return gen.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, aes()) }
        val iv = c.iv
        return byteArrayOf(iv.size.toByte()) + iv + c.doFinal(plain)
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        val n = blob[0].toInt()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, aes(), GCMParameterSpec(128, blob, 1, n))
        return c.doFinal(blob, 1 + n, blob.size - 1 - n)
    }
}
