package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64

/**
 * Genesis phone bootstrap (plan §3, 2026-12-06). Pure Kotlin, JVM-testable.
 *
 * Two kinds share the QR scheme (Claude, 2026-12-15): an ADMIN QR carries `s` and enrols the phone; a PAIR QR
 * carries no secret and is added as a tetnic — the user supplies their own access token. [parseQr] reports the kind
 * and [requireAdminSecret] refuses a PAIR for enrolment.
 *
 * The phone scans a `tetnic-bootstrap://v1?chain=<root hash>&k=<keychain URL>&s=<secret>&u=<endpoints>` QR,
 * fetches the keychain from `k`, verifies its root hash == `chain`, makes an ES256 key in the Android Keystore,
 * signs the canonical bytes exactly as the tetnic on prax/genesis-bootstrap-1206,
 * and POSTs /auth/bootstrap.
 *
 * Canonical bytes (UTF-8, newline separated, no JSON canonicalisation):
 *   tetnic-admin-auth-v1\n<chain>\nES256\n<sha256(pubkey) hex>\n<S hex>\n<created epoch s>\n
 */
object Bootstrap {

    /**
     * The kind of a parsed tetnic-bootstrap://v1 QR (Claude, 2026-12-15). One scheme carries two kinds:
     * ADMIN carries the one-time secret `s` and enrols the scanning phone as an admin; PAIR carries no secret and is
     * the shareable identity of a tetnic — "this is the tetnic, here is how to reach it" — so the scanner adds it as
     * a tetnic and authenticates with its own access token.
     */
    enum class QrKind { ADMIN, PAIR }

    /** A parsed tetnic-bootstrap://v1 QR. k/u are URL-encoded on the wire; decoded here. `secret` is null for a PAIR. */
    data class Qr(val kind: QrKind, val chain: String, val keychainUrl: String, val secret: String?, val endpoints: String)

    /**
     * Parse a tetnic-bootstrap://v1 URI. Returns null if the scheme or required fields are missing.
     *
     * The kind is decided by the PRESENCE of the `s` key, exactly matching the tetnic on the tetnic
     * (Claude): the key present means ADMIN even when its value is blank, and an ADMIN QR
     * with a blank secret is malformed — refused here (null), never treated as a PAIR. `chain` and `u` (the
     * endpoints) are required for both kinds — a QR without endpoints is useless, so it fails closed rather than
     * falling back to anything. An ADMIN QR also needs `k`.
     */
    /** The code inside any text, e.g. a copied message with words around it; null when there is none. */
    fun findCode(text: String): String? = Regex("tetnic-bootstrap://[^\\s\"'<>]+").find(text)?.value

    fun parseQr(uri: String): Qr? {
        if (!uri.startsWith("tetnic-bootstrap://")) return null
        val q = uri.substringAfter('?', "")
        if (q.isEmpty()) return null
        val params = q.split('&').mapNotNull {
            val eq = it.indexOf('=')
            if (eq < 0) null else it.substring(0, eq) to it.substring(eq + 1)
        }.toMap()
        val chain = params["chain"]?.let { URLDecoder.decode(it, "UTF-8") } ?: return null
        val endpoints = params["u"]?.let { URLDecoder.decode(it, "UTF-8") } ?: return null
        if (chain.isEmpty() || endpoints.isEmpty()) return null
        val keychainUrl = params["k"]?.let { URLDecoder.decode(it, "UTF-8") } ?: ""
        val secret = params["s"]?.let { URLDecoder.decode(it, "UTF-8") }
        // Key presence decides the kind — the tetnic on the tetnic does the same: `s=` (blank) is a
        // malformed ADMIN QR, not a PAIR, so it is refused here rather than silently re-kinded.
        val kind = if (params.containsKey("s")) QrKind.ADMIN else QrKind.PAIR
        if (kind == QrKind.ADMIN && secret.isNullOrBlank()) return null
        if (kind == QrKind.ADMIN && keychainUrl.isEmpty()) return null
        return Qr(kind, chain, keychainUrl, secret, endpoints)
    }

