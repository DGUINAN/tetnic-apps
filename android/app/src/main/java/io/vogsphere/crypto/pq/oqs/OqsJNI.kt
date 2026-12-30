package io.vogsphere.crypto.pq.oqs

/**
 * JNI entry points into libtetnicpqc.so (liboqs linked statically). See native/tetnicpqc_jni.c in the tetnic.
 * Algorithms are liboqs method names ("Falcon-512", "Falcon-1024", "ML-KEM-1024").
 *
 * This is a Kotlin re-declaration of the Java OqsJNI class in vog-pqc, for the Android app.
 * The JNI function names match the C library's expected names.
 */
object OqsJNI {
    private var loaded = false

    /** Loads the library once and installs the deterministic-capable randombytes hook. */
    fun load() {
        if (!loaded) {
            System.loadLibrary("tetnicpqc")
            init()
            loaded = true
        }
    }

    private external fun init(): String

    /** {public key length, secret key length, maximum signature length} */
    external fun sigSizes(alg: String): IntArray

    /** {public key, secret key} */
    external fun sigKeypair(alg: String): Array<ByteArray>

    /** seed == null: randomized; otherwise all signing randomness = SHAKE256(seed). */
    external fun sigSign(alg: String, sk: ByteArray, msg: ByteArray, seed: ByteArray?): ByteArray

    external fun sigVerify(alg: String, pk: ByteArray, msg: ByteArray, sig: ByteArray): Boolean

    /** {public key, secret key} */
    external fun kemKeypair(alg: String): Array<ByteArray>

    /** {ciphertext, shared secret} */
    external fun kemEncaps(alg: String, pk: ByteArray): Array<ByteArray>

    external fun kemDecaps(alg: String, sk: ByteArray, ct: ByteArray): ByteArray
}
