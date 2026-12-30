package io.vogsphere.tetnic.wallet.ui

import io.vogsphere.tetnic.wallet.ui.components.Markdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownLinksTest {
    private val id = "c76da56aef0123456789c76da56aef0123456789c76da56aef0123456789abcd"
    private fun links(s: String) = Markdown.inline(s).filter { it.link != null }.map { it.text to it.link }

    @Test fun `every way a link is written`() {
        assertEquals(listOf("The keys" to "memory://$id"), links("see [The keys](memory://$id)."))
        assertEquals(listOf("memory c76da56aef" to "memory://g1/4/$id"), links("see memory://g1/4/$id, please"))
        assertEquals(listOf("memory c76da56aef" to "memory://$id"), links("`memory://$id`"))
        assertEquals(listOf("example.org/a" to "https://example.org/a"), links("at https://example.org/a."))
    }

    @Test fun `what cannot be opened stays text`() {
        assertEquals(emptyList<Any>(), links("[x](javascript:alert(1)) [y](file:///etc/passwd) `code` intent://a hhttps"))
        assertNull(Markdown.memoryOf("https://example.org/$id")); assertEquals(id, Markdown.memoryOf("memory://g1/4/$id"))
    }
}