    /**
     * The gate that makes "a PAIR code can never enrol" structural (Claude): only an ADMIN QR carries `s`, so
     * this throws for a PAIR. The enrolment path asks for the secret here, so a PAIR payload can never reach it.
     */
    fun requireAdminSecret(qr: Qr): String {
        if (qr.kind != QrKind.ADMIN)
            throw IllegalArgumentException("only an admin bootstrap QR carries a secret; a PAIR QR cannot enrol an admin")
        val s = qr.secret
        if (s.isNullOrEmpty()) throw IllegalArgumentException("admin bootstrap QR must carry a secret")
        return s
    }

    /**
     * The ONE address a QR resolves to (Claude, 2026-12-15). `k` is the primary endpoint — both
     * genesis CLIs write k = endpoints[0] — and when `k` is absent, the first space-separated token of `u`. Both
     * kinds use this helper: `u` is a LIST of endpoints, not an address, and the keychain fetch, the
     * /auth/bootstrap POST and ChatClient all need a single URL. The full `u` is not kept on the entry
     * (TetnicEntry has no field for it).
     */
    fun singleAddress(qr: Qr): String {
        if (qr.keychainUrl.isNotBlank()) return qr.keychainUrl.trim().trimEnd('/')
        return qr.endpoints.trim().split(Regex("\\s+")).first().trimEnd('/')
    }

    /**
     * Every address an ADMIN QR lists in `u` (Claude, 2026-12-16, #3): the QR carries every address of the
     * machine's tetnics, space-separated, and the phone must claim each one with the same secret. Order is
     * kept and duplicates dropped; each address is trimmed and normalised exactly like [singleAddress].
     */
    fun allAddresses(qr: Qr): List<String> =
        qr.endpoints.trim().split(Regex("\\s+"))
            .map { it.trim().trimEnd('/') }
            .filter { it.isNotEmpty() }
            .distinct()

    /**
     * "Add this tetnic" from a PAIR QR (Claude): the chain becomes the keychain root and the primary endpoint
     * ([singleAddress]) becomes the tetnic url; the access token is supplied by the user, so it starts empty.
     * Mirrors ChatState.addTetnic.
     */
    fun pairTetnicEntry(qr: Qr, token: String, tokenLabel: String = "", nowMillis: Long = System.currentTimeMillis()): TetnicEntry {
        if (qr.kind != QrKind.PAIR)
            throw IllegalArgumentException("only a PAIR QR is added as a tetnic; an ADMIN QR enrols an admin")
        return TetnicEntry("tetnic-$nowMillis", singleAddress(qr), qr.chain, tokenLabel, token)
    }

    /**
     * Canonical bytes the phone signs. Exactly the tetnic.
     * Normalisation: lowercase chain/pubkey-hash/S hex, uppercase alg.
     */
    fun authCanonicalBytes(chain: String, pubkeySha256Hex: String, secretHex: String, createdEpochSec: Long): String =
        "tetnic-admin-auth-v1\n${chain.lowercase()}\nES256\n${pubkeySha256Hex.lowercase()}\n${secretHex.lowercase()}\n$createdEpochSec\n"

    /** Fingerprint shown to the operator: first 8 hex of sha256(pubkey), XXXX-XXXX (UPPERCASE). */
    fun fingerprint(pubkeySha256Hex: String): String {
        val first8 = pubkeySha256Hex.take(8).uppercase()
        return "${first8.substring(0, 4)}-${first8.substring(4, 8)}"
    }

    /**
     * One address's outcome in the claim loop (Claude, 2026-12-16, point 1). The /auth/bootstrap request
     * and the phone_token storing are SEPARATE: a claim can succeed while the phone fails to keep its
     * token, and that is not a request failure — the secret is used up, a second scan cannot work.
     */
    sealed interface Claim {
        val address: String
        /** The bootstrap succeeded and the phone_token was stored. */
        data class Claimed(override val address: String) : Claim
        /** The bootstrap succeeded but the phone could not keep its token; the address still counts as claimed. */
        data class ClaimedTokenNotKept(override val address: String, val reason: String) : Claim
        /** The bootstrap could not be completed (a refusal, or the tetnic could not be reached). */
        data class Failed(override val address: String, val reason: String) : Claim
    }

