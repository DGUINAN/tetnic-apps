package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.wallet.AdminClient
import io.vogsphere.tetnic.wallet.wallet.PeopleChat
import io.vogsphere.tetnic.wallet.wallet.PeopleClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleChatTest {
    // Answers of /api/tetnic/chat/ as ChatRoutes writes them.
    private val rooms = """{"rooms":[
      {"room":"0123456789abcdef","name":"","created":1797480000000,"count":3,"members":[{"name":"Ada","kind":"key","by":"aaaaaaaaaaaa","me":true,"here":true,"address":"TETadaAddress"},{"name":"Bob","kind":"key","by":"bbbbbbbbbbbb","me":false,"here":true}],
       "last":{"n":3,"id":"x-00000001","from":"Bob","kind":"request","text":"for the coffee","at":1797480300000,"amount":7000000000,"by":"bbbbbbbbbbbb","mine":false,"paid":false}},
      {"room":"fedcba9876543210","name":"","created":1797470000000,"count":0,"members":[{"name":"Ada","kind":"key","by":"aaaaaaaaaaaa","me":true,"here":true}],"invite":"ABCDEFGH2345"}]}"""
    private val read = """{"room":"0123456789abcdef","name":"","count":3,"members":[{"name":"Ada","by":"aaaaaaaaaaaa","me":true,"here":true},{"name":"Bob","by":"bbbbbbbbbbbb","me":false,"here":false}],
      "messages":[{"n":1,"id":"a-00000001","from":"Ada","kind":"message","text":"hello","at":1797480100000,"by":"aaaaaaaaaaaa","mine":true},
        {"n":2,"id":"a-00000002","from":"Ada","kind":"payment","text":"","at":1797480200000,"amount":12500000000,"state":"sent","by":"aaaaaaaaaaaa","mine":true},
        {"n":3,"id":"x-00000001","from":"Bob","kind":"request","text":"for the coffee","at":1797480300000,"amount":7000000000,"by":"bbbbbbbbbbbb","mine":false,"paid":true}],"next":3}"""

    @Test fun roomsAndMessages() {
        val (talk, waiting) = PeopleChat.parseRooms(rooms)
        assertEquals("Bob", PeopleChat.title(talk)); assertEquals("asks for 7 coins", PeopleChat.lastLine(talk))
        assertEquals("TETadaAddress", talk.me!!.address); assertNull(talk.others.single().address)
        assertEquals("Waiting for somebody to join", PeopleChat.title(waiting)); assertEquals("ABCDEFGH2345", waiting.invite); assertEquals("Send the invite to the other", PeopleChat.lastLine(waiting))

        val room = PeopleChat.parseRoom(read)
        assertEquals(listOf(1L, 2L, 3L), room.messages.map { it.n }); assertEquals(3L, room.next)
        val (hello, payment, request) = room.messages
        assertEquals("message", hello.kind); assertTrue(hello.mine); assertNull(hello.amount)
        assertEquals(12_500_000_000L, payment.amount); assertEquals("sent 12.5 coins", PeopleChat.oneLine(payment)); assertEquals("sent, the group has not answered yet", PeopleChat.stateWords(payment))
        assertTrue(request.paid); assertFalse(request.mine); assertEquals("Bob", request.from)
        assertEquals("Only you", PeopleChat.title(room))       // the other has left
        assertEquals("in block 41", PeopleChat.stateWords(payment.copy(state = "paid", block = 41))); assertEquals("arrived", PeopleChat.stateWords(payment.copy(state = "paid")))
        assertEquals("was never made", PeopleChat.stateWords(payment.copy(state = "never")))
        assertEquals("1000", PeopleChat.coins(1_000_000_000_000L)); assertEquals("0.000000001", PeopleChat.coins(1L)); assertEquals("?", PeopleChat.coins(null))
    }

    @Test fun invites() {
        assertEquals("tetnic:chat/ABCDEFGH2345", PeopleChat.inviteLink("ABCDEFGH2345"))
        assertEquals("ABCDEFGH2345", PeopleChat.inviteOf("tetnic:chat/ABCDEFGH2345")); assertEquals("ABCDEFGH2345", PeopleChat.inviteOf("  abcd-efgh 2345 "))
        assertEquals("ABCDEFGH2345", PeopleChat.inviteOf("tetnic:chat/abcdefgh2345?x=1"))
        assertNull(PeopleChat.inviteOf("ABCDEFGH234")); assertNull(PeopleChat.inviteOf("tetnic:pay/ABCDEFGH2345XYZ")); assertNull(PeopleChat.inviteOf("ABCDEFGH234O")); assertNull(PeopleChat.inviteOf(""))
    }

    @Test fun readingOn() {
        val had = PeopleChat.parseRoom(read).messages
        assertEquals("a payment that is only sent is read again", 1L, PeopleChat.since(had))
        val settled = had[1].copy(state = "paid", block = 41)
        val now = PeopleChat.merge(had, listOf(settled, had[2].copy(n = 4, id = "x-00000002")))
        assertEquals(listOf(1L, 2L, 3L, 4L), now.map { it.n }); assertEquals("paid", now[1].state)
        assertEquals(4L, PeopleChat.since(now)); assertEquals(0L, PeopleChat.since(emptyList()))
        assertEquals("a request that is not paid is read again", 2L, PeopleChat.since(now.map { if (it.n == 3L) it.copy(paid = false) else it }))
        val long = (1L..80L).map { now[0].copy(n = it) }
        assertEquals("but not one from long ago", 80L, PeopleChat.since(listOf(now[2].copy(n = 0, paid = false)) + long))
        assertTrue(PeopleChat.newId().matches(Regex("[A-Za-z0-9._-]{8,80}"))); assertFalse(PeopleChat.newId() == PeopleChat.newId())
    }

    @Test fun refusals() {
        assertEquals("The other has not shown where to receive coins yet.", PeopleClient.plain(AdminClient.Refused(409, "the other has not shown where to receive coins yet")))
        assertEquals("This tetnic has no chat between people yet.", PeopleClient.plain(AdminClient.Refused(404)))
        assertEquals("This tetnic cannot be reached.", PeopleClient.plain(java.io.IOException("timeout")))
        assertTrue("no answer: the same id again", PeopleClient.keepsId(java.io.IOException("timeout"))); assertTrue(PeopleClient.keepsId(AdminClient.Refused(504, "the group has not decided yet")))
        assertFalse("a clear no ends it", PeopleClient.keepsId(AdminClient.Refused(409, "x"))); assertFalse(PeopleClient.keepsId(AdminClient.Refused(404)))
    }

    @Test fun modelsInARoom() {
        val room = PeopleChat.parseRoom("""{"room":"0123456789abcdef","name":"","count":3,"writing":["qwen"],
          "members":[{"name":"Ada","kind":"key","by":"aaaaaaaaaaaa","me":true,"here":true},{"name":"Bob","kind":"key","by":"bbbbbbbbbbbb","me":false,"here":true},
            {"name":"qwen","kind":"model","by":"model:1a2b3c","me":false,"here":true,"model":"qwen","pays":false,"added_by":"Bob"},
            {"name":"old","kind":"model","by":"model:ffffff","me":false,"here":false,"model":"old","pays":true,"added_by":"Ada"}],
          "messages":[{"n":1,"id":"a-00000001","from":"Ada","kind":"message","text":"@qwen hello","at":1,"by":"aaaaaaaaaaaa","mine":true},
            {"n":2,"id":"turn-1-model1a2b3c","from":"qwen","kind":"message","text":"Hello.","at":2,"by":"model:1a2b3c","mine":false,"model":true},
            {"n":3,"id":"turn-2-model1a2b3c","from":"qwen","kind":"note","text":"qwen did not answer. This key is used up.","at":3,"by":"model:1a2b3c","mine":false,"model":true}],"next":3}""")
        assertEquals(listOf("Bob"), room.people.map { it.name }); assertEquals(listOf("qwen"), room.models.map { it.name })
        val model = room.models.single()
        assertTrue(model.isModel); assertEquals("Bob", model.addedBy); assertFalse(model.pays); assertEquals("model:1a2b3c", model.by)
        assertFalse(room.me!!.isModel)
        assertFalse(room.messages[0].model); assertTrue(room.messages[1].model); assertEquals("note", room.messages[2].kind)
        assertEquals("qwen is writing…", PeopleChat.writingLine(room)); assertEquals("", PeopleChat.writingLine(room.copy(writing = emptyList()))); assertEquals("", PeopleChat.writingLine(null))
        assertEquals("a, b and c are writing…", PeopleChat.writingLine(room.copy(writing = listOf("a", "b", "c"))))
        assertEquals("Bob, qwen", PeopleChat.title(room))
        val offered = PeopleChat.parseModels("""{"models":[{"id":"qwen","where":"here"},{"id":"gpt","where":"outside"},{"id":"far","where":"route"}]}""")
        assertEquals(listOf("qwen", "gpt", "far"), offered.map { it.id })
        assertEquals(listOf("on this tetnic", "an outside service", "on another tetnic"), offered.map(PeopleChat::whereWords))
        assertEquals("thinks on the tetnic Eddie", PeopleChat.whereWords(offered[2].copy(about = "thinks on the tetnic Eddie")))
        assertEquals("Ada", PeopleChat.nameFor(" Ada ", "Daniel", "x")); assertEquals("Daniel", PeopleChat.nameFor("", "Daniel", "x")); assertEquals("Daniel", PeopleChat.nameFor("", "", "Daniel on Pixel 9"))
        assertEquals("10.0.2.2:45101", PeopleChat.tetnicWord("http://10.0.2.2:45101")); assertEquals("marvin", PeopleChat.tetnicWord("https://marvin.tail1234.ts.net/")); assertEquals("", PeopleChat.tetnicWord("nonsense"))
        assertEquals(emptyList<Any>(), PeopleChat.parseModels("{}"))
    }

    @Test fun whetherAKeyMayStartIsReadAndAnOlderTetnicSaysNothing() {
        assertEquals(true, PeopleChat.parseMayStart("""{"rooms":[],"may_start":true}"""))
        assertEquals(false, PeopleChat.parseMayStart("""{"rooms":[],"may_start":false}"""))
        assertEquals(null, PeopleChat.parseMayStart("""{"rooms":[]}"""))
    }
}
