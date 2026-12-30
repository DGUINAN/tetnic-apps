package io.vogsphere.tetnic.wallet.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.vogsphere.tetnic.wallet.research.*
import io.vogsphere.tetnic.wallet.ui.components.Seal
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import io.vogsphere.tetnic.wallet.ui.theme.TetTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/** Pictures of the Research page with made up answers, in the widths of a phone, a folding phone and a narrow phone. For looking at, they judge nothing. */
@RunWith(AndroidJUnit4::class)
class ResearchPicturesTest {
    @get:Rule val rule = createComposeRule()

    private val roles = listOf("", "Argue for the best answer you can find.", "Find what is wrong with the obvious answer.", "Check every number again.")
    private fun rate(n: Int) = List(40) { i -> 22.0 + 9 * kotlin.math.sin(i / (3.0 + n)) + n * 4 }
    private fun log(n: Int) = LogMind(n, 1, roles[n - 1], "done", "", 2104L * n, 1, 1_000, 94_000, "Four harbours are enough; the fifth only moves the boats.", "I counted the routes twice and both ways give the same number.", 82, null,
        listOf(LogLine("thinks", 2_000, "First the routes. Every harbour has two, and the two in the north share one. " .repeat(4)), LogLine("says", 60_000, "Four harbours are enough.")))
    private val rules = DeepThinkRules(2..4, 1..3, 1..60, mapOf("minds" to 3, "depth" to 1, "minutes" to 10), false)
    private val ready = DeepView(supported = true, models = listOf("garkbit", "marvin"), model = "garkbit", minds = 3, depth = 1, minutes = 10, rules = rules, always = false, seatsFree = 6, seatsTotal = 8)
    private val question = "How many harbours does the island need, if every boat may wait one hour at most?"
    private val thinking = ready.copy(talk = listOf(Talk(true, question)), asking = true, open = true, seatsFree = 3, shown = listOf(
        MindView(1, state = "waiting", tokens = 310, seconds = 41, rates = List(40) { 0.0 }),
        MindView(2, roles[1], "thinking", "so with four harbours the longest wait is 52 minutes, which is below", 1204, 41, rate(2)),
        MindView(3, roles[2], "thinking", "but the northern pair shares a route, and in a storm", 988, 41, rate(3)),
        MindView(4, roles[3], "done", "", 640, 33, rate(4), log(4))))
    private val done = ready.copy(talk = listOf(Talk(true, question), Talk(false, "**Four.** The longest wait is then 52 minutes. A fifth harbour only moves boats from one quay to the next.")), took = 96,
        shown = listOf(MindView(1, state = "done", tokens = 812, rates = rate(1))) + (2..4).map { MindView(it, roles[it - 1], "done", "", 2104L * it, 93, rate(it), log(it)) })
    private val rows = listOf(
        Decision("memory", "The group keeps its backups in two places", "garkbit@tetnic", 41, "a1", false, "2026-12-20T06:00:00Z"),
        Decision("memory", "", "", 47, "a2", true, "2026-12-20T08:20:00Z"),
        Decision("memory", "Every release is built twice and compared", "marvin@tetnic", 38, "a3", false, "2026-12-19T11:00:00Z"))
    private val memory = GroupView(rows, null, rows[0], "One copy stays with the group, the other with a member in another town. Whoever changes this rule writes a new memory that names this one.",
        Seal(listOf(0, 1, 3), 5, 3, true), true, 40, 41)
    private val other = listOf(Decision("proposal", "The price of one reading at night", "prax@tetnic", 52, "b1", false, "2026-12-20T07:00:00Z"), Decision("currency", "A new currency, HARBOUR", "marvin@tetnic", 44, "b2", false, "2026-12-18T07:00:00Z")) + rows
    private val consensus = GroupView(other, null, other[0], null, Seal(listOf(0, 1, 4), 5, 3, true), null, null, 52)

    private fun shoot(name: String, wide: Dp, high: Dp, part: ResearchPart, v: ResearchView) {
        rule.setContent { TetTheme { Box(Modifier.width(wide).height(high).background(Tet.Bg)) { ResearchScreen(v, part, {}, object : ResearchActions {}, onBack = {}) } } }
        rule.waitForIdle()
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "research-pictures").apply { mkdirs() }
        val b = rule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val all = ResearchView(thinking, memory, consensus)

    @Test fun emptyPhone() = shoot("01-deep-empty-411", 411.dp, 1500.dp, ResearchPart.Deep, all.copy(deep = ready))
    @Test fun thinkingPhone() = shoot("02-deep-thinking-411", 411.dp, 1500.dp, ResearchPart.Deep, all)
    @Test fun donePhone() = shoot("03-deep-done-411", 411.dp, 1500.dp, ResearchPart.Deep, all.copy(deep = done))
    @Test fun thinkingWide() = shoot("04-deep-thinking-721", 721.dp, 1100.dp, ResearchPart.Deep, all)
    @Test fun memoryPhone() = shoot("05-memory-411", 411.dp, 1500.dp, ResearchPart.Memory, all)
    @Test fun memoryWide() = shoot("06-memory-721", 721.dp, 1100.dp, ResearchPart.Memory, all)
    @Test fun consensusPhone() = shoot("07-consensus-411", 411.dp, 1500.dp, ResearchPart.Consensus, all)
    @Test fun consensusWide() = shoot("08-consensus-721", 721.dp, 1100.dp, ResearchPart.Consensus, all)
    @Test fun thinkingNarrow() = shoot("09-deep-thinking-360", 360.dp, 1500.dp, ResearchPart.Deep, all)
    @Test fun nothingYet() = shoot("10-memory-empty-411", 411.dp, 900.dp, ResearchPart.Memory, ResearchView(memory = GroupView(emptyList())))
}
