package io.vogsphere.tetnic.wallet.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentToUseTest {
    @Test fun keepsTheChosenAgent() = assertEquals("b", agentToUse("b", listOf("a", "b")))
    @Test fun takesTheFirstWhenTheChosenOneIsNotHere() = assertEquals("a", agentToUse("x", listOf("a", "b")))
    @Test fun keepsItWhileTheListIsRead() = assertEquals("b", agentToUse("b", emptyList()))
    @Test fun nothingChosenYet() = assertEquals("a", agentToUse("", listOf("a")))
}
