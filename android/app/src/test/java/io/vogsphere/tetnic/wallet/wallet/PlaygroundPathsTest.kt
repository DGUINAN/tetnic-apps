package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaygroundPathsTest {
    @Test
    fun listIsABareGet() {
        assertEquals("/v1/playground/list", PlaygroundPaths.LIST)
    }

    @Test
    fun parkCarriesModelAndName() {
        assertEquals("/v1/playground/park?model=qwen4&name=my+chat", PlaygroundPaths.park("qwen4", "my chat"))
    }

    @Test
    fun unparkCarriesTheSessionId() {
        assertEquals("/v1/playground/unpark?session=playground-x", PlaygroundPaths.unpark("playground-x"))
    }

    @Test
    fun parkEncodesSpacesInBothParameters() {
        assertEquals(
            "/v1/playground/park?model=qwen+4&name=my+resident",
            PlaygroundPaths.park("qwen 4", "my resident"),
        )
    }
}