    /** Whether at least one address really enrolled — a claim whose token could not be kept still counts. */
    fun anyClaimed(results: List<Claim>): Boolean =
        results.any { it is Claim.Claimed || it is Claim.ClaimedTokenNotKept }

    /**
     * The per-tetnic claim report the ADMIN screen shows (Claude, 2026-12-16, #3): one clause naming every
     * tetnic the phone became admin of, then each tetnic it could not claim with its reason. A failure
     * never hides the others. A claim that succeeded but whose token could not be stored (point 1) is named
     * as an admin with its own note. Never the raw answer, which carries the phone_token. Pure, so the
     * no-token-on-screen test checks it.
     */
    fun claimReport(results: List<Claim>): String {
        val clauses = mutableListOf<String>()
        val cleanlyClaimed = results.filterIsInstance<Claim.Claimed>().map { it.address }
        if (cleanlyClaimed.isNotEmpty()) clauses += "administrator of ${cleanlyClaimed.joinToString(", ")}"
        results.filterIsInstance<Claim.ClaimedTokenNotKept>()
            .forEach { clauses += "administrator of ${it.address}, but the phone could not keep its token: ${it.reason}" }
        results.filterIsInstance<Claim.Failed>()
            .forEach { clauses += "${it.address} ${it.reason}" }
        return clauses.joinToString("; ")
    }

    /** What a refused code means for the person who scanned it; an answer that is not known here is passed on as it came. */
    fun plainReason(answer: String): String = when {
        "no open admin QR" in answer || "expired" in answer -> "This code was used already or has run out. Ask for a new one."
        "does not match" in answer -> "This code is not the newest one any more. Ask for a new one."
        "could not be verified" in answer -> "The tetnic did not accept the signature of this phone."
        "for another chain" in answer || "for another member" in answer -> "This code belongs to another tetnic."
        else -> answer.trim().trimEnd('.') + "."
    }

    /** POST /auth/bootstrap body. */
    fun bootstrapRequest(chain: String, secret: String, pubkeyHex: String, alg: String,
                        created: Long, sig: String, deviceName: String): JSONObject =
        JSONObject().apply {
            put("chain", chain)
            put("s", secret)
            put("pubkey", pubkeyHex)
            put("alg", alg)
            put("created", created)
            put("sig", sig)
            put("device_name", deviceName)
        }

    /** SHA-256 of [bytes], hex (lowercase). */
    fun sha256Hex(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(bytes)
        return d.joinToString("") { "%02x".format(it) }
    }

    /**
     * Verify the keychain against the QR's chain.
     *
     * The phone fetches the raw level-0 bytes from GET <endpoints>/auth/chain-root.json,
     * base64-decodes root_bytes_b64, sha256 -> lowercase hex, and compares with the QR chain.
     * Never use chain_id_hex for the check (it comes from the same server we are trying to verify).
     *
     * @param endpoints the base URL from the QR (e.g. "https://tetnic.example.com")
     * @param chain the expected chain id (lowercase hex, 64 chars) from the QR
     * @param fetchBytes a transport that returns the raw root bytes (base64-decoded)
     */
    fun verifyKeychainRootHash(endpoints: String, chain: String, fetchBytes: (String) -> ByteArray): Boolean {
        val url = "$endpoints/auth/chain-root.json"
        val rootBytes = fetchBytes(url)
        val sha256Hex = sha256Hex(rootBytes)
        return sha256Hex == chain.lowercase()
    }

    /**
     * Parse the /auth/chain-root.json response and return the base64-decoded root bytes.
     * The response shape: {"chain_id_hex","root_bytes_b64","algorithm"}.
     * Never use chain_id_hex for the check — it comes from the same server we are trying to verify.
     */
    fun parseChainRootResponse(json: String): ByteArray {
        val obj = JSONObject(json)
        val b64 = obj.getString("root_bytes_b64")
        return Base64.getDecoder().decode(b64)
    }
}
