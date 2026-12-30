@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.keys

import io.vogsphere.tetnic.wallet.wallet.AppleError
import io.vogsphere.tetnic.wallet.wallet.LoginKey
import io.vogsphere.tetnic.wallet.wallet.bytesToCFData
import io.vogsphere.tetnic.wallet.wallet.cfDataToBytes
import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.Security.*

/**
 * The iPhone keys checked on a real device, for Claude to run in Xcode on the Mac and later on a phone
 * (card f6e495c70158, 2026-12-27: "Please write a small self-test function (make key, public key 91 bytes,
 * sign, verify with SecKeyVerifySignature, seal, open, compare, forget)").
 *
 * It works on a key of its own under [SELF_TEST_ALIAS], so it never touches a paired tetnic's login key, and
 * it forgets that key at the end. The sign and the open each ask for Face ID / the code — that is the point of
 * them. The simulator emulates the Secure Enclave and has no real face check, so the simulator proves the
 * calls run; only a phone proves the chip says yes to a face.
 *
 * Call from Swift as `SharedKt.keysSelfTest()` and show the text. One line per check, "ok" or "FAIL".
 */
fun keysSelfTest(): String {
    val out = ArrayList<String>()
    fun check(name: String, ok: Boolean, seen: String = "") {
        out.add(if (ok) "ok    $name" else "FAIL  $name — ${if (seen.isEmpty()) "no detail" else seen}")
    }

    val login = LoginKey(null, SELF_TEST_ALIAS)
    val message = "tetnic keys self test ${SELF_TEST_ALIAS}".encodeToByteArray()

    // 1. a clean start, and a public key of nothing is "" — it must not make a key (Claude's point 7).
    runCatching { login.forget() }
    check("no key at the start", runCatching { !login.exists() }.getOrDefault(false))
    check("public key of nothing is empty", runCatching { login.publicKeySpkiB64() }.getOrDefault("x") == "")
    check("still no key after asking for the public key", runCatching { !login.exists() }.getOrDefault(false))

    // 2. make the key, and read its public key: 26-byte P-256 SPKI header + the 65-byte point = 91 bytes.
    val made = runCatching { login.loadOrCreate() != null }
    check("the key is made", made.getOrDefault(false), made.exceptionOrNull()?.toString() ?: "")
    check("the key is there", runCatching { login.exists() }.getOrDefault(false))

    val spki = runCatching { java.util.Base64.getDecoder().decode(login.publicKeySpkiB64()) }
    check("public key is 91 bytes", (spki.getOrNull()?.size ?: -1) == 91, "got ${spki.getOrNull()?.size}")

    // 3. sign (the chip asks), then verify with Apple's own verifier.
    val sig = runCatching { java.util.Base64.getDecoder().decode(login.sign(message)) }
    check("signed", (sig.getOrNull()?.size ?: 0) > 0, sig.exceptionOrNull()?.toString() ?: "")
    val pub = runCatching { login.publicKeyRef() }.getOrNull()
    val verified = if (pub == null || sig.getOrNull() == null) null else verify(pub, message, sig.getOrThrow())
    check("the signature verifies", verified?.first == true, verified?.second ?: "no signature")
    val tampered = if (pub == null || sig.getOrNull() == null) null else verify(pub, "tetnic keys self tst".encodeToByteArray(), sig.getOrThrow())
    check("a changed message does NOT verify", tampered?.first == false, "verifier said ${tampered?.first}")

    // 4. seal and open the 32 words' entropy, and compare. The envelope length is checked against a REAL
    //    sealed set here, which is what Claude's point 10 asks for.
    val entropy = ByteArray(RecoveryWords.ENTROPY_BYTES) { (it * 7 + 3).toByte() }
    val sealed = runCatching { WalletSecureStore.seal(entropy) }
    val sealedSize = sealed.getOrNull()?.size ?: -1
    check("sealed length is sealedLength(32) = ${WalletSecureStore.sealedLength(32)}",
        sealedSize == WalletSecureStore.sealedLength(RecoveryWords.ENTROPY_BYTES),
        "got $sealedSize: ${sealed.exceptionOrNull()}")
    val opened = sealed.getOrNull()?.let { runCatching { WalletSecureStore.open(it) } }
    val same = opened?.getOrNull()?.contentEquals(entropy) == true
    check("opened entropy equals the sealed entropy", same, opened?.exceptionOrNull()?.toString() ?: "")
    // The words are held as short as Android does and the bytes are overwritten after use.
    opened?.getOrNull()?.fill(0)
    entropy.fill(0)

    // 5. a sealed set of the right length and the wrong bytes is refused, not opened and not made good.
    val junk = runCatching { WalletSecureStore.open(ByteArray(WalletSecureStore.sealedLength(32)) { 7 }) }
    check("a foreign sealed set is refused", junk.isFailure, "it came back: ${junk.getOrNull()?.size}")

    // 6. forget, and the key is gone.
    check("forget removes the key", runCatching { login.forget() && !login.exists() }.getOrDefault(false))
    check("public key is empty again", runCatching { login.publicKeySpkiB64() }.getOrDefault("x") == "")

    // Gate 3 on the phone side: the same bad inputs must give the same sentences Android gives.
    out.addAll(refusalLines())
    out.addAll(paymentLines())

    return "Tetnic iPhone keys self test, ${out.size} checks\n" + out.joinToString("\n")
}

