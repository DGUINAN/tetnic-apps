package io.vogsphere.tetnic.wallet.keys

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Seals the 32 bytes behind the 24 words with an Android Keystore key that asks for the finger or the PIN at EVERY use.
 * The asking is enforced by the key, not by this code: a cipher from here works only after [BiometricPrompt][androidx.biometric.BiometricPrompt]
 * has unlocked it inside a CryptoObject. The key allows exactly what [io.vogsphere.tetnic.wallet.ui.PhoneUnlock] asks for.
 *
 * A sealed set is the 12 bytes of the IV (made by the Keystore, it refuses one from outside) and the AES-GCM text with its tag.
 * This form and the name of the key are fixed with the first sealed set.
 */
object WalletSecureStore {
    private const val KEY_ALIAS = "TETNIC-WALLET-ENTROPY-v1"
    private const val IV = 12
    private const val TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** A cipher for sealing. A key that Android has made unusable for ever can open nothing any more, so a new one takes its place. */
    fun encryptCipher(): Cipher {
        val c = Cipher.getInstance(TRANSFORMATION)
        try { c.init(Cipher.ENCRYPT_MODE, key() ?: newKey()) }
        catch (e: KeyPermanentlyInvalidatedException) {
            store().deleteEntry(KEY_ALIAS)
            return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, newKey()) }
        }
        return c
    }

    fun sealWith(unlocked: Cipher, entropy: ByteArray): ByteArray {
        require(entropy.size == RecoveryWords.ENTROPY_BYTES) { "there must be ${RecoveryWords.ENTROPY_BYTES} bytes, not ${entropy.size}" }
        return unlocked.iv + unlocked.doFinal(entropy)
    }

    /** A cipher for opening [sealed]. Never makes a key: what was sealed with a lost key stays closed, and the person is told of the words. */
    fun decryptCipher(sealed: ByteArray): Cipher {
        require(sealed.size == IV + RecoveryWords.ENTROPY_BYTES + TAG_BITS / 8) { "a sealed set has another length" }
        val key = key() ?: throw WalletKeyInvalidatedException(null)
        try { return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV)) } }
        catch (e: KeyPermanentlyInvalidatedException) { throw WalletKeyInvalidatedException(e) }
    }

    fun openWith(unlocked: Cipher, sealed: ByteArray): ByteArray =
        try { unlocked.doFinal(sealed, IV, sealed.size - IV) } catch (e: GeneralSecurityException) { throw WalletKeyInvalidatedException(e) }

    private fun store(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey? = store().getKey(KEY_ALIAS, null) as? SecretKey

    private fun newKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            // A new finger must not close the wallet for ever; who can add one knows the PIN, and the PIN opens it anyway.
            .setInvalidatedByBiometricEnrollment(false)
        // From Android 11 on the PIN can unlock a key. Below, the key takes only a finger, at every use (the default).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec.build()) }.generateKey()
    }
}

/** What was sealed on this phone can never be opened again (the screen lock was taken away, or the data came from another phone). */
class WalletKeyInvalidatedException(cause: Throwable?) :
    Exception("This phone cannot open its wallets any more, because its screen lock was changed. Bring them back with the 24 words.", cause)
