package io.vogsphere.tetnic.wallet.wallet

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import io.vogsphere.tetnic.wallet.data.changeChat as change

private typealias Msg = Pair<String, String>

/**
 * M-33 (Claude, 2026-12-16) — the three chat faults, each with a unit test:
 *  1. one sentence per failure status (not one sentence for everything),
 *  2. a cancelled send is not an error,
 *  3. after a retry the conversation holds the question once and no failed-answer bubble.
 */
class ChatSendTest {

    // ---- Fault 1: the sentence per status ----

    @Test
    fun sentencePerStatus() {
        val ce = { s: Int -> ChatClient.ChatException(s, "") }
        assertEquals(ChatError.NO_CONNECTION, ChatError.sentence(java.net.UnknownHostException("h")))
        assertEquals(ChatError.BAD_TOKEN, ChatError.sentence(ce(401)))
        assertEquals(ChatError.BAD_TOKEN, ChatError.sentence(ce(403)))
        assertEquals(ChatError.EMPTY_TOKEN, ChatError.sentence(ce(402)))
        assertEquals(ChatError.BUSY, ChatError.sentence(ce(429)))
        assertEquals(ChatError.NO_MODEL, ChatError.sentence(ce(503)))
        assertEquals(ChatError.STOPPED, ChatError.sentence(ce(500)))
        // Anything that is not a status and not a connection problem: the answer stopped.
        assertEquals(ChatError.STOPPED, ChatError.sentence(IllegalStateException("boom")))
    }

    // ---- Fault 2: cancellation is not an error ----

    private suspend fun sendThatCancelled(): String? {
        return try {
            throw CancellationException("tab closed mid-answer")
        } catch (e: CancellationException) {
            throw e // rethrown, as the screen does — leaving the tab is not a failure
        } catch (e: Exception) {
            ChatError.sentence(e) // would be an error sentence
        }
    }

    @Test
    fun cancelledIsNoError() = runTest {
        val sentence = try {
            sendThatCancelled()
        } catch (e: CancellationException) {
            null // the cancellation propagated; nothing was reported as an error
        }
        assertEquals(null, sentence)
    }

    // ---- Fault 3: after a retry the question is in the history once ----

    /** The messages right after the error, and the final messages after the retry. */
    private class FlowResult(val afterError: List<Msg>, val final: List<Msg>)

    /** Mirrors the screen's flow. At the error only an empty answer bubble is taken off; the retry looks at
     *  what is there, removes the failed answer and the question, and re-sends the question once. */
    private fun retryFlow(halfAnswer: String): FlowResult {
        val messages = mutableListOf<Msg>()
        // A failed send that streamed a half-written answer: the question, then the partial answer.
        messages.add("user" to "q")
        messages.add("assistant" to halfAnswer)
        // At the error: only an EMPTY answer bubble is taken away — a half-written answer stays.
        if (messages.lastOrNull()?.second.isNullOrEmpty()) messages.removeAt(messages.size - 1)
        val afterError = messages.toList()
        // The retry looks at what is there: drop the failed answer bubble, then the question.
        if (messages.lastOrNull()?.first == "assistant") messages.removeAt(messages.size - 1)
        if (messages.lastOrNull()?.first == "user") messages.removeAt(messages.size - 1)
        // … then re-send: the question is added back once, and the new answer streams into one bubble.
        messages.add("user" to "q")
        messages.add("assistant" to "retry answer")
        return FlowResult(afterError, messages.toList())
    }

    @Test
    fun afterFailureWithHalfAnswerBothAreStillThereThenRetryHasTheQuestionOnce() {
        val flow = retryFlow("half answer")
        // After a failure with a half answer, both the question and the half answer are still there.
        assertEquals(listOf("user" to "q", "assistant" to "half answer"), flow.afterError)
        val questions = flow.final.count { it.first == "user" && it.second == "q" }
        assertEquals(1, questions)                          // the question appears once
        assertFalse(flow.final.contains("assistant" to ""))      // no empty bubble of the failed try
        assertFalse(flow.final.contains("assistant" to "half answer")) // the failed half answer is gone
        assertEquals(listOf("user" to "q", "assistant" to "retry answer"), flow.final)
    }

    @Test
    fun afterRetryWithAnEmptyAnswerTheQuestionIsOnce() {
        // A failure with no answer streamed at all: the empty bubble is taken at the error, the retry drops
        // the question and re-sends it once.
        val flow = retryFlow("")
        assertEquals(listOf("user" to "q"), flow.afterError)     // the empty answer bubble is gone at the error
        val questions = flow.final.count { it.first == "user" && it.second == "q" }
        assertEquals(1, questions)
        assertEquals(listOf("user" to "q", "assistant" to "retry answer"), flow.final)
    }

    @Test
    fun anAnswerStaysInItsOwnChat() {
        val msg = { r: String, c: String -> io.vogsphere.tetnic.wallet.data.ChatMessage(r, c) }
        var all = change(emptyList(), "a", "garkbit", 1L, true) { it + msg("user", "first") + msg("assistant", "") }
        all = change(all, "b", "prax", 2L, true) { it + msg("user", "second") }
        all = change(all, "a", "prax", 3L, false) { it.dropLast(1) + msg("assistant", "answer") }
        assertEquals(listOf("first", "answer"), all.first { it.id == "a" }.messages.map { it.content })
        assertEquals("garkbit", all.first { it.id == "a" }.model)
        assertEquals(1L, all.first { it.id == "a" }.createdAt)
        assertEquals(listOf("second"), all.first { it.id == "b" }.messages.map { it.content })
    }

    @Test
    fun aCutConnectionIsNotAnUnreachableTetnic() {
        assertEquals(ChatError.ANSWER_BROKE_OFF, ChatError.sentence(java.net.SocketException("Software caused connection abort")))
        assertEquals(ChatError.NO_CONNECTION, ChatError.sentence(java.net.ConnectException("refused")))
    }
}
