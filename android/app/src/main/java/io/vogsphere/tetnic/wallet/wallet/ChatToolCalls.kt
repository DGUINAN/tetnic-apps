package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.json.JSONObject

/**
 * One complete tool call in the OpenAI wire shape: an id, the function name, and the arguments as a JSON
 * string. Built up from streamed fragments by [ToolCallAccumulator], replayed on the wire by [ChatMsg.toWire].
 */
data class ToolCallSpec(val id: String, val name: String, val arguments: String) {

    fun toWire(): JSONObject = JSONObject()
        .put("id", id)
        .put("type", "function")
        .put("function", JSONObject().put("name", name).put("arguments", arguments))

    companion object {
        /** Read one wire tool call ({id, type, function:{name, arguments}}). */
        fun fromWire(o: JSONObject): ToolCallSpec {
            val fn = o.optJSONObject("function")
            // org.json's optString returns the TEXT "null" for a JSON null on Android, and later wire
            // fragments carry null for id/name/arguments — treat null as empty, never the string "null".
            return ToolCallSpec(
                id = if (o.isNull("id")) "" else o.optString("id", ""),
                name = if (fn == null || fn.isNull("name")) "" else fn.optString("name", ""),
                arguments = if (fn == null || fn.isNull("arguments")) "" else fn.optString("arguments", ""),
            )
        }
    }
}

/**
 * One chat message on the wire. Beyond role and content it carries the two tool fields OpenAI uses: an
 * assistant turn that called tools carries [toolCalls]; a tool result carries [toolCallId]. The tetnic's
 * door keeps both fields on replay (ChatCompletions parses them back), which is what lets the model see
 * its own calls and their results on the next request.
 */
data class ChatMsg(
    val role: String,
    val content: String,
    val toolCalls: List<ToolCallSpec> = emptyList(),
    val toolCallId: String? = null,
) {
    fun toWire(): JSONObject {
        val o = JSONObject().put("role", role).put("content", content)
        if (toolCalls.isNotEmpty()) {
            val arr = JSONArray()
            toolCalls.forEach { arr.put(it.toWire()) }
            o.put("tool_calls", arr)
        }
        if (toolCallId != null) o.put("tool_call_id", toolCallId)
        return o
    }
}

/**
 * Accumulates `delta.tool_calls` fragments across SSE events into complete [ToolCallSpec]s.
 *
 * Two shapes arrive, both handled (mobile-app design §1; the tetnic):
 *  - the standard OpenAI stream: fragments carrying an `index`, where `id` and `function.name` come in the
 *    first fragment and `function.arguments` arrives in pieces across later events;
 *  - this tetnic's stream: ONE delta carrying the complete list of calls with no `index` field — the
 *    position in the array is then the index.
 *
 * A call is only complete enough to answer when it has both an id (the tool result must reference it) and
 * a name (the app must know what to run); incomplete ones are dropped, never guessed.
 */
class ToolCallAccumulator {

    private class Slot {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
    }

    private val slots = sortedMapOf<Int, Slot>()

    /** Feed one `delta.tool_calls` array. Malformed entries are skipped, never thrown. */
    fun feed(arr: JSONArray?) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val index = if (!o.isNull("index")) o.optInt("index", i) else i
            val slot = slots.getOrPut(index) { Slot() }
            val id = o.opt("id")
            if (id is String && id.isNotEmpty()) slot.id = id
            val fn = o.optJSONObject("function") ?: continue
            val name = fn.opt("name")
            if (name is String && name.isNotEmpty()) slot.name = name
            val args = fn.opt("arguments")
            if (args is String && args.isNotEmpty()) slot.arguments.append(args)
        }
    }

    /** The complete calls, in index order. */
    fun calls(): List<ToolCallSpec> = slots.values
        .map { ToolCallSpec(it.id, it.name, it.arguments.toString()) }
        .filter { it.id.isNotBlank() && it.name.isNotBlank() }
}