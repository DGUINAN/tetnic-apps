package io.vogsphere.tetnic.wallet.research

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.vogsphere.tetnic.wallet.deepthink.DeepThinkWire
import io.vogsphere.tetnic.wallet.deepthink.Opening
import io.vogsphere.tetnic.wallet.ui.components.Seal
import io.vogsphere.tetnic.wallet.ui.components.plainError
import io.vogsphere.tetnic.wallet.wallet.AdminClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * What stands behind the Research page of one tetnic. It belongs to the app and not to the page: a question goes on while the person looks at
 * something else. The minds are asked for once a second, and only while a question is open.
 */
class ResearchState(override val ask: ResearchClient, private val scope: CoroutineScope, private val onBlock: (Long) -> Unit) : ResearchActions {
    var view by mutableStateOf(ResearchView()); private set
    private var asking: Job? = null
    private var choosing = HashMap<ResearchPart, Job>()

    private fun deep(change: DeepView.() -> DeepView) { view = view.copy(deep = view.deep.change()) }
    private fun group(part: ResearchPart, change: GroupView.() -> GroupView) {
        view = if (part == ResearchPart.Memory) view.copy(memory = view.memory.change()) else view.copy(consensus = view.consensus.change())
    }
    private suspend fun <T> read(what: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try { Result.success(what()) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }
    private fun says(t: Throwable) = plainError(t as? Exception ?: Exception(t))

    /** Read again what the page shows. Called whenever it is opened. */
    override fun again() {
        scope.launch {
            read { ask.decisions() }.onSuccess { all ->
                for (part in listOf(ResearchPart.Memory, ResearchPart.Consensus)) {
                    val rows = ResearchWire.shown(all, part == ResearchPart.Memory)
                    val was = (if (part == ResearchPart.Memory) view.memory else view.consensus).chosen
                    group(part) { copy(rows = rows, error = null) }
                    if (rows.none { it.key == was?.key }) (rows.firstOrNull { !it.open } ?: rows.firstOrNull())?.let { choose(part, it) }
                }
            }.onFailure { for (part in listOf(ResearchPart.Memory, ResearchPart.Consensus)) group(part) { copy(error = says(it)) } }
        }
        scope.launch {
            read { ask.models() }.onSuccess { m -> deep { copy(models = m, model = if (model in m) model else m.firstOrNull { "jag" !in it.lowercase() } ?: m.firstOrNull() ?: "") } }
                .onFailure { deep { copy(error = says(it)) } }
            read { ask.rules() }.onSuccess { r ->
                fun now(name: String) = (r.now[name] as? Number)?.toInt()
                deep { copy(supported = true, rules = r, always = r.alwaysForThisKey, minds = minds ?: now("minds"), depth = depth ?: now("depth"), minutes = minutes ?: now("minutes")) }
            }.onFailure { if ((it as? AdminClient.Refused)?.status == 404) deep { copy(supported = false) } }
            if (asking?.isActive != true) read { DeepThinkWire.parse(ask.live()) }.onSuccess { l -> deep { copy(seatsFree = l.seatsFree, seatsTotal = l.seatsTotal) } }
        }
    }

    // ---- what the group signed ----------------------------------------------------------------------------------------------

    override fun choose(part: ResearchPart, what: Decision) {
        choosing[part]?.cancel()
        group(part) { copy(chosen = what, words = null, seal = null, partOfBlock = null, proposedIn = null, decidedIn = null, noProof = ResearchWords.READING_BLOCKS) }
        choosing[part] = scope.launch {
            read {
                if (what.kind != "memory" || what.id.isBlank()) Found(what.block?.takeIf { !what.open }?.let { ResearchWire.signed(ask.blockBody(it)) })
                else {
                    val at = ResearchWire.place(ask.memoryBody(what.id))
                    Found(at.decided?.let { ResearchWire.signed(ask.blockBody(it), at.ordinal) }, at)
                }
            }.onSuccess { f ->
                val b = f.block; val at = f.at
                group(part) {
                    copy(words = at?.text?.let { ResearchWire.withoutTitle(it, what.what) }, proposedIn = at?.proposed, decidedIn = b?.epoch, seal = b?.seal, partOfBlock = b?.part,
                        noProof = if (b != null) "The block carries no signature that could be read." else if (at?.proposed != null) ResearchWords.proposedOnly(at.proposed) else ResearchWords.NOT_ON_THIS_TETNIC)
                }
            }.onFailure { group(part) { copy(noProof = ResearchWords.BLOCKS_UNREADABLE) } }
        }
    }
    private class Found(val block: SignedBlock?, val at: Place? = null)
    override fun block(epoch: Long) = onBlock(epoch)

    // ---- deep thinking -------------------------------------------------------------------------------------------------------

    override fun model(name: String) = deep { copy(model = name) }
    override fun deep(on: Boolean) = deep { copy(on = on) }
    override fun minds(n: Int) = deep { copy(minds = n) }
    override fun depth(n: Int) = deep { copy(depth = n) }
    override fun minutes(n: Int) = deep { copy(minutes = n) }
    override fun always(on: Boolean) {
        val was = view.deep.always
        deep { copy(always = on) }
        scope.launch { read { ask.setAlways(on) }.onFailure { deep { copy(always = was, error = says(it)) } } }
    }

    override fun ask(question: String) {
        if (asking?.isActive == true) return
        val v = view.deep
        deep { copy(talk = talk + Talk(true, question), asking = true, error = null, shown = emptyList(), open = false, took = null) }
        asking = scope.launch {
            val stream = ask.question(v.model, view.deep.talk.filter { !it.failed }, if (v.on) deepThinkingField(true, v.minds, v.depth, v.minutes) else "false")
            val watch = launch { watch(stream) }; val from = System.nanoTime(); var took = 0L
            try {
                val answer = withContext(Dispatchers.IO) { stream.read() }
                took = (System.nanoTime() - from + 999_999_999) / 1_000_000_000
                deep { copy(talk = talk + if (answer.isBlank()) Talk(false, "The model gave no answer.", failed = true) else Talk(false, answer)) }
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { deep { copy(error = says(e)) } }
            finally { watch.cancel(); deep { copy(asking = false, open = false) } }
            stream.deepId?.let { finished(it, stream.written, took) }
        }.also { job -> job.invokeOnCompletion { if (it is CancellationException) { closing?.invoke(); closing = null } } }
    }
    private var closing: (() -> Unit)? = null

    override fun stop() { asking?.cancel(); deep { copy(asking = false, open = false, shown = shown.map { if (it.writing) it.copy(state = "failed") else it }) } }

    /** Looks once a second how far the minds are. A rate is the difference of two looks. */
    private suspend fun watch(stream: ResearchClient.Question) {
        closing = { Thread { stream.close() }.start() }
        val rates = HashMap<Int, MutableList<Double>>(); var before: Opening? = null; var at = 0L
        while (true) {
            delay(1_000)
            val id = stream.deepId ?: continue
            val live = read { DeepThinkWire.parse(ask.live()) }.getOrNull() ?: continue
            val o = live.openings.firstOrNull { it.id == id } ?: continue
            val was = before; val dt = (live.now - at) / 1000.0
            if (was != null && dt > 0) for (m in o.minds) rates.getOrPut(m.number) { mutableListOf() }.add(maxOf(0L, m.tokens - (was.minds.firstOrNull { it.number == m.number }?.tokens ?: 0L)) / dt)
            before = o; at = live.now
            deep { copy(open = o.open, seatsFree = live.seatsFree, seatsTotal = live.seatsTotal, shown = o.minds.map { m ->
                MindView(m.number, m.role, m.state.name.lowercase(), m.words, m.tokens, if (o.started > 0) (live.now - o.started) / 1000 else null, rates[m.number]?.toList().orEmpty()) }) }
        }
    }

    /** It is over: the same minds with everything they thought, and the numbers. */
    private suspend fun finished(id: String, written: Long?, seconds: Long) {
        val log = read { DeepThinkLog.of(ask.log(id)) }.getOrNull() ?: return
        val seen = view.deep.shown.associateBy { it.number }
        val lead = seen[1] ?: MindView(1, state = "done")
        val others = log.minds.filter { it.number != 1 }.sumOf { it.tokens }
        // The time of the whole answer, as the portal shows it: the lead still writes after the other minds have ended.
        deep { copy(took = seconds.takeIf { it > 0 },
            shown = listOf(lead.copy(state = "done", seconds = null, tokens = leadTokens(written, others))) + log.minds.filter { it.number != 1 }.map { m -> MindView(m.number, m.role, m.state, m.words, m.tokens, m.seconds(log.now), seen[m.number]?.rates.orEmpty(), m) }) }
        read { DeepThinkWire.parse(ask.live()) }.onSuccess { l -> deep { copy(seatsFree = l.seatsFree, seatsTotal = l.seatsTotal) } }
    }
}

/** Where a memory stands on the chain, and what it says. */
data class Place(val proposed: Long?, val decided: Long?, val ordinal: Int?, val text: String?)

/** A block as it was signed. [part]: whether the path of the asked entry reaches the signed root; null when it was not checked. */
data class SignedBlock(val epoch: Long, val seal: Seal?, val part: Boolean?)
