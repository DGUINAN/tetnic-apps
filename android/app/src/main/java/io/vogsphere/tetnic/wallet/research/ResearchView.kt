package io.vogsphere.tetnic.wallet.research

import io.vogsphere.tetnic.wallet.ui.components.Seal

/** The three parts of the Research page. */
enum class ResearchPart(val label: String, val short: String) {
    Deep("Deep thinking", "Thinking"), Improbability("Improbability runner", "Improbability"),
    Memory("Blockchain memory", "Memory"), Consensus("AI consensus", "Consensus")
}

/** Everything the Research page shows. The page only draws it; whoever reads the tetnic fills it. Null is "not known", never a zero. */
data class ResearchView(val deep: DeepView = DeepView(), val memory: GroupView = GroupView(), val consensus: GroupView = GroupView())

/** One list of what the group signed, with one thing chosen from it beside its proof. */
data class GroupView(
    val rows: List<Decision>? = null,       // null: still being read
    val error: String? = null,              // why the list is not there
    val chosen: Decision? = null,
    val words: String? = null,              // what the chosen memory says, without its title
    val seal: Seal? = null,                 // who signed the block of the decision
    val partOfBlock: Boolean? = null,       // null: not checked
    val proposedIn: Long? = null,
    val decidedIn: Long? = null,
    val noProof: String = ResearchWords.NO_PROOF_YET,   // said where [seal] is missing
)

/** One thing said in the chat of the page. */
data class Talk(val mine: Boolean, val text: String, val failed: Boolean = false)

/** One mind as the page shows it, whether it comes from the running answer or from the log. Number 1 leads and waits. */
data class MindView(
    val number: Int,
    val role: String = "",
    val state: String = "thinking",         // waiting, thinking, method, done, failed
    val words: String = "",
    val tokens: Long = 0,
    val seconds: Long? = null,
    val rates: List<Double> = emptyList(),  // tokens per second, one for each look, the newest last
    val log: LogMind? = null,
) {
    val writing: Boolean get() = state != "done" && state != "failed"
}

data class DeepView(
    val supported: Boolean? = null,         // false only when the tetnic said that it cannot
    val models: List<String> = emptyList(),
    val model: String = "",
    val on: Boolean = true,
    val minds: Int? = null, val depth: Int? = null, val minutes: Int? = null,
    val rules: DeepThinkRules? = null,
    val always: Boolean? = null,
    val talk: List<Talk> = emptyList(),
    val asking: Boolean = false,
    val open: Boolean = false,              // the minds are apart now
    val shown: List<MindView> = emptyList(),
    val took: Long? = null,                 // seconds of the last one, once it is over
    val seatsFree: Int? = null, val seatsTotal: Int? = null,
    val error: String? = null,
)

/** What was said before the minds that are on the page now: everything but their own answer, which stands below them. Earlier answers stay. */
internal fun DeepView.before(): List<Talk> = if (shown.isEmpty() || talk.lastOrNull()?.mine != false) talk else talk.dropLast(1)
/** The answer of the minds on the page, once it is there. */
internal fun DeepView.answer(): Talk? = talk.lastOrNull()?.takeIf { shown.isNotEmpty() && !it.mine }
/** What the lead wrote: the whole answer without the other minds; 0 when the tetnic did not say how much the whole was. */
internal fun leadTokens(written: Long?, others: Long): Long = if (written == null) 0 else maxOf(0L, written - others)

/** What a person can do on the page. */
interface ResearchActions {
    /** The door of the tetnic this page belongs to, for a page that reads one document of its own. */
    val ask: ResearchClient
    fun choose(part: ResearchPart, what: Decision) {}
    fun again() {}
    fun ask(question: String) {}
    fun stop() {}
    fun model(name: String) {}
    fun deep(on: Boolean) {}
    fun minds(n: Int) {}
    fun depth(n: Int) {}
    fun minutes(n: Int) {}
    fun always(on: Boolean) {}
    fun block(epoch: Long) {}
}
