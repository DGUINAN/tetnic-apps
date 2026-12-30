package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tool-call parsing for the chat (mobile-app design §1): streamed `delta.tool_calls` fragments accumulated
 * into complete calls — both the standard OpenAI fragment shape and the tetnic's whole-list-in-one-delta
 * shape — and the wire shape the tool loop replays (assistant with tool_calls, tool results with
 * tool_call_id).
 */
class ChatToolCallsTest {

    @Test
    fun accumulatesOpenAiFragments() {
        val acc = ToolCallAccumulator()
        acc.feed(JSONArray("""[{"index":0,"id":"call_1","function":{"name":"app_show_chart","arguments":""}}]"""))
        acc.feed(JSONArray("""[{"index":0,"function":{"arguments":"{\"title\":"}}]"""))
        acc.feed(JSONArray("""[{"index":0,"function":{"arguments":"\"gpu\"}"}}]"""))
        acc.feed(JSONArray("""[{"index":1,"id":"call_2","function":{"name":"t42s","arguments":"{}"}}]"""))
        val calls = acc.calls()
        assertEquals(2, calls.size)
        assertEquals("call_1", calls[0].id)
        assertEquals("app_show_chart", calls[0].name)
        assertEquals("""{"title":"gpu"}""", calls[0].arguments)
        assertEquals("call_2", calls[1].id)
        assertEquals("t42s", calls[1].name)
    }

    @Test
    fun accumulatesWholeListInOneDelta() {
        // The tetnic's shape (ChatCompletions/the tetnic): one delta carrying the complete calls,
        // with no index field — position in the array is then the index.
        val acc = ToolCallAccumulator()
        acc.feed(JSONArray("""[
            {"id":"a","type":"function","function":{"name":"app_show_chart","arguments":"{}"}},
            {"id":"b","type":"function","function":{"name":"admin_telemetry_list","arguments":"{}"}}
        ]"""))
        val calls = acc.calls()
        assertEquals(2, calls.size)
        assertEquals("a", calls[0].id)
        assertEquals("app_show_chart", calls[0].name)
        assertEquals("b", calls[1].id)
        assertEquals("admin_telemetry_list", calls[1].name)
    }

    @Test
    fun dropsIncompleteCalls() {
        // A call the app cannot answer — no id (a tool result must reference it) or no name (nothing to
        // run) — is dropped, never guessed.
        val acc = ToolCallAccumulator()
        acc.feed(JSONArray("""[{"index":0,"function":{"name":"x","arguments":"{}"}}]"""))
        acc.feed(JSONArray("""[{"index":1,"id":"c","function":{"arguments":"{}"}}]"""))
        assertTrue(acc.calls().isEmpty())
    }

    @Test
    fun malformedEntriesAreSkipped() {
        val acc = ToolCallAccumulator()
        acc.feed(JSONArray(
            """[null, "junk", {"index":0,"id":"c","function":{"name":"app_show_chart","arguments":"{}"}}]"""))
        val calls = acc.calls()
        assertEquals(1, calls.size)
        assertEquals("app_show_chart", calls[0].name)
    }

    @Test
    fun assistantMessageCarriesToolCallsOnTheWire() {
        val msg = ChatMsg("assistant", "drawing", listOf(ToolCallSpec("c1", "app_show_chart", "{\"title\":\"x\"}")))
        val wire = msg.toWire()
        assertEquals("assistant", wire.getString("role"))
        val tcs = wire.getJSONArray("tool_calls")
        assertEquals(1, tcs.length())
        val one = tcs.getJSONObject(0)
        assertEquals("c1", one.getString("id"))
        assertEquals("function", one.getString("type"))
        assertEquals("app_show_chart", one.getJSONObject("function").getString("name"))
        assertEquals("""{"title":"x"}""", one.getJSONObject("function").getString("arguments"))
        assertEquals(msg.toolCalls[0], ToolCallSpec.fromWire(one))
    }

    @Test
    fun toolResultCarriesToolCallIdOnTheWire() {
        val wire = ChatMsg("tool", "shown", toolCallId = "c1").toWire()
        assertEquals("tool", wire.getString("role"))
        assertEquals("shown", wire.getString("content"))
        assertEquals("c1", wire.getString("tool_call_id"))
    }

    @Test
    fun plainMessagesCarryNoToolFields() {
        val wire = ChatMsg("user", "hi").toWire()
        assertTrue(!wire.has("tool_calls"))
        assertTrue(!wire.has("tool_call_id"))
    }

    @Test
    fun recordedStreamNullContentWithToolCalls() {
        // Claude, 2026-12-16: endpoints send "content": null right alongside tool_calls, and later fragments
        // carry null for id/name (the name arrives only in the first fragment). The streamed text must never
        // become "null", and the call must still build. What this pins is the PARSING (null content -> empty,
        // name kept from the first fragment); the JVM org.json returns "" for a JSON-null content where
        // Android's returns the text "null", so the Android string behaviour itself is not reproducible here —
        // the isNull guard in consumeData is what makes it correct on Android.
        val full = StringBuilder()
        val calls = ToolCallAccumulator()
        val streamed = StringBuilder()
        val events = listOf(
            """{"choices":[{"delta":{"content":null,"tool_calls":[{"index":0,"id":"call_1","function":{"name":"app_show_chart","arguments":""}}]}}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"title\":"}}]}}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"gpu\"}"}}]}}]}""",
            """{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
        )
        var finish: String? = null
        for (e in events) {
            val fr = consumeData(e, full, calls) { streamed.append(it) }
            if (fr != null) finish = fr
        }
        assertEquals("", full.toString())
        assertEquals("", streamed.toString())
        assertEquals("tool_calls", finish)
        val cs = calls.calls()
        assertEquals(1, cs.size)
        assertEquals("call_1", cs[0].id)
        assertEquals("app_show_chart", cs[0].name)
        assertEquals("""{"title":"gpu"}""", cs[0].arguments)
    }
}