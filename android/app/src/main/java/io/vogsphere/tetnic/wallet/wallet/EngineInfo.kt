package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject

/**
 * The engine of a machine: which model it has, and whether it is awake.
 *
 * The field is `asleep`, from the doorman's answer to `info` (tetnic-vllm `claude/doorman-1220`,
 * `vllm/entrypoints/tetnic_doorman.py:177`): while the engine sleeps the doorman answers with the last info it saw
 * plus `"asleep": true`, so the model stays in the list of models. **The doorman speaks msgpack at the engine's IPC
 * door, not HTTP** — the phone never talks to it. The phone asks the tetnic, and this parses the answer the tetnic
 * gives when it passes the field through.
 *
 * Measured on the app's side today: `/v1/models` on a member answers `{ "object": "list", "data": [ { "id",
 * "object", "created", "owned_by" } ] }` — **no `asleep` field**, and `asleep` is nowhere in the Java source
 * (checked on the server). So on today's members the page says "the tetnic does
 * not say", which is the truth, and not "asleep", which would be an invention. When the Java passes the field, the
 * same code shows it.
 */
data class EngineState(
        val model: String,
        /** Null when the tetnic does not answer: a gap, said as a gap (R1). */
        val awake: Boolean?,
        /** The doorman's `waking`: the engine is starting, and a person watching wants to know that. */
        val waking: Boolean = false,
        /** How long the last start took, when the doorman knows it. Null is "not measured", not zero. */
        val wakeSeconds: Long? = null,
        /** True when the answer carries the doorman's fields at all. */
        val doorman: Boolean = false)
{
    /**
     * What the card says. Three cases, and each says what is known:
     * a tetnic **with** a doorman answers `asleep`, so it is "running" or "asleep" (with "waking" while it starts);
     * a tetnic **without** one never sleeps, so it is "running" — Claude, 2026-12-20;
     * a tetnic that answers nothing is a gap, and a gap is said as a gap (R1).
     */
    fun words(): String = when
    {
        model.isBlank() && awake == null -> "no model named"
        awake == null -> "$model · the tetnic does not say if it is awake"
        waking -> "$model · waking" + (wakeSeconds?.let { " (the last start took $it s)" } ?: "")
        awake -> "$model · running"
        else -> "$model · asleep" + (wakeSeconds?.let { " · starts in $it s" } ?: "")
    }
}

object EngineInfo
{
    /**
     * The model list as `/v1/models` answers it, **one line per model**: a tetnic can have several engines today —
     * the big one and Jag's small one — and a card that shows only the first hides the other (Claude, 2026-12-20).
     * The doorman's fields ride per model when it is there: `asleep`, `waking`, `wake_seconds`.
     */
    fun all(modelsJson: String): List<EngineState>
    {
        val data = runCatching { JSONObject(modelsJson).optJSONArray("data") }.getOrNull() ?: return emptyList()
        return (0 until data.length()).map { i ->
            val o = data.optJSONObject(i) ?: return@map EngineState("", null)
            fun flag(name: String): Boolean? = if (!o.has(name) || o.isNull(name)) null else o.optBoolean(name)
            val asleep = flag("asleep")
            val seconds = if (o.has("wake_seconds") && !o.isNull("wake_seconds")) o.optLong("wake_seconds") else null
            EngineState(
                    model = o.optString("id"),
                    // No doorman means the engine never sleeps, so a listed model is awake. `null` is only for a
                    // tetnic that did not answer at all — a gap, said as a gap (Claude, 2026-12-20).
                    awake = asleep?.let { !it } ?: true,
                    waking = flag("waking") ?: false,
                    wakeSeconds = seconds,
                    doorman = asleep != null)
        }
    }

    /** The first line, for a card that shows one. */
    fun of(modelsJson: String): EngineState = all(modelsJson).firstOrNull() ?: EngineState("", null)
}
