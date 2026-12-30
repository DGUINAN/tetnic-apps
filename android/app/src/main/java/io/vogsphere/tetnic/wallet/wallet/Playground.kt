package io.vogsphere.tetnic.wallet.wallet

import java.net.URLEncoder

/**
 * Request paths for the bearer-door playground (the tetnic, on the `/v1/playground/` door).
 *
 * Confirmed with Prax (and the server commit that added them): `park` takes `?model=<id>&name=<label>`,
 * `unpark` takes `?session=<id>`, and `list` is a bare GET. All three are query parameters with no JSON
 * body. The mobile client prepends the tetnic base URL exactly as [ChatClient] does for `/v1/models`.
 */
object PlaygroundPaths {
    const val LIST: String = "/v1/playground/list"

    fun park(model: String, name: String): String =
        "/v1/playground/park?model=" + encode(model) + "&name=" + encode(name)

    fun unpark(session: String): String = "/v1/playground/unpark?session=" + encode(session)

    private fun encode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)
}