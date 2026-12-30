package io.vogsphere.crypto.pq.oqs

import java.lang.*

import io.vogsphere.tetnic.wallet.keys.WalletKeysNative

/**
 * What a wallet on the iPhone needs of Android's library, by the same names: signing with a seed, and verifying (ios/native/walletkeys).
 * The rest is not built for the iPhone; each of those calls says so, and no result is ever made up. A signature without a seed is refused.
 */
object OqsJNI {
    fun load(): Unit = WalletKeysNative.load()
    fun sigSizes(alg: String): IntArray = missing()
    fun sigKeypair(alg: String): Array<ByteArray> = missing()
    fun sigSign(alg: String, sk: ByteArray, msg: ByteArray, seed: ByteArray?): ByteArray =
        WalletKeysNative.sign(alg, sk, msg, seed ?: throw IllegalStateException("A payment is signed with its own seed only."))
    fun sigVerify(alg: String, pk: ByteArray, msg: ByteArray, sig: ByteArray): Boolean = WalletKeysNative.verify(alg, pk, msg, sig)
    fun kemKeypair(alg: String): Array<ByteArray> = missing()
    fun kemEncaps(alg: String, pk: ByteArray): Array<ByteArray> = missing()
    fun kemDecaps(alg: String, sk: ByteArray, ct: ByteArray): ByteArray = missing()
    private fun missing(): Nothing = throw UnsupportedOperationException("This is not in the iPhone app.")
}
