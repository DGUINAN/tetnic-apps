package io.vogsphere.tetnic.wallet.keys

import java.lang.*

/** The C library behind this is not built for the iPhone yet. Until then each call says so; no result is ever made up. */
object WalletKeysNative {
    fun load(): Unit = missing()
    fun sigKeypairSeeded(alg: String, seed: ByteArray): Array<ByteArray> = missing()
    fun kemKeypairSeeded(alg: String, seed: ByteArray): Array<ByteArray> = missing()
    fun sign(alg: String, sk: ByteArray, msg: ByteArray, seed: ByteArray): ByteArray = missing()
    fun verify(alg: String, pk: ByteArray, msg: ByteArray, sig: ByteArray): Boolean = missing()
    private fun missing(): Nothing = throw UnsupportedOperationException("Wallets that live on the phone are not in this version yet.")
}
