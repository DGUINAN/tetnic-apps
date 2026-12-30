package io.vogsphere.tetnic.wallet.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

/** The seats as `GET /status.json` answers them: an id, a touch, and no name to invent. */
class StatusSeatsTest
{
    private val answer = """
      {"members":[
        {"id":"0123456789abcdef","self":true,"in_touch":true,"epochs_behind":0},
        {"id":"fedcba9876543210","self":false,"in_touch":true,"epochs_behind":3},
        {"id":"aabbccddeeff0011","self":false,"in_touch":false}]}"""

    @Test fun theSeatsAreReadAsTheTetnicWritesThem()
    {
        val seats = Status.seats(answer)
        assertEquals(3, seats.size)
        assertEquals("0123456789 · in touch", seats[0].words())
        assertEquals("a seat behind says so", "fedcba9876 · in touch · 3 epochs behind", seats[1].words())
        assertEquals("a seat not in touch says that", "aabbccddee · not in touch", seats[2].words())
    }

    @Test fun theMissingAreNamedByIdBecauseThereIsNoName()
    {
        assertEquals("2 of 3 seats in touch — not in touch: aabbccddee", Status.countedWords(Status.seats(answer)))
    }

    @Test fun aSeatWithNoReachFieldIsAGapNotOffline()
    {
        // VogonStatus: the two fields are absent when the context has no p2p. Absent is not "not in touch".
        val seats = Status.seats("""{"members":[{"id":"xyz","self":true}]}""")
        assertEquals(null, seats[0].inTouch)
        assertEquals("xyz · this tetnic · reach not reported", seats[0].words())
        assertEquals("0 of 1 seats in touch — reach not reported: xyz", Status.countedWords(seats))
    }

    @Test fun aTetnicThatAnswersNothingHasNoSeats()
    {
        assertEquals(emptyList<Seat>(), Status.seats("""{"status":"ok"}"""))
        assertEquals(emptyList<Seat>(), Status.seats("not json"))
        assertEquals("0 of 0 seats in touch", Status.countedWords(emptyList()))
    }
}
