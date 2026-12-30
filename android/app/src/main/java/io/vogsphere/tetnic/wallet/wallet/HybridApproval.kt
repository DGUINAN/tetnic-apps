package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.security.MessageDigest

/**
 * Hybrid approval (Claude's PQ apps task, 2026-12-07). Keeps the hardware ES256 signature (Android Keystore,
 * StrongBox) AND adds a Falcon-512 signature over the same canonical bytes. The Falcon secret key is sealed
 * at rest under a Keystore AES-GCM key.
 *
 * Canonical bytes are identical to LoginApproval (tetnic-approval-v1). The hybrid answer carries both
 * signatures so the server can verify either (or both).
 *
 * Pure Kotlin, JVM-testable.
 */
object HybridApproval {

    /** Canonical bytes the phone signs. Identical to LoginApproval (8 parts, no trailing newline — review point C). */
    fun canonicalBytes(tetnicId: String, approvalId: String, nonce: String, purpose: String,
                       detailsJson: String, decision: String, expiresEpochMs: Long): String =
        "tetnic-approval-v1\n$tetnicId\n$approvalId\n$nonce\n$purpose\n${sha256Hex(detailsJson.toByteArray(Charsets.UTF_8))}\n$decision\n$expiresEpochMs"

    /** sha256 hex of [bytes]. */
    fun sha256Hex(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(bytes)
        return d.joinToString("") { "%02x".format(it) }
    }

    /**
     * POST /auth/approvals/<id>/answer body for the hybrid path.
     * Carries both signatures: ES256 (hardware) and Falcon-512 (software, sealed key).
     */
    fun hybridAnswerRequest(phoneId: String, decision: String, es256Sig: String, falconSig: String, nonce: String): JSONObject =
        JSONObject().apply {
            put("phone_id", phoneId)
            put("decision", decision)
            put("alg", "ES256+Falcon-512")
            put("sig", es256Sig)
            put("sig_falcon", falconSig)
            put("nonce", nonce)
        }

    /** Base64-encode a Falcon-512 signature (raw bytes). */
    fun falconSigB64(sig: ByteArray): String =
        java.util.Base64.getEncoder().encodeToString(sig)
}
