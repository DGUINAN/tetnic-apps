package io.vogsphere.tetnic.wallet.wallet

/**
 * The tool loop for one question (mobile-app design §1): send the chat, and while the answer ends with
 * `finish_reason: "tool_calls"`, run the app tools, append the assistant message (with its tool_calls) and
 * the tool result messages (role "tool") to the conversation, and send again — at most [MAX_ROUNDS] rounds
 * for one question, then stop.
 *
 * The round itself is injected (one streamed completion over the current conversation — [ChatClient] does
 * that over HTTP), so the cap and the message bookkeeping are testable without a network. The tetnic runs
 * its own method calls inside the completion and never sends them here; if a call this app cannot run
 * arrives anyway, [execute] answers what the model gets, so the conversation stays well formed and the
 * model can repair (design §1, the mixed-step limit: "the app's call is answered 'not run' and it has to
 * ask again").
 */
object ChatToolLoop {

    /** At most 8 rounds for one question (design §1: "At most 8 rounds for one question."). */
    const val MAX_ROUNDS = 8

    /** What one streamed round produced: its text, its tool calls, and its finish reason. */
    data class Round(val content: String, val toolCalls: List<ToolCallSpec>, val finishReason: String?)

    /**
     * Run the loop. Returns the assistant's full text across all rounds (round texts joined as paragraphs,
     * exactly what was streamed to [onToken]).
     */
    fun run(
        history: List<ChatMsg>,
        maxRounds: Int = MAX_ROUNDS,
        onToken: (String) -> Unit,
        round: (messages: List<ChatMsg>, onToken: (String) -> Unit) -> Round,
        execute: (ToolCallSpec) -> String,
    ): String {
        val conversation = history.toMutableList()
        val said = StringBuilder()
        var rounds = 0
        while (true) {
            val r = round(conversation, onToken)
            if (r.content.isNotEmpty()) {
                if (said.isNotEmpty()) said.append("\n\n")
                said.append(r.content)
            }
            // Not a tool-ending round (or a tool ending with nothing answerable): the answer is done.
            if (r.finishReason != "tool_calls" || r.toolCalls.isEmpty()) return said.toString()
            // The cap: stop, and say so — the model gets no more rounds for this question.
            if (rounds >= maxRounds) {
                val note = "[Stopped: this question used the app's $maxRounds tool rounds.]"
                onToken("\n\n" + note)
                return if (said.isEmpty()) note else said.toString() + "\n\n" + note
            }
            rounds++
            // The assistant turn that called the tools, then one tool result per call — OpenAI's shape,
            // replayed on the next request so the model sees what it called and what came back.
            conversation.add(ChatMsg("assistant", r.content, r.toolCalls))
            for (call in r.toolCalls) conversation.add(ChatMsg("tool", execute(call), toolCallId = call.id))
        }
    }
}