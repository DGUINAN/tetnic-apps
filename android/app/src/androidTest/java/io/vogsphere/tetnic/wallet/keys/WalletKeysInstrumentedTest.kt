package io.vogsphere.tetnic.wallet.keys

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.vogsphere.crypto.pq.oqs.OqsJNI
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M-11 on a real device: both native libraries load from the APK (jniLibs) into one process. A seeded
 * derive is deterministic and refuses bad input; the chain library's keypairs stay random and its
 * signing keeps working alongside. Run on the phone or an emulator - this is the device-side half of
 * the both-orders collision check (the host harness verified both orders on 2026-12-17).
 */
@RunWith(AndroidJUnit4::class)
class WalletKeysInstrumentedTest {

    @Test
    fun seededDeriveIsDeterministic() {
        WalletKeysNative.load()
        val seed = ByteArray(64) { (it * 7).toByte() }
        val a = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed)
        val b = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed)
        assertEquals(897, a[0].size)
        assertEquals(1281, a[1].size)
        assertArrayEquals(a[0], b[0])
        assertArrayEquals(a[1], b[1])
    }

    @Test
    fun refusesBadSeedsAndAlgorithms() {
        WalletKeysNative.load()
        try {
            WalletKeysNative.sigKeypairSeeded("Falcon-512", ByteArray(63))
            fail("a 63-byte seed must be refused")
        } catch (expected: IllegalStateException) {
        }
        try {
            WalletKeysNative.sigKeypairSeeded("Falcon-1024", ByteArray(64))
            fail("Falcon-1024 must be refused by the wallet library")
        } catch (expected: IllegalStateException) {
        }
    }

    @Test
    fun kemSeededDeriveIsDeterministic() {
        WalletKeysNative.load()
        val seed = ByteArray(64) { (it * 7).toByte() }
        val a = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", seed)
        val b = WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", seed)
        assertEquals(1568, a[0].size)
        assertEquals(3168, a[1].size)
        assertArrayEquals(a[0], b[0])
        assertArrayEquals(a[1], b[1])
    }

    @Test
    fun kemRefusesBadSeedsAndAlgorithms() {
        WalletKeysNative.load()
        try {
            WalletKeysNative.kemKeypairSeeded("ML-KEM-1024", ByteArray(63))
            fail("a 63-byte KEM seed must be refused")
        } catch (expected: IllegalStateException) {
        }
        try {
            WalletKeysNative.kemKeypairSeeded("ML-KEM-512", ByteArray(64))
            fail("ML-KEM-512 must be refused by kemKeypairSeeded")
        } catch (expected: IllegalStateException) {
        }
        try {
            WalletKeysNative.sigKeypairSeeded("ML-KEM-1024", ByteArray(64))
            fail("ML-KEM-1024 must be refused by sigKeypairSeeded")
        } catch (expected: IllegalStateException) {
        }
    }

    @Test
    fun coexistsWithTetnicpqc() {
        WalletKeysNative.load()
        OqsJNI.load()

        val seed = ByteArray(64) { (it * 13).toByte() }
        val kp = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed)
        assertEquals(897, kp[0].size)

        val k1 = OqsJNI.sigKeypair("Falcon-512")
        val k2 = OqsJNI.sigKeypair("Falcon-512")
        assertFalse("chain-library keypairs must stay random next to the wallet library",
            k1[0].contentEquals(k2[0]))

        val msg = "TETNIC-WALLET-KEY-VERIFY".toByteArray()
        val sig = OqsJNI.sigSign("Falcon-512", k1[1], msg, null)
        assertTrue(OqsJNI.sigVerify("Falcon-512", k1[0], msg, sig))

        val kp2 = WalletKeysNative.sigKeypairSeeded("Falcon-512", seed)
        assertArrayEquals("seeded derive must stay deterministic next to the chain library", kp[0], kp2[0])
    }
}