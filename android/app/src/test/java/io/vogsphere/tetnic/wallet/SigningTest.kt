package io.vogsphere.tetnic.wallet

import io.vogsphere.collections.ImmutableBytes
import io.vogsphere.crypto.bls.herumi.MCLCryptoContext
import io.vogsphere.util.CommandEnvironment
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The phone's signing path with the client SDK only (tetnic-apis + vog-mcl): key pair + user signature, using the
 * members' canonical curve generators bundled in the app (app/src/main/resources/curves). JVM test on the build machine: loads the
 * frozen x86-64 libmcljava.so (sha256 d129e974…) of a tetnic; skipped where that library is absent.
 */
class SigningTest {
    @Test fun keypairAndUserSignature() {
        assumeTrue(File((System.getenv("TETNIC_LIB") ?: "/nonexistent") + "/libmcljava.so").exists())
        val ctx = MCLCryptoContext("phone-test", null, CommandEnvironment(), false)
        val kp = ctx.createKeyPair()
        val sig = kp.signAsUser(ImmutableBytes("transfer 5 TET to b58:xyz".toByteArray()))
        assertNotNull(sig)
        // the curve generators must be the bundled canonical ones (not random): G1 resource present on the classpath
        assertNotNull(javaClass.getResource("/curves/vogon-curve-BLS12_381.G1.generator"))
    }
}

class KeyMaterialTest {
    @Test fun roundTripKeepsTheSigningKey() {
        assumeTrue(File((System.getenv("TETNIC_LIB") ?: "/nonexistent") + "/libmcljava.so").exists())
        val ctx = MCLCryptoContext("phone-test", null, CommandEnvironment(), false)
        val kp = io.vogsphere.tetnic.wallet.wallet.KeyMaterial.create(ctx)
        val bytes = io.vogsphere.tetnic.wallet.wallet.KeyMaterial.encode(kp, ctx)
        val back = io.vogsphere.tetnic.wallet.wallet.KeyMaterial.decode(bytes, ctx)
        val msg = ImmutableBytes("same key".toByteArray())
        // BLS signatures are deterministic: same key + same message = same signature
        org.junit.Assert.assertEquals(kp.signAsUser(msg).toString(), back.signAsUser(msg).toString())
        // same public point (the reloaded key is a BLSSignedPublicKey, the fresh one plain parameters)
        org.junit.Assert.assertEquals(kp.math.toString(), back.math.toString())
    }
}
