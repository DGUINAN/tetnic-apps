package io.vogsphere.tetnic.wallet.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.fragment.app.FragmentActivity
import io.vogsphere.tetnic.wallet.data.TetnicsState
import io.vogsphere.tetnic.wallet.data.claimedEntryId
import io.vogsphere.tetnic.wallet.wallet.Bootstrap
import io.vogsphere.tetnic.wallet.wallet.BootstrapClient
import io.vogsphere.tetnic.wallet.wallet.LoginApproval
import io.vogsphere.tetnic.wallet.wallet.LoginKey
import io.vogsphere.tetnic.wallet.wallet.SHARED_LOGIN_KEY
import io.vogsphere.tetnic.wallet.wallet.PhoneTokenStore
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.TetnicStore
import io.vogsphere.tetnic.wallet.wallet.TokenGrant
import io.vogsphere.tetnic.wallet.wallet.TokenGrantClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * "One scan, connected" (Claude, 2026-12-17). An ADMIN QR enrols the phone AND fetches an access key, so the
 * person never types a token. Two steps run back to back:
 *
 *  1. the claim — verify the keychain, make the login key, sign once, POST /auth/bootstrap for every address
 *     the code lists, keep each answer's phone token encrypted under its address ([PhoneTokenStore]);
 *  2. the token grant — for each claimed address, ask for an access key ([TokenGrantClient]), check it is the
 *     phone's own request, sign it, answer, and redeem the key.
 *
 * The key, the phone token and the poll secret are never returned to a screen as text: the key is stored
 * encrypted ([TetnicsState.add]) and the secret is only ever a header. Every message here is a plain
 * sentence (Claude, 2026-12-17, point C) — no "bootstrap", no "ES256", no "canonical bytes".
 */
object TetnicConnect {

    /** What a claim produced: one outcome per address, and the phone's key fingerprint for the report. */
    private data class ClaimOutcome(val results: List<Bootstrap.Claim>, val pubkeySha256Hex: String)

    /** The phone's model name, sent as the token request's name (Claude, 2026-12-17: "<phone model>"). */
    fun phoneModel(): String = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()

    /**
     * The FragmentActivity that hosts the biometric unlock prompt, found by walking the context wrapper chain.
     * MainActivity is a FragmentActivity, so this resolves to it under any Compose context wrapper. Shared by
     * the add-tetnic and tetnics screens so both resolve the host the same way.
     */
    fun findFragmentActivity(context: Context): FragmentActivity? {
        var c: Context? = context
        while (c != null) {
            if (c is FragmentActivity) return c
            c = (c as? ContextWrapper)?.baseContext
        }
        return null
    }

