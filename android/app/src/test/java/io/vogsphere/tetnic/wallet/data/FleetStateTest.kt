package io.vogsphere.tetnic.wallet.data

import io.vogsphere.tetnic.wallet.wallet.ChartPoint
import io.vogsphere.tetnic.wallet.wallet.ChartSeries
import io.vogsphere.tetnic.wallet.wallet.Fleet
import io.vogsphere.tetnic.wallet.wallet.FleetRange
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * R7 is the rule this file exists for: one slow machine does not hold up the page. The tests plant a machine that
 * never answers, and check that the page still stands, that the last answer is kept with its age, and that the
 * machines are asked at the same time and not one after the other.
 */
class FleetStateTest
{
    private val t0 = 1_767_000_000L
    private val range = FleetRange.SixHours

    private fun target(entry: String, host: String = entry, admin: Boolean = true) =
            FleetTarget(entry, "https://$host:40001", "token-$entry", entry, "HOME", host, admin)

    private fun series(v: Double) = listOf(ChartSeries("live/calls", "calls", 300L, listOf(ChartPoint(t0, v))))

    @Test fun everyMachineIsAskedAtTheSameTime() = runBlocking {
        val two = CountDownLatch(2)
        val state = FleetState(SeriesFetcher { _, _ ->
            // A fetch that only succeeds when both are in flight: asked one after the other, it throws, so a
            // serial implementation cannot pass this test by being slow.
            two.countDown()
            if (!two.await(4, TimeUnit.SECONDS)) throw java.io.IOException("not asked at the same time")
            series(1.0)
        })
        state.refresh(listOf(target("a"), target("b")), range, t0)
        assertEquals("both answered, so both were in flight together", 2, state.answered)
        assertEquals(2, state.summary?.counted ?: 0)
    }

    @Test fun oneMachineThatNeverAnswersDoesNotHoldUpThePage() = runBlocking {
        // A fetch that really blocks a thread, the way a socket does: a suspending fake cannot test the limit.
        val state = FleetState(SeriesFetcher { t, _ ->
            if (t.entry == "slow") Thread.sleep(30_000)
            series(1.0)
        })
        state.timeoutMillis = 300L
        state.refresh(listOf(target("fast"), target("slow")), range, t0)
        val s = state.summary
        assertNotNull("the page stands", s)
        assertEquals("the sums are made of the one that answered", 1, s!!.counted)
        assertEquals("the slow one keeps its row, named", listOf("slow"), s.missing)
        assertFalse("and the page is not refreshing any more", state.refreshing)
        assertTrue(Fleet.countedWords(s).contains("1 of 2"))
    }

    @Test fun theLastAnswerIsKeptWithItsAgeWhenTheNextOneFails() = runBlocking {
        var fail = false
        val state = FleetState(SeriesFetcher { _, _ -> if (fail) throw java.io.IOException("no route") else series(7.0) })
        state.refresh(listOf(target("a")), range, t0)
        assertEquals(1, state.answers["a"]?.curves?.size ?: 0)
        assertEquals("the answer is stamped with its own time", t0, state.answers["a"]?.at)

        fail = true
        state.refresh(listOf(target("a")), range, t0 + 600)
        val kept = state.answers["a"]!!
        assertFalse("this round did not reach it", kept.reached)
        assertEquals("the curves of the last good answer are still there", 1, kept.curves.size)
        assertEquals("with its age, so the page can say 10 minutes old",
                600L, state.ageOf("a", t0 + 600))
        assertEquals("and the sums still count it as missing", 0, state.summary?.counted)
    }

    @Test fun aKeyWithoutTheAdministratorRightIsNotAskedAtAll() = runBlocking {
        val askedFor = mutableListOf<String>()
        val state = FleetState(SeriesFetcher { t, _ -> askedFor.add(t.entry); series(1.0) })
        state.refresh(listOf(target("admin"), target("plain", admin = false)), range, t0)
        assertEquals(listOf("admin"), askedFor)
        assertEquals(1, state.asked)
    }

    @Test fun theLimitHoldsAgainstAFetchThatReallyBlocks()
    {
        val state = FleetState(SeriesFetcher { _, _ -> Thread.sleep(30_000); series(1.0) })
        state.timeoutMillis = 400L
        val started = System.nanoTime()
        // The page is closed when the composable goes away: the refresh is cancelled, exactly as on a phone.
        runBlocking { val job = launch { state.refresh(listOf(target("stuck")), range, t0) }; kotlinx.coroutines.delay(1_500); job.cancelAndJoin() }
        val tookSeconds = (System.nanoTime() - started) / 1_000_000_000
        assertTrue("the 8-second rule is a rule, not a wish: it took ${tookSeconds}s", tookSeconds < 5)
        assertEquals("the row is there, marked, not hanging the page", 1, state.summary?.total)
        assertEquals("and it was never counted as an answer", 0, state.summary?.counted)
    }

    @Test fun everyRowExistsFromTheFirstMoment()
    {
        val gate = java.util.concurrent.CountDownLatch(1)
        val state = FleetState(SeriesFetcher { _, _ -> gate.await(5, TimeUnit.SECONDS); series(1.0) })
        val three = listOf(target("a"), target("b"), target("c"))
        runBlocking {
            val job = launch { state.refresh(three, range, t0) }
            // The rows are there before a single answer has arrived, so the total never counts up 1, 2, 3.
            kotlinx.coroutines.delay(300)
            assertEquals(3, state.summary?.total ?: 0)
            assertEquals("none counted yet", 0, state.summary?.counted ?: -1)
            gate.countDown()
            job.join()
        }
        assertEquals(3, state.summary?.counted)
    }
}
