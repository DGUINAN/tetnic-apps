package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tool loop for one question (mobile-app design §1): run the app tools while the answer ends in
 * finish_reason "tool_calls", append the assistant message (with its tool_calls) and the tool results
 * (role "tool"), send again — at most 8 rounds, then stop and say so. The round is injected, so the cap
 * and the bookkeeping are tested without a network.
 */
class ChatToolLoopTest {

    private val chartCall = ToolCallSpec("c1", "app_show_chart", "{\"title\":\"x\"}")

    @Test
    fun plainFinishReturnsTheText() {
        var rounds = 0
        val text = ChatToolLoop.run(
            history = listOf(ChatMsg("user", "hi")),
            onToken = {},
            round = { _, _ -> rounds++; ChatToolLoop.Round("hello", emptyList(), "stop") },
            execute = { error("must not run: no tool calls") },
        )
        assertEquals("hello", text)
        assertEquals(1, rounds)
    }

    @Test
    fun toolRoundAppendsAssistantAndToolMessagesThenResends() {
        val seen = mutableListOf<List<ChatMsg>>()
        var rounds = 0
        val text = ChatToolLoop.run(
            history = listOf(ChatMsg("user", "draw a chart")),
            onToken = {},
            round = { msgs, _ ->
                seen.add(msgs.toList())
                rounds++
                if (rounds == 1) ChatToolLoop.Round("drawing it", listOf(chartCall), "tool_calls")
                else ChatToolLoop.Round("done", emptyList(), "stop")
            },
            execute = { "shown" },
        )
        // Round texts join as paragraphs — what was streamed is what is returned.
        assertEquals("drawing it\n\ndone", text)
        assertEquals(2, rounds)
        // The second request carries the user turn, the assistant turn with its calls, and the tool result.
        val second = seen[1]
        assertEquals(3, second.size)
        val assistant = second[1]
        assertEquals("assistant", assistant.role)
        assertEquals(listOf(chartCall), assistant.toolCalls)
        val tool = second[2]
        assertEquals("tool", tool.role)
        assertEquals("shown", tool.content)
        assertEquals("c1", tool.toolCallId)
    }

    @Test
    fun capsAtEightRoundsAndSaysSo() {
        var rounds = 0
        var executed = 0
        val streamed = StringBuilder()
        val text = ChatToolLoop.run(
            history = emptyList(),
            onToken = { streamed.append(it) },
            round = { _, _ ->
                rounds++
                ChatToolLoop.Round("", listOf(ToolCallSpec("c$rounds", "app_show_chart", "{}")), "tool_calls")
            },
            execute = { executed++; "shown" },
        )
        assertEquals(8, executed)   // at most 8 tool rounds for one question
        assertEquals(9, rounds)     // the 8 rounds, plus one completion that is stopped
        assertTrue(streamed.toString().contains("Stopped"))
        assertTrue(text.contains("Stopped"))
    }

    @Test
    fun toolFinishWithoutCallsDoesNotLoop() {
        // finish_reason tool_calls with nothing answerable: the answer is done, not another round.
        var rounds = 0
        val text = ChatToolLoop.run(
            history = emptyList(),
            onToken = {},
            round = { _, _ -> rounds++; ChatToolLoop.Round("hmm", emptyList(), "tool_calls") },
            execute = { error("must not run") },
        )
        assertEquals("hmm", text)
        assertEquals(1, rounds)
    }

    @Test
    fun unknownToolIsAnsweredSoTheModelCanRepair() {
        // The mixed-step limit (design §1): a call this app cannot run is answered, not dropped — the
        // conversation stays well formed and the model can ask again.
        val seen = mutableListOf<List<ChatMsg>>()
        var rounds = 0
        ChatToolLoop.run(
            history = emptyList(),
            onToken = {},
            round = { msgs, _ ->
                seen.add(msgs.toList())
                rounds++
                if (rounds == 1)
                    ChatToolLoop.Round("", listOf(ToolCallSpec("c9", "some_tetnic_method", "{}")), "tool_calls")
                else ChatToolLoop.Round("ok", emptyList(), "stop")
            },
            execute = { "Not run: '${it.name}' is not an app tool of this device." },
        )
        assertEquals(2, rounds)
        val tool = seen[1].last()
        assertEquals("tool", tool.role)
        assertEquals("c9", tool.toolCallId)
        assertTrue(tool.content.contains("Not run"))
    }
}