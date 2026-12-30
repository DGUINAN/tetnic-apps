package io.vogsphere.tetnic.wallet.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.vogsphere.tetnic.wallet.wallet.Answer
import io.vogsphere.tetnic.wallet.wallet.ChartSeries
import io.vogsphere.tetnic.wallet.wallet.Fleet
import io.vogsphere.tetnic.wallet.wallet.FleetRange
import io.vogsphere.tetnic.wallet.wallet.FleetSummary
import io.vogsphere.tetnic.wallet.wallet.FleetWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** One tetnic the page asks. `admin` is the right the key has on that tetnic: without it there is no machine row. */
data class FleetTarget(
        val entry: String,
        val url: String,
        val token: String,
        val name: String,
        val group: String,
        val host: String,
        val admin: Boolean)

/**
 * The wire, so the state can be tested without a network. Returns the series of one tetnic for one window, asked
 * with the key that belongs to that tetnic (R6: no tetnic learns what the person has elsewhere).
 */
fun interface SeriesFetcher
{
    /** Blocking on purpose: the wire is a socket, and `runInterruptible` is what makes its limit real (Claude, 12-20). */
    fun fetch(target: FleetTarget, window: FleetWindow): List<ChartSeries>
}

/**
 * My machines: the answers of a whole fleet.
 *
 * R7, the rule that shapes this file: one slow machine does not hold up the page. Every tetnic is asked at the same
 * time, each answer is drawn when it comes, and the last answers are kept on the phone and shown at once with their
 * age. The limit is 8 seconds per tetnic (the document's), and a tetnic that does not answer keeps its row, marked
 * (R2) — the sums then say how many machines they are made of.
 *
 * Nothing runs in the background: the page refreshes while it is open, every 60 seconds, because the member's store
 * writes one row a minute.
 */
class FleetState(private val fetch: SeriesFetcher)
{
    /** The last answer of each entry, kept across refreshes so a slow machine never blanks the page (R7). */
    val answers = mutableStateMapOf<String, Answer>()

    var summary by mutableStateOf<FleetSummary?>(null); private set
    var window by mutableStateOf<FleetWindow?>(null); private set
    var refreshing by mutableStateOf(false); private set

    /** The tetnics asked in the last refresh, in the order they answered — for the "asked 6 of 7" line. */
    var asked by mutableStateOf(0); private set
    var answered by mutableStateOf(0); private set

    /** The limit the document sets: 8 seconds for one machine, and the page moves on. */
    var timeoutMillis: Long = 8_000L

    /** How old the newest answer of one entry is, in seconds; null when it never answered. */
    fun ageOf(entry: String, nowSeconds: Long): Long? = answers[entry]?.at?.let { nowSeconds - it }

    /**
     * Ask every administrator's tetnic at once. `targets` is the person's whole list; the ones whose key has no
     * administrator right are not asked at all — the view does not exist for them.
     */
    suspend fun refresh(targets: List<FleetTarget>, range: FleetRange, nowSeconds: Long)
    {
        val askedFor = targets.filter { it.admin }
        val w = FleetWindow.of(range, nowSeconds)
        window = w
        refreshing = true
        asked = askedFor.size
        answered = 0
        // R7/R2: every row exists from the first moment, marked "asking", so the total is right at once and the page
        // does not count up 1, 2, 3 as answers arrive (Claude, 2026-12-20).
        for (t in askedFor) answers.putIfAbsent(t.entry, Answer(t.entry, t.host, t.name, t.group, emptyList(), 0L, reached = false))
        summary = Fleet.machines(answers.values.toList(), w, nowSeconds)
        try {
            coroutineScope {
                for (t in askedFor) launch {
                    // The limit has to hold against a real socket. `withTimeoutOrNull` around `withContext(IO)` waits
                    // for the blocking call to return, so 8 seconds did not hold with the network code (Claude,
                    // 2026-12-20). `runInterruptible` makes it cancellable; the client also sets its own connect and
                    // read limits, and a cancellation of the page is never swallowed as "no answer".
                    val fresh = try
                    {
                        withTimeout(timeoutMillis) {
                            kotlinx.coroutines.runInterruptible(Dispatchers.IO) { fetch.fetch(t, w) }
                        }.let { Answer(t.entry, t.host, t.name, t.group, it, nowSeconds, reached = true) }
                    }
                    catch (to: kotlinx.coroutines.TimeoutCancellationException) { null }
                    catch (ce: kotlinx.coroutines.CancellationException) { throw ce }
                    catch (t: Throwable) { null }
                    val kept = answers[t.entry]
                    answers[t.entry] = fresh
                            // R7: the last answer stays on screen, with its age, when this one did not arrive.
                            ?: kept?.copy(reached = false)
                            // R2: a machine never seen keeps its row, marked not reached.
                            ?: Answer(t.entry, t.host, t.name, t.group, emptyList(), 0L, reached = false)
                    if (fresh != null) answered++
                    // Each answer is drawn when it comes, not when the last machine finishes (R7).
                    summary = Fleet.machines(answers.values.toList(), w, nowSeconds)
                }
            }
        } finally {
            refreshing = false
        }
    }
}
