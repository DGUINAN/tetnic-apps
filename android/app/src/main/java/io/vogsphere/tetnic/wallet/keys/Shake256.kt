package io.vogsphere.tetnic.wallet.keys

/**
 * SHAKE256 (a SHA-3 extended-length XOF) over a hand-written Keccak-f[1600] permutation.
 *
 * Why it is here: the phone's wallet seed is SHAKE256 over a fixed domain string, the recovery entropy and the
 * wallet number (Claude, M-11 answer card 0d7d4a37e842, 2026-12-17). There is no SHA3/SHAKE in the JVM app's
 * dependencies and none in the bundled tetnic-apis/vog-mcl jars, so the sponge is written here and pinned against
 * reference vectors in Shake256Test (Python hashlib.shake_256 is the ground truth).
 *
 * The permutation is a direct port of Markku-Juhani O. Saarinen's tiny_sha3 sha3.c (the round constants, the rho
 * rotation offsets and the pi lane permutation are that file's keccakf_rndc / keccakf_rotc / keccakf_piln tables),
 * which itself matches FIPS 202. Only the SHAKE path is needed (domain0 = 0x1F), never the fixed-length SHA3 path.
 *
 * State: 25 little-endian 64-bit lanes; bytes are absorbed little-endian, lane index = (byteOffset / 8), byte-in-lane
 * = byteOffset % 8. This is the standard Keccak byte order, so no endian conversion is required on little-endian
 * targets and the Kotlin Long arithmetic is endian-free.
 */
object KeccakF1600 {

    private const val ROUNDS = 24

    // FIPS 202 round constants (tiny_sha3 keccakf_rndc). Written as signed Long literals: the bit pattern is what
    // matters for xor/rot/invert, and Kotlin has no unsigned Long literal that longArrayOf accepts directly.
    private val RC = longArrayOf(
        1L, 32898L, -0x7fffffffffff7f76L, -0x7fffffff7fff8000L,
        32907L, 2147483649L, -0x7fffffff7fff7f7fL, -0x7fffffffffff7ff7L,
        138L, 136L, 2147516425L, 2147483658L,
        2147516555L, -0x7fffffffffffff75L, -0x7fffffffffff7f77L, -0x7fffffffffff7ffdL,
        -0x7fffffffffff7ffeL, -0x7fffffffffffff80L, 32778L, -0x7fffffff7ffffff6L,
        -0x7fffffff7fff7f7fL, -0x7fffffffffff7f80L, 2147483649L, -0x7fffffff7fff7ff8L,
    )

    // rho rotation offsets, indexed by pi order (tiny_sha3 keccakf_rotc).
    private val ROT = intArrayOf(
        1, 3, 6, 10, 15, 21, 28, 36, 45, 55, 2, 14, 27, 41, 56, 8, 25, 43, 62, 18, 39, 61, 20, 44,
    )

    // pi lane permutation (tiny_sha3 keccakf_piln).
    private val PI = intArrayOf(
        10, 7, 11, 17, 18, 3, 5, 16, 8, 21, 24, 4, 15, 23, 19, 13, 12, 2, 20, 14, 22, 9, 6, 1,
    )

    private fun rotl(x: Long, n: Int): Long = (x shl n) or (x ushr (64 - n))

    /** In-place Keccak-f[1600] on 25 lanes. */
    fun permute(st: LongArray) {
        val bc = LongArray(5)
        for (round in 0 until ROUNDS) {
            // theta
            for (i in 0 until 5) bc[i] = st[i] xor st[i + 5] xor st[i + 10] xor st[i + 15] xor st[i + 20]
            for (i in 0 until 5) {
                val t = bc[(i + 4) % 5] xor rotl(bc[(i + 1) % 5], 1)
                for (j in 0 until 25 step 5) st[j + i] = st[j + i] xor t
            }
            // rho + pi
            var t = st[1]
            for (i in 0 until 24) {
                val j = PI[i]
                val tmp = st[j]
                st[j] = rotl(t, ROT[i])
                t = tmp
            }
            // chi
            for (j in 0 until 25 step 5) {
                for (i in 0 until 5) bc[i] = st[j + i]
                for (i in 0 until 5) st[j + i] = st[j + i] xor (bc[(i + 1) % 5].inv() and bc[(i + 2) % 5])
            }
            // iota
            st[0] = st[0] xor RC[round]
        }
    }
}

/**
 * One SHAKE256 instance. Absorb any number of bytes, then squeeze an arbitrarily long output. Rate = 136 bytes
 * (1088 bits), capacity = 512 bits, domain separator 0x1F (SHAKE, not SHA3-256's 0x06).
 *
 * Not thread-safe and not reusable after squeezing beyond the rate without re-absorbing; create one per derivation.
 */
class Shake256 {
    private val st = LongArray(25)
    private val rate = 136 // bytes
    private var pt = 0 // bytes currently held in the state, below rate

    fun update(data: ByteArray) {
        var i = 0
        while (i < data.size) {
            val lane = pt shr 3
            val inLane = pt and 7
            st[lane] = st[lane] xor (0xFFL and data[i].toLong() shl (inLane * 8))
            pt++
            if (pt == rate) {
                KeccakF1600.permute(st)
                pt = 0
            }
            i++
        }
    }

    /** Finalise the absorb (SHAKE domain 0x1F) and squeeze [outSize] bytes into a fresh array. */
    fun dofinal(outSize: Int): ByteArray {
        require(outSize >= 0) { "outSize must be >= 0" }
        val lane = pt shr 3
        val inLane = pt and 7
        st[lane] = st[lane] xor (0x1FL shl (inLane * 8))
        st[(rate - 1) shr 3] = st[(rate - 1) shr 3] xor (0x80L shl (((rate - 1) and 7) * 8))
        KeccakF1600.permute(st)
        pt = 0
        val out = ByteArray(outSize)
        var i = 0
        while (i < outSize) {
            if (pt == rate) {
                KeccakF1600.permute(st)
                pt = 0
            }
            val lane = pt shr 3
            val inLane = pt and 7
            out[i] = ((st[lane] ushr (inLane * 8)) and 0xFF).toByte()
            pt++
            i++
        }
        return out
    }

    companion object {
        /** One-shot SHAKE256: absorb [data], squeeze [outSize] bytes. */
        fun hash(data: ByteArray, outSize: Int): ByteArray {
            val s = Shake256()
            s.update(data)
            return s.dofinal(outSize)
        }
    }
}