/**
 * The ten refusals, run through the iPhone's own key library (Prax, 2026-12-28). The published vectors and the
 * 1000 seeds prove the keys are the same keys; this proves the refusals are the same refusals, because the
 * vectors do not cover what we refuse and why. The sentences are Android's, word for word — `walletkeys_jni.c`
 * is the source of them, and a library that answers differently is a library that will surprise a person.
 *
 * When the library is not built for this build of the app, the stub refuses to invent a key and every line is
 * replaced by one "skip" — the self test never reports a pass it did not measure.
 */
private fun refusalLines(): List<String> {
    val cases = listOf(
        Triple("refuse sig-alg", true, Triple("Falcon-1024", 64, "walletkeys: only Falcon-512 is supported by this library")),
        Triple("refuse sig-alg-empty", true, Triple("", 64, "walletkeys: only Falcon-512 is supported by this library")),
        Triple("refuse sig-seed-short", true, Triple("Falcon-512", 63, "wallet seed must be 64 bytes")),
        Triple("refuse sig-seed-long", true, Triple("Falcon-512", 65, "wallet seed must be 64 bytes")),
        Triple("refuse sig-seed-empty", true, Triple("Falcon-512", 0, "wallet seed must be 64 bytes")),
        Triple("refuse kem-alg", false, Triple("ML-KEM-768", 64, "walletkeys: only ML-KEM-1024 is supported by kemKeypairSeeded")),
        Triple("refuse kem-alg-sig", false, Triple("Falcon-512", 64, "walletkeys: only ML-KEM-1024 is supported by kemKeypairSeeded")),
        Triple("refuse kem-seed-short", false, Triple("ML-KEM-1024", 63, "KEM seed must be 64 bytes")),
        Triple("refuse kem-seed-long", false, Triple("ML-KEM-1024", 65, "KEM seed must be 64 bytes")),
        Triple("refuse kem-seed-empty", false, Triple("ML-KEM-1024", 0, "KEM seed must be 64 bytes")),
    )
    return cases.map { (name, sig, arg) ->
        val (alg, seedLen, want) = arg
        val seed = ByteArray(seedLen) { (it % 251).toByte() }
        val got = try {
            if (sig) WalletKeysNative.sigKeypairSeeded(alg, seed) else WalletKeysNative.kemKeypairSeeded(alg, seed)
            "NO-EXCEPTION"
        } catch (e: IllegalStateException) {
            e.message ?: "NULL-MESSAGE"
        } catch (e: UnsupportedOperationException) {
            return listOf("skip  the key library is not built for this build, so the refusals were not run")
        }
        if (got == want) "ok    $name" else "FAIL  $name — got \"$got\", Android gives \"$want\""
    }
}

/**
 * One payment of a known test wallet (24 words of zeros, never holds a value), signed here and compared with the bytes Android makes for it:
 * android/app/src/test/resources/wallet-send-verify.json. Equal bytes mean the same address, the same record and the same signature.
 */
private fun paymentLines(): List<String> {
    val wallet = WalletVault.WalletRef(ByteArray(32), 0)
    val chain = java.util.Base64.getDecoder().decode("5Rzsuu+35Q1IwDMOV+uBsr5NRhGN5IOHwnFhQumhBk4=")
    return try {
        val address = io.vogsphere.tetnic.wallet.wallet.WalletSend.addressB58(wallet, chain)
        val paid = io.vogsphere.tetnic.wallet.wallet.WalletSend.send(wallet, "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTh4EN8fXEHcwRyFqoxe6aRbDvnYWPpP4MY", 12345L, 7L, chain).signedWithHeader
        val got = java.security.MessageDigest.getInstance("SHA-256").digest(paid).let(io.vogsphere.tetnic.wallet.wallet.WalletSend::hex)
        listOf(
            if (address == "7Csb35LbAHAMSCv7hMWUf9YNJNxPoQfEonfTJGS1gJLTqEV99AGrSbyoFAKAKFDy3vgJoye9pabs5") "ok    address equals Android's" else "FAIL  address equals Android's — got $address",
            if (got == "ef6e0ded9d5c456dde174d03a17baa945417ba9a01755edfd9fd9f7d77336be6") "ok    payment equals Android's, byte for byte" else "FAIL  payment equals Android's — ${paid.size} bytes, sha256 $got",
        )
    } catch (e: UnsupportedOperationException) { listOf("skip  the key library is not built for this build, so no payment was signed") }
    catch (e: Exception) { listOf("FAIL  a payment is signed — ${e::class.simpleName}: ${e.message}") }
}

/** The alias the self test owns. Nothing else uses it. */
const val SELF_TEST_ALIAS = "tetnic-keys-selftest-v1"

/** SecKeyVerifySignature with the same algorithm the key signs with. Returns (verifies, detail). */
private fun verify(pub: SecKeyRef, message: ByteArray, signature: ByteArray): Pair<Boolean, String> = memScoped {
    val err = alloc<CFErrorRefVar>()
    val d = bytesToCFData(message)
    val s = bytesToCFData(signature)
    val ok = SecKeyVerifySignature(pub, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, d, s, err.ptr)
    CFRelease(d)
    CFRelease(s)
    val e = AppleError.of(err.value)
    ok to if (ok) "" else "$e"
}
