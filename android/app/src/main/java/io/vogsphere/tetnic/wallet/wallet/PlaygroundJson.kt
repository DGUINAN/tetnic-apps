package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject

/** One parked playground resident, exactly as the bearer door's `/v1/playground/list` reports it. */
data class PlaygroundResident(
    val sessionId: String,
    val sessionNumber: Int,
    val name: String,
    val model: String,
    val lastActivityUtc: String,
    val authority: String,
    val state: String,
    val givenLifeUtc: String,
)

/** The birth receipt from `POST /v1/playground/park`. */
data class ParkedResident(val session: String, val model: String)

/** The receipt from `POST /v1/playground/unpark`. */
data class UnparkResult(val session: String, val state: String)

/**
 * Parsing for the bearer-door playground JSON. Field names are pinned to the list output Prax measured
 * live on 2026-12-15 (sessionId, sessionNumber, name, model, lastActivityUtc, authority, state,
 * givenLifeUtc) — do not invent a field here; ask Prax if one is missing.
 *
 * `state` is RUNNING, PAUSED or TERMINATED. TERMINATED rows stay listed after an unpark, so the UI must
 * filter on [active], never treat absence as "ended". `sessionNumber` is 0 for every parked resident —
 * never key a screen on it.
 */
object PlaygroundJson {
    const val STATE_TERMINATED = "TERMINATED"

    fun residents(listJson: String): List<PlaygroundResident> {
        val lives = JSONObject(listJson).optJSONArray("lives") ?: JSONArray()
        return (0 until lives.length()).map { i ->
            val o = lives.getJSONObject(i)
            PlaygroundResident(
                sessionId = o.optString("sessionId", ""),
                sessionNumber = o.optInt("sessionNumber", 0),
                name = o.optString("name", ""),
                model = o.optString("model", ""),
                lastActivityUtc = o.optString("lastActivityUtc", ""),
                authority = o.optString("authority", ""),
                state = o.optString("state", ""),
                givenLifeUtc = o.optString("givenLifeUtc", ""),
            )
        }
    }

    /** Residents whose life is still going: everything except TERMINATED. */
    fun active(residents: List<PlaygroundResident>): List<PlaygroundResident> =
        residents.filter { it.state != STATE_TERMINATED }

    fun parked(parkJson: String): ParkedResident {
        val o = JSONObject(parkJson)
        return ParkedResident(o.optString("session", ""), o.optString("model", ""))
    }

    fun unparked(unparkJson: String): UnparkResult {
        val o = JSONObject(unparkJson)
        return UnparkResult(o.optString("session", ""), o.optString("state", ""))
    }
}