    /**
     * The full flow for a scanned ADMIN QR: claim every address, save each claimed address as a tetnic at
     * once WITHOUT a key, then fetch the key for each one — a spent code must never leave the person with
     * nothing (Claude, 2026-12-17, repair 1). A key request that fails (prompt cancelled, network gone) does
     * not stop the others; the end says which keys are missing and that "Get an access key" can retry them.
     * An address already saved of the person's own keeps its name and id and only its key is replaced
     * (Claude, 2026-12-17, repair 2). Throws with a plain sentence when nothing could be claimed.
     */
    suspend fun connectAdminQr(
        context: Context,
        activity: FragmentActivity,
        qr: Bootstrap.Qr,
        tetnicsState: TetnicsState,
        admin: Boolean = false,
        onStatus: (String) -> Unit,
    ): String {
        onStatus("Connecting…")
        val outcome = doClaim(context, activity, qr, onStatus)
        if (!Bootstrap.anyClaimed(outcome.results)) {
            // A code this phone already used: the phone
            // still holds that tetnic's pass, so only the key is fetched, with the rights asked for now.
            val primary = Bootstrap.singleAddress(qr)
            val holdsPass = withContext(Dispatchers.IO) { runCatching { PhoneTokenStore(context).get(primary) != null }.getOrDefault(false) }
            if (!holdsPass) throw IllegalStateException(plainClaimFailure(outcome.results))
            val entryId = saveClaimedEntry(tetnicsState, qr, primary, 0)
            tetnicsState.setToken(entryId, grantKeyOnly(context, activity, primary, admin, onStatus))
            tetnicsState.selectTetnic(entryId)
            return "Connected to ${TokenGrant.hostShortName(primary)} with a new key"
        }

        val claimed = outcome.results
            .filter { it is Bootstrap.Claim.Claimed || it is Bootstrap.Claim.ClaimedTokenNotKept }
            .map { it.address }

        var firstName = ""
        var firstId = ""
        val keyFailures = mutableListOf<String>()
        for ((i, address) in claimed.withIndex()) {
            val name = TokenGrant.hostShortName(address)
            if (i == 0) firstName = name
            // The claimed address exists on the phone before any key request: a spent code must never
            // leave the person with nothing (Claude, 2026-12-17, repair 1).
            val entryId = saveClaimedEntry(tetnicsState, qr, address, i)
            if (i == 0) firstId = entryId
            // The key comes second; when it cannot be fetched the run goes on with the next address.
            try {
                val token = doGrant(context, activity, address, ownName(context), TokenGrant.phoneRoles(admin), TokenGrant.REASON, onStatus)
                tetnicsState.setToken(entryId, token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                keyFailures += name
            }
        }
        // Make the first (primary) tetnic current even when the code listed several.
        if (firstId.isNotEmpty()) tetnicsState.selectTetnic(firstId)
        return if (keyFailures.isEmpty()) "Connected to $firstName"
        else "Connected to $firstName. The access key for ${keyFailures.joinToString(" and ")} could not be " +
            "fetched — tap “Get an access key” to try again."
    }

    /**
     * Save a claimed address as a tetnic without a key, or keep the entry the person already saved for that
     * address (its name and id stay; only the key is replaced later — Claude, 2026-12-17, repair 2). Returns
     * the entry id the key will be set on.
     */
    private fun saveClaimedEntry(tetnicsState: TetnicsState, qr: Bootstrap.Qr, address: String, i: Int): String {
        val freshId = "tetnic-${System.currentTimeMillis()}-$i"
        val entryId = claimedEntryId(tetnicsState.ui.value.tetnics, address, freshId)
        if (entryId == freshId) {
            tetnicsState.add(
                TetnicEntry(
                    id = freshId,
                    url = address,
                    keychainRoot = qr.chain,
                    tokenLabel = TokenGrant.hostShortName(address),
                    token = "",
                )
            )
        }
        return entryId
    }

    /**
     * The grant-only path (Claude, 2026-12-17, point 4): a group whose phone token is already on the phone
     * skips the claim and fetches the key only. This is the same action as the "Get an access key" button on a
     * tetnic that has none. Returns the new access key; the caller stores it. Throws with a plain sentence.
     */
    suspend fun grantKeyOnly(context: Context, activity: FragmentActivity, address: String, admin: Boolean = false, onStatus: (String) -> Unit): String {
        onStatus("Getting your access key…")
        return doGrant(context, activity, address, ownName(context), TokenGrant.phoneRoles(admin), TokenGrant.REASON, onStatus)
    }

    /** A key for something else than this phone (a program, another computer). It is shown once and not kept here. */
    suspend fun grantKeyFor(context: Context, activity: FragmentActivity, address: String, name: String, roles: List<String>, onStatus: (String) -> Unit): String =
        doGrant(context, activity, address, name.trim().take(64), roles, "made in the app by ${ownName(context)}".take(120), onStatus)

    private fun ownName(context: Context): String {
        return TokenGrant.keyName(TetnicStore(context).myName(), phoneModel())
    }

    // ---- step 1: the claim --------------------------------------------------------------------------------

    private suspend fun doClaim(context: Context, activity: FragmentActivity, qr: Bootstrap.Qr, onStatus: (String) -> Unit): ClaimOutcome {
        val secret = Bootstrap.requireAdminSecret(qr)
        val primary = Bootstrap.singleAddress(qr)
        val addresses = Bootstrap.allAddresses(qr)

        onStatus("Checking the keychain…")
        val fetchBytes: (String) -> ByteArray = { url ->
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            val json = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            Bootstrap.parseChainRootResponse(json)
        }
        val verified = withContext(Dispatchers.IO) { Bootstrap.verifyKeychainRootHash(primary, qr.chain, fetchBytes) }
        if (!verified) throw IllegalStateException("The tetnic's keychain did not match the code — stopping. Ask for a fresh code.")

        onStatus("Preparing your phone…")
        val keyName = withContext(Dispatchers.IO) {
            val passes = PhoneTokenStore(context)
            io.vogsphere.tetnic.wallet.wallet.loginKeyFor(addresses.map { passes.loginKey(it) }) { "tetnic-login-" + java.util.UUID.randomUUID() }
        }
        val loginKey = LoginKey(context, keyName)
        withContext(Dispatchers.IO) { loginKey.loadOrCreate() }
        val pubkeyHex = withContext(Dispatchers.IO) { loginKey.publicKeyHex() }
        val pubkeySha256Hex = Bootstrap.sha256Hex(android.util.Base64.decode(loginKey.publicKeySpkiB64(), android.util.Base64.DEFAULT))
        val created = System.currentTimeMillis() / 1000
        val canonical = Bootstrap.authCanonicalBytes(qr.chain, pubkeySha256Hex, secret, created)

        onStatus("Unlock your phone to connect…")
        val sig = PhoneUnlock.signWithUnlock(activity, loginKey, canonical.toByteArray(Charsets.UTF_8))
        val deviceName = phoneModel()

        val results = mutableListOf<Bootstrap.Claim>()
        for (address in addresses) {
            val claim: Bootstrap.Claim = try {
                val result = withContext(Dispatchers.IO) {
                    BootstrapClient(address).bootstrap(qr.chain, secret, pubkeyHex, "ES256", created, sig, deviceName)
                }
                if (result.status in 200..299 && result.errorMessage == null) {
                    if (result.phoneToken != null) {
                        val storeFailure = try {
                            withContext(Dispatchers.IO) { PhoneTokenStore(context).store(address, result.phoneToken, keyName) }
                            null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            e.message ?: "the key could not be kept on this phone"
                        }
                        if (storeFailure != null) Bootstrap.Claim.ClaimedTokenNotKept(address, storeFailure)
                        else Bootstrap.Claim.Claimed(address)
                    } else {
                        Bootstrap.Claim.Claimed(address)
                    }
                } else {
                    Bootstrap.Claim.Failed(address, result.errorMessage ?: "the tetnic refused the request")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Bootstrap.Claim.Failed(address, "could not be reached — try again later")
            }
            results += claim
        }
        // Nobody took it: a new key that no tetnic knows is not left behind. One that is in use stays.
        if (results.all { it is Bootstrap.Claim.Failed }) withContext(Dispatchers.IO) {
            val passes = PhoneTokenStore(context)
            if (addresses.none { passes.loginKey(it) == keyName }) runCatching { loginKey.forget() }
        }
        return ClaimOutcome(results, pubkeySha256Hex)
    }

    // ---- step 2: the token grant ------------------------------------------------------------------------ ----

    private suspend fun doGrant(context: Context, activity: FragmentActivity, address: String, keyName: String, roles: List<String>, reason: String, onStatus: (String) -> Unit): String {
        val phoneToken = withContext(Dispatchers.IO) { PhoneTokenStore(context).get(address) }
            ?: throw IllegalStateException("This phone does not have an admin key for that tetnic yet. Scan its code again.")
        val client = TokenGrantClient(address)

        onStatus("Requesting an access key…")
        val grant = withContext(Dispatchers.IO) { client.createTokenGrant(keyName, roles, reason) }
        if (grant.error != null || grant.id == null || grant.pollSecret == null)
            throw IllegalStateException(grant.error ?: "The tetnic could not start a key request.")

        onStatus("Checking the request…")
        val approval = withContext(Dispatchers.IO) { client.fetchApproval(grant.id, phoneToken) }
        if (approval.error != null || approval.view == null)
            throw IllegalStateException(approval.error ?: "The tetnic could not show the request.")
        val view = approval.view
        // Claude, 2026-12-17: only sign the request this phone just made — same id, a key request, its own name.
        if (!TokenGrant.isOwnRequest(view, grant.id, keyName, roles))
            throw IllegalStateException("That request is not this phone's — stopping.")

        val loginKey = withContext(Dispatchers.IO) { LoginKey(context, PhoneTokenStore(context).loginKey(address) ?: SHARED_LOGIN_KEY).also { it.loadOrCreate() } }
        val spkiDer = android.util.Base64.decode(loginKey.publicKeySpkiB64(), android.util.Base64.DEFAULT)
        val phoneId = Bootstrap.sha256Hex(spkiDer).take(16)
        val approvalId = view.optString("id", grant.id)
        val nonce = view.optString("nonce", "")
        val canonical = LoginApproval.canonicalBytes(
            view.optString("tetnic_id", ""), approvalId, nonce,
            view.optString("purpose", "token-grant"), view.optString("details_json", ""),
            "approved", view.optLong("expires", 0L),
        )

        onStatus("Unlock your phone to confirm…")
        val sig = PhoneUnlock.signWithUnlock(activity, loginKey, canonical.toByteArray(Charsets.UTF_8))

        onStatus("Confirming…")
        val (status, err) = withContext(Dispatchers.IO) {
            client.answer(approvalId, phoneId, "approved", "ES256", sig, nonce)
        }
        if (status !in 200..299) throw IllegalStateException(err ?: "The tetnic refused the confirmation.")

        val redeemed = withContext(Dispatchers.IO) { client.redeemToken(grant.id, grant.pollSecret, phoneToken.takeIf { reason == TokenGrant.REASON }) }
        if (redeemed.error != null) throw IllegalStateException(redeemed.error)
        val token = redeemed.token
            ?: throw IllegalStateException("The tetnic has not handed over the key yet (${redeemed.state ?: "still waiting"}). Try again in a moment.")
        return token
    }

    /** A plain sentence for a claim that enrolled nothing (Claude, point C: no jargon). */
    private fun plainClaimFailure(results: List<Bootstrap.Claim>): String {
        val failed = results.filterIsInstance<Bootstrap.Claim.Failed>()
        return if (failed.isEmpty()) "The phone could not be connected."
        else failed.map { Bootstrap.plainReason(it.reason) }.distinct().joinToString(" ")
    }
}