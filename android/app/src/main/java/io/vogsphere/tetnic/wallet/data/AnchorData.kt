package io.vogsphere.tetnic.wallet.data

import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.TokenGrant

/**
 * Pre-seeded anchor keychains baked into the APK as a static list; the welcome screen shows with
 * that tetnic set as default.
 *
 * An anchor is a PUBLIC keychain + public url and is TOKEN-FREE by design: "The anchor
 * will not have an access token. When the app logs onto the user access portal with it's public key, it
 * will be given a new user access token if it does not have one." So no token is ever baked into the APK,
 * and the anchor carries no secret — only the consensus-group identity a phone needs to reach the portal.
 *
 * The keychain root is the chain id from the member's PUBLIC /auth/chain-root.json (sha256 of the decoded
 * root bytes == chain_id_hex), NOT a digest of the keychain file. For amd5900 that is the value verified
 * 2026-12-15; the legacy file fingerprint is a trap and must not be used here.
 *
 * Anchors are NOT saved to TetnicStore and are NOT removable — they are built-in. They appear in the top-bar
 * chooser and, on a fresh install, are the default selection. Distribution / rotation / the final anchor set
 * are release-audit decisions, deliberately out of scope here.
 */
object AnchorData {

    /** One built-in anchor: consensus-group identity only, no token. */
    data class Anchor(
        val id: String,
        val label: String,
        val url: String,
        val keychainRoot: String,
        /** The other machines of the same group, tried in this order when [url] is away. */
        val more: List<String> = emptyList(),
    ) {
        val urls: List<String> get() = listOf(url) + more
    }

    /**
     * The shipped anchor set. Today: amd5900 only (the first production group). Stable ids so the
     * recently-used cache can reference an anchor across launches.
     */
    val anchors: List<Anchor> = listOf(
        Anchor(
            id = "anchor-amd5900",
            label = "amd5900",
            // FQDN, not the short name "amd5900-ts": the short form needs MagicDNS on the device to resolve
            // and failed on a phone ("No address associated with hostname"). The long tailnet name
            // resolves without it. Prax, 2026-12-15.
            // M-34 fault fix (2026-12-16): HTTPS, not plain HTTP — the release build allows HTTPS only
            // (cleartext=false), so a built-in http:// address could never be reached by a release APK.
            // Review point D (Claude, 2026-12-16): HTTPS on port 40001 reaches NOTHING (measured: no
            // answer), so that change cut off the debug build too. The address that works over HTTPS
            // today is :10000 — measured 2026-12-16 from hal: 200 on /auth/chain-root.json, and its
            // chain_id_hex equals the keychainRoot baked here.
            url = "https://amd5900.tailbeedfb.ts.net:10000",
            keychainRoot = "477a203301479f2ced049d42c039fa0bc2d49f67ad07df2d4c05588b6635336d",
        ),
    )

    /**
     * Anchors as token-free TetnicEntry rows (isAnchor=true, empty token) for the shared chooser list. One row for a group, with the
     * address in [answering] (by anchor id) when another machine than the first stands in.
     */
    fun entries(answering: Map<String, String> = emptyMap(), from: List<Anchor> = anchors): List<TetnicEntry> = from.map {
        TetnicEntry(
            id = it.id,
            url = answering[it.id] ?: it.url,
            keychainRoot = it.keychainRoot,
            tokenLabel = answering[it.id]?.let(TokenGrant::hostShortName) ?: it.label,
            token = "",
            isAnchor = true,
        )
    }
}