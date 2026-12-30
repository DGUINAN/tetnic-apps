package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Jag chat (plan §3) — JVM unit test. */
class JagChatTest {

    @Test fun parseReplyExtractsText() {
        val json = "{\"text\":\"Hello, how can I help?\"}"
        val reply = JagChat.parseReply(json)
        assertEquals("Hello, how can I help?", reply.text)
        assertEquals(null, reply.question)
        assertTrue(reply.choices.isEmpty())
        assertTrue(reply.ignoredDirectives.isEmpty())
    }

    @Test fun parseReplyExtractsQuestionAndChoices() {
        val json = "{\"text\":\"What would you like to do?\",\"question\":\"Pick one\",\"choices\":[\"A\",\"B\",\"C\"]}"
        val reply = JagChat.parseReply(json)
        assertEquals("What would you like to do?", reply.text)
        assertEquals("Pick one", reply.question)
        assertEquals(listOf("A", "B", "C"), reply.choices)
    }

    @Test fun parseReplyIgnoresFillAndPointDirectives() {
        val json = "{\"text\":\"Filling the form\",\"actions\":[{\"type\":\"fill\",\"id\":\"name-box\"},{\"type\":\"point\",\"id\":\"submit-btn\"}]}"
        val reply = JagChat.parseReply(json)
        assertEquals(listOf("fill", "point"), reply.ignoredDirectives)
    }

    @Test fun requestBodyHasMessage() {
        val body = JagChat.requestBody("Hello")
        assertEquals("Hello", body.getString("message"))
    }

    @Test fun requestBodyIncludesPageWhenProvided() {
        val body = JagChat.requestBody("Hello", "/admin/login")
        assertEquals("/admin/login", body.getString("page"))
    }
}
