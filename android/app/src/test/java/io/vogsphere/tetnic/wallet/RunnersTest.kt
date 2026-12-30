package io.vogsphere.tetnic.wallet

import io.vogsphere.tetnic.wallet.ui.screens.conversationLine
import io.vogsphere.tetnic.wallet.ui.screens.engineMark
import io.vogsphere.tetnic.wallet.ui.screens.heardAt
import io.vogsphere.tetnic.wallet.ui.screens.engineFigures
import io.vogsphere.tetnic.wallet.ui.screens.engineLine
import io.vogsphere.tetnic.wallet.ui.screens.messageRefusal
import io.vogsphere.tetnic.wallet.ui.screens.thinksOf
import io.vogsphere.tetnic.wallet.ui.screens.inSegment
import io.vogsphere.tetnic.wallet.ui.screens.openAfterRefusal
import io.vogsphere.tetnic.wallet.ui.screens.usedLine
import io.vogsphere.tetnic.wallet.wallet.KeptBy
import io.vogsphere.tetnic.wallet.wallet.MemoryClient
import io.vogsphere.tetnic.wallet.wallet.MemoryStart
import io.vogsphere.tetnic.wallet.wallet.Payable
import io.vogsphere.tetnic.wallet.wallet.Purse
import io.vogsphere.tetnic.wallet.wallet.Runners
import io.vogsphere.tetnic.wallet.wallet.TetnicEntry
import io.vogsphere.tetnic.wallet.wallet.WalletClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Loading a key, the list of conversations and the routes, read from answers written as the tetnic's code writes them. */
class RunnersTest {
    @Test fun loaded() {
        val l = WalletClient.parseLoaded("""{"epoch":41,"balance":990000000000,"loaded":10000000000,"fresh":true,"value":12500000001}""")
        assertTrue(l.fresh); assertEquals(10_000_000_000L, l.loaded); assertEquals(12_500_000_001L, l.value)
        assertEquals(41L, l.paid.epoch); assertEquals(990_000_000_000L, l.paid.balance)
        assertEquals("12.500000001", WalletClient.coins(l.value).toPlainString())
        // The same id again: the payment is not made again and neither is the value.
        val again = WalletClient.parseLoaded("""{"epoch":null,"loaded":10000000000,"fresh":false,"value":12500000001}""")
        assertFalse(again.fresh); assertNull(again.paid.epoch); assertNull(again.paid.balance); assertEquals(12_500_000_001L, again.value)
        // An answer that does not say what the key holds is no answer: the load stays open with its number.
        assertTrue(runCatching { WalletClient.parseLoaded("""{"epoch":41,"balance":5}""") }.isFailure)
    }

    @Test fun loadRefusals() {
        assertEquals("This tetnic keeps no wallet with this address for you.", WalletClient.refusal(404, """{"error":"this tetnic keeps no wallet with this address for you"}"""))
        assertEquals("This access key comes from another group: load it at its home tetnic.", WalletClient.refusal(409, """{"error":"this access key comes from another group: load it at its home tetnic"}"""))
        assertEquals("This access key is not valid on this tetnic any more.", WalletClient.refusal(401, ""))
        // The number of a load: kept while nobody knows the end, dropped on a clear no, as it was on 409.
        assertEquals("k", openAfterRefusal(504, "k", "")); assertEquals("k", openAfterRefusal(500, "k", ""))
        assertEquals("", openAfterRefusal(503, "k", "k")); assertEquals("", openAfterRefusal(404, "k", "k")); assertEquals("", openAfterRefusal(400, "k", "k"))
        assertEquals("k", openAfterRefusal(409, "k", "k")); assertEquals("", openAfterRefusal(409, "k", ""))
    }

    @Test fun conversations() {
        val json = """{"conversations":[
            {"kind":"route","openingHash":"ab12","keyHash":"1f2e3d4c","keyName":"Phone","model":"qwen@Marvin","where":"route","firstSeenUtc":1797400000000,"lastSeenUtc":1797480000000,"answers":4,"tokensRead":12000,"tokensWritten":900,"openTurns":1,"running":true},
            {"kind":"completions","openingHash":"cd34","keyHash":"1f2e3d4c","keyName":null,"model":"qwen","where":null,"firstSeenUtc":1797400000000,"lastSeenUtc":1797470000000,"answers":0,"openTurns":0,"running":false},
            {"kind":"playground","sessionId":"s1","name":"Zaphod","model":"qwen","state":"AT_WORK","firstSeenUtc":1797400000000,"lastSeenUtc":1797480000001,"keyHash":null,"keyName":null,"running":true}]}"""
        val all = Runners.parseConversations(json)
        assertEquals(listOf("route", "completions", "playground"), all.map { it.kind })
        assertEquals("Phone", all[0].keyName); assertTrue(all[0].running); assertEquals(12000L, all[0].read); assertEquals(900L, all[0].written); assertEquals(4L, all[0].answers)
        assertTrue(conversationLine(all[0]), conversationLine(all[0]).startsWith("12K read · ") && conversationLine(all[0]).endsWith(" written · 4 answers"))
        // What the tetnic left out is not known, and never 0; a key without a name shows its short hash.
        assertNull(all[1].read); assertNull(all[1].written); assertEquals("1f2e3d4c", all[1].keyName); assertFalse(all[1].running); assertEquals("qwen", all[1].title)
        assertEquals("Zaphod", all[2].title); assertEquals("at work", all[2].state); assertEquals("", all[2].keyName); assertNull(all[2].answers)
        // The list under another name, or alone.
        assertEquals(1, Runners.parseConversations("""{"sessions":[{"kind":"proxy","model":"m","running":false}]}""").size)
        assertEquals("proxy", Runners.parseConversations("""[{"kind":"proxy","model":"m","running":false}]""").single().kind)
        assertTrue(Runners.parseConversations("""{"conversations":[]}""").isEmpty())
    }

    @Test fun routes() {
        val all = Runners.parseRoutes("""{"routes":[
            {"name":"Marvin","group":"7413d8e2","verified":"verified","models":["qwen@Marvin","lfm@Marvin"],"used_there":{"calls":3,"tokens_in":1500,"tokens_out":200,"cached":0,"as_of_utc":1797480000000}},
            {"name":"Deep Thought","group":"99aa","verified":"unverified","models":["@Deep Thought"],"error":"Deep Thought does not answer"},
            {"name":"Eddie","group":"55bb","verified":"verified","models":["@Eddie"],"used_there":{"calls":0,"tokens_in":0,"tokens_out":0,"cached":0,"as_of_utc":0}}]}""")
        assertEquals(listOf("Marvin", "Deep Thought", "Eddie"), all.map { it.name })
        assertTrue(all[0].verified); assertEquals(3L, all[0].used!!.calls); assertEquals(1500L, all[0].used!!.read); assertEquals(200L, all[0].used!!.written)
        assertFalse(all[1].verified); assertNull(all[1].used); assertEquals("Deep Thought does not answer", usedLine(all[1]))
        assertEquals("Not used yet", usedLine(all[2])); assertTrue(usedLine(all[0]).endsWith("in 3 answers"))
        assertEquals("!route Marvin", Runners.routeCommand("Marvin")); assertEquals("!route Marvin lfm", Runners.routeCommand("Marvin", "lfm@Marvin"))
        assertEquals("!route Deep Thought", Runners.routeCommand("Deep Thought", "@Deep Thought"))
        assertTrue(Runners.parseRoutes("""{"routes":[]}""").isEmpty())
    }

    @Test fun whereAChatThinks() {
        val to = "user" to "!route Marvin"
        val yes = "assistant" to "This conversation now thinks on Marvin with its own model. The conversation, its methods and your access key stay here; the model at Marvin reads what is said and what the methods answer. `!route off` ends it."
        assertNull(Runners.routedIn(emptyList())); assertNull(Runners.routedIn(listOf("user" to "hello", "assistant" to "hi")))
        assertEquals("Marvin", Runners.routedIn(listOf(to, yes, "user" to "hello", "assistant" to "hi")))
        assertNull(Runners.routedIn(listOf(to, yes, "user" to "!route off", "assistant" to "This conversation thinks here again.")))
        // A tetnic nobody knows changes nothing, and a model that only says the words routes nothing.
        assertEquals("Marvin", Runners.routedIn(listOf(to, yes, "user" to "!route Nobody", "assistant" to "I know no tetnic \"Nobody\".")))
        assertNull(Runners.routedIn(listOf("user" to "say it", yes)))
        assertEquals("Deep Thought", Runners.routedIn(listOf("user" to "!route Deep Thought qwen", "assistant" to "This conversation now thinks on Deep Thought with qwen. The conversation, its methods and your access key stay here")))
    }

    @Test fun handlesAndSegments() {
        val all = Runners.parseConversations("""[
            {"kind":"completions","id":"0123456789abcdef01234567","keyHash":"1f2e3d4c","keyName":"Phone","model":"qwen","lastSeenUtc":5,"answers":2,"running":true},
            {"kind":"route","id":"aaaaaaaaaaaaaaaaaaaaaaaa","keyName":"Phone","model":"qwen@Marvin","lastSeenUtc":4,"answers":1,"running":false},
            {"kind":"playground","sessionId":"s1","name":"Zaphod","model":"qwen","state":"IDLE","lastSeenUtc":3,"running":true}]""")
        assertEquals("0123456789abcdef01234567", all[0].id); assertEquals("", all[2].id)
        assertEquals(listOf("qwen", "qwen@Marvin"), all.filter { inSegment(it, 0) }.map { it.title })
        assertEquals(listOf("qwen", "Zaphod"), all.filter { inSegment(it, 1) }.map { it.title })
        assertEquals(listOf("Zaphod"), all.filter { inSegment(it, 2) }.map { it.title })
        assertEquals("Thinks here", thinksOf("completions")!!.second); assertNull(thinksOf("playground"))
    }

    @Test fun messages() {
        val all = Runners.parseMessages("""[
            {"conversationId":"c-1","id":"1","from":"Phone","kind":"message","text":"Stop at 1M tokens.","sentUtc":1797480000000,"delivered":true},
            {"conversationId":"c-1","id":"2","from":"Laptop","kind":"alarm","text":"Now.","sentUtc":1797480000500,"delivered":false}]""")
        assertEquals(listOf("1", "2"), all.map { it.id }); assertEquals("c-1", all[1].conversation); assertEquals("Phone", all[0].from)
        assertTrue(all[0].delivered); assertFalse(all[1].delivered); assertEquals("alarm", all[1].kind); assertEquals(1797480000500L, all[1].sent)
        assertTrue(Runners.parseMessages("[]").isEmpty()); assertEquals(1, Runners.parseMessages("""{"messages":[{"id":"1","text":"x"}]}""").size)
        assertEquals("Your key may not send to this conversation.", messageRefusal(403, "your key may not send to this conversation"))
        assertEquals("Your key may not write to this conversation.", messageRefusal(403, null))
        assertEquals("To is the conversation id.", messageRefusal(400, "to is the conversation id"))
    }

    @Test fun engine() {
        val e = Runners.parseEngineNow("""{"available":true,"model":{"name":"qwen4","state":"READY","context_size_tokens":131072,"seats":64,"requests_now":3,"seats_free":61,"waiting":0},
            "rate_prefill_tps_p50":912.4,"rate_decode_tps_p50":41.5,"ttft_p95_ms":820,"latency_p95":9000,"cached_tokens":120,"requests":88,"errors":0}""")
        assertTrue(e.up); assertEquals("qwen4", e.model); assertEquals("ready", e.state); assertEquals(64L, e.seats); assertEquals(3L, e.busy); assertEquals(0L, e.waiting)
        assertEquals(41.5, e.decode!!, 0.0); assertEquals(912.4, e.prefill!!, 0.0)
        assertEquals("ready, 3 are answered now, 64 seats", engineLine(e)); assertEquals(2, engineFigures(e).size)
        // No statistics yet, and an engine that did not answer: nothing is made up.
        val quiet = Runners.parseEngineNow("""{"available":true,"model":{"error":"timeout"},"rate_decode_tps_p50":null}""")
        assertFalse(quiet.up); assertNull(quiet.decode); assertNull(quiet.seats); assertTrue(engineFigures(quiet).isEmpty()); assertEquals("The engine does not answer", engineLine(quiet))
        val none = Runners.parseEngineNow("""{"available":false}""")
        assertFalse(none.up); assertEquals("This tetnic thinks with outside services", engineLine(none))
        // No engine of its own is not down; red is for an engine that is there and fails, or a tetnic that stopped answering.
        assertEquals("outside", engineMark(none)); assertEquals("up", engineMark(e)); assertEquals("down", engineMark(quiet)); assertEquals("no answer", engineMark(e, answered = false))
    }

    @Test fun liveAndConnections() {
        val l = Runners.parseLiveNow("""{"from":1,"until":2,"read":{"last_second":120,"last_minute":7000},"written":{"last_second":40,"last_minute":2100},"cached":{"last_second":0,"last_minute":300},
            "errors":{"last_second":0,"last_minute":1},"routes_out":{"last_second":0,"last_minute":0},"calls":{"chat":12,"memory":3},"connections":5,"turns":{"turns_running":2,"sessions":"user_session_status"}}""")
        assertEquals(120L, l.read.second); assertEquals(7000L, l.read.minute); assertEquals(2100L, l.written.minute); assertEquals(1L, l.errors.minute)
        assertEquals(mapOf("chat" to 12L, "memory" to 3L), l.calls); assertEquals(5L, l.connections); assertEquals(2L, l.turnsRunning)
        val c = Runners.parseConnections("""{"peers":[{"kind":"peer","state":"online","member":"ab12","since":4000,"endpoint1":"10.0.0.1:1","endpoint2":"10.0.0.2:2"},{"kind":"peer","state":"offline","member":"cd34"}],
            "web":{"kind":"web","connections":5,"bytes":"not counted yet"}}""")
        assertEquals(listOf("online", "offline"), c.peers.map { it.state }); assertEquals("10.0.0.2:2", c.peers[0].endpoint); assertEquals(5L, c.web)
        // "since" is how long ago; a time would be taken as a time.
        assertEquals(96_000L, heardAt(c.peers[0], 100_000L)); assertNull(heardAt(c.peers[1])); assertNull(c.peers[1].since)
    }

    @Test fun offerLineAndKeyNames() {
        val offer = "Load 2 coins onto this access key from your wallet \"Daily\" (it has 977.5)? Write `!yes` to load it.\n\n(offer: 2 coins from …7x2ztS3je2x)"
        val (words, line) = Runners.splitOffer(offer)
        assertEquals("(offer: 2 coins from …7x2ztS3je2x)", line); assertTrue(words.endsWith("Write `!yes` to load it.")); assertFalse(words.contains("offer:"))
        // Only a last line of its own is the offer; everything else stays as it is.
        assertEquals("No offer here." to null, Runners.splitOffer("No offer here."))
        assertNull(Runners.splitOffer("(offer: 2 coins from x) and more words").second); assertNull(Runners.splitOffer("An (offer: 2) inside").second)
        assertNull(Runners.splitOffer("(offer: 1 from a)\nMore below").second)
        assertEquals("Key granted by phone 6cf96cbbaff50d5a", Runners.shortKeyName("Key granted by phone 6cf96cbbaff50d5a (approval cfd6ed644da388048ebfb34e5febae38)"))
        assertEquals("Phone", Runners.shortKeyName("Phone")); assertEquals("Laptop (work)", Runners.shortKeyName("Laptop (work)")); assertEquals("Key", Runners.shortKeyName("Key (approval cfd6"))
    }

    @Test fun directionByIsMine() {
        // What the tetnic sends now: isMine beside the words; isMine decides, also when the words are missing or say otherwise.
        val all = Runners.parseMessages("""[{"conversationId":"c1","id":"1","from":"Laptop","text":"a","isMine":false,"direction":"to you"},
            {"conversationId":"c1","id":"2","from":"Phone","text":"b","isMine":true},{"id":"3","text":"c","isMine":true,"direction":"to you"},{"id":"4","text":"d"}]""")
        assertEquals(listOf(true, false, false, null), all.map { it.toMe })
        assertEquals(listOf("1"), Runners.inDirection(all, 1).map { it.id })
        assertEquals(listOf("2", "3"), Runners.inDirection(all, 2).map { it.id })
        assertEquals(4, Runners.inDirection(all, 0).size)
    }

    @Test fun whoPaysForAKey() {
        val p = WalletClient.parsePayable("""{"decimals":9,"wallets":[{"name":"Savings","address":"b58:abc","mine":true,"balance":2000000000001},{"name":"","address":"b58:def","balance":5},
            {"name":"Not mine","address":"b58:x","mine":false,"balance":9}],"keys":[{"h":"aa11","label":"reef"},{"label":"no id"}]}""", "t1")
        assertEquals(listOf("Savings", "Wallet"), p.wallets.map { it.name })
        assertEquals(2000000000001L, p.wallets[0].balance)
        assertEquals(listOf("aa11"), p.fills)
        assertTrue(WalletClient.parsePayable("""{"wallets":[]}""", "t1").let { it.wallets.isEmpty() && it.fills.isEmpty() })
        assertTrue(WalletClient.olderTetnic(404)); assertTrue(WalletClient.olderTetnic(405))
        assertTrue(!WalletClient.olderTetnic(401) && !WalletClient.olderTetnic(503))
        // The tetnic's own rule for a key's public id: SHA-256 of "tetnic-access-token\n" and the key, in hex.
        assertEquals(64, WalletClient.keyHash("secret").length)
        assertTrue(WalletClient.keyHash("secret") != WalletClient.keyHash("secret2"))

        fun entry(id: String, url: String, token: String, root: String = "r1") = TetnicEntry(id, url, root, id, token)
        fun purse(a: String, b: Long) = Purse(KeptBy.Tetnic, a, a, "t", b, 0)
        val reef = entry("reef", "https://home/", "k-reef"); val laptop = entry("laptop", "https://home", "k-laptop")
        val old = entry("old", "https://home", "k-old"); val far = entry("far", "https://other", "k-far"); val broken = entry("broken", "https://home", "k-broken")
        val answers = mapOf(
            "k-reef" to Payable(listOf(purse("r1", 5)), emptyList()),
            "k-laptop" to Payable(listOf(purse("l1", 50), purse("l2", 1)), listOf(WalletClient.keyHash("k-reef"))),
            "k-old" to Payable(listOf(purse("o1", 500)), emptyList()),          // an older tetnic, or a key that may not fill reef
            "k-far" to Payable(listOf(purse("f1", 5000)), listOf(WalletClient.keyHash("k-reef"))))   // another tetnic: never asked
        val asked = mutableListOf<String>()
        val from = WalletClient.loadSources(reef, listOf(reef, laptop, old, far, broken)) { asked += it.id; answers[it.token] ?: throw java.io.IOException("no answer") }
        assertEquals(listOf("l1", "r1", "l2"), from.map { it.purse.address })
        assertEquals(listOf("laptop", "reef", "laptop"), from.map { it.payer.id })
        assertEquals(listOf(false, true, false), from.map { it.own })
        assertTrue("far" !in asked)
        // Trouble with the key itself is told, not hidden.
        assertTrue(runCatching { WalletClient.loadSources(broken, listOf(reef, broken)) { answers[it.token] ?: throw java.io.IOException("no answer") } }.isFailure)
        val l = WalletClient.parseLoaded("""{"epoch":41,"balance":9,"loaded":1,"fresh":true,"value":2,"key":"aa11"}""")
        assertEquals("aa11", l.key)
    }

    @Test fun newestMemoriesAndTags() {
        val l = MemoryClient.parseRecent("""{"scope":"own","count":2,"recent":[
            {"id":"aa","short":"a","space":"token","mime":"text/markdown","author":"reef","createdUtc":1797480000000,"snippet":"# Restart the engine\nStop it, then run it."},
            {"id":"bb","space":"common","author":"import","createdUtc":0,"snippet":"plain words"}]}""")
        assertEquals(listOf("aa", "bb"), l.map { it.id })
        assertEquals("Restart the engine", l[0].title)
        assertEquals(listOf(false, true), l.map { it.shared })
        assertTrue(l[0].written.startsWith("2026-12-1")); assertEquals("", l[1].written)
        assertTrue(MemoryClient.parseRecent("""{"recent":[]}""").isEmpty())
        val starts = listOf(MemoryStart("1", "index", "import"), MemoryStart("2", "who-i-am", "wake-up"), MemoryStart("3", "ops", "import"), MemoryStart("4", "loose", ""))
        assertEquals(listOf("import", "wake-up"), MemoryClient.tagsOf(starts))
        assertEquals(listOf("1", "3"), MemoryClient.startsOf(starts, "import").map { it.id })
        assertEquals(4, MemoryClient.startsOf(starts, null).size); assertEquals(4, MemoryClient.startsOf(starts, "gone").size)
    }

    @Test fun bytesOfConnections() {
        // The tetnic's answer as ConnectionList and LiveActivity.bytes() write it.
        val json = { sent: Long, inAll: Long -> """{"peers":[{"kind":"peer","state":"online","member":"ab12","since":4000,"bytes_sent":$sent,"bytes_received":2500000,"endpoint1":"a:1","endpoint2":"b:2"},
            {"kind":"peer","state":"offline","member":"cd34"}],
            "web":{"kind":"web","connections":3,"bytes":{"visitors":[{"visitor":"none","bytes_in":10,"bytes_out":20},{"visitor":"0a1b2c3d4e5f","bytes_in":$inAll,"bytes_out":900}],
            "totals":{"bytes_in":${inAll + 10},"bytes_out":920},"note":"this JVM's lifetime"}}}""" }
        val a = Runners.parseConnections(json(1000, 5000), at = 10_000); val b = Runners.parseConnections(json(3000, 9000), at = 12_000)
        assertEquals(1000L, a.peers[0].sent); assertEquals(2500000L, a.peers[0].received); assertNull(a.peers[1].sent)
        assertEquals(listOf("0a1b2c3d4e5f", "none"), a.visitors.map { it.fingerprint })   // the busiest first
        assertEquals(5010L, a.webIn); assertEquals(920L, a.webOut); assertEquals(3L, a.web)
        assertEquals(1000.0, Runners.rate(b.peers[0].sent, a.peers[0].sent, b.at - a.at)!!, 1e-9)
        assertEquals(0.0, Runners.rate(b.peers[0].received, a.peers[0].received, 2000)!!, 1e-9)
        assertNull(Runners.rate(5, 9, 2000)); assertNull(Runners.rate(5, null, 2000)); assertNull(Runners.rate(null, 1, 2000)); assertNull(Runners.rate(9, 5, 0))
        assertEquals("812 B", Runners.bytesText(812)); assertEquals("1.4 kB", Runners.bytesText(1400)); assertEquals("2 MB", Runners.bytesText(2_000_000))
        assertEquals("123 MB", Runners.bytesText(123_400_000)); assertEquals("1.2 GB", Runners.bytesText(1_200_000_000))
        assertEquals("1 kB/s", Runners.rateText(1000.0))
        assertEquals("In 2.5 MB, out 1 kB", Runners.carriedLine(2500000, 1000, null, null, 0))
        assertEquals("Now in 0 B/s, out 1 kB/s. In all in 2.5 MB, out 3 kB", Runners.carriedLine(2500000, 3000, 2500000, 1000, 2000))
        assertNull(Runners.carriedLine(null, null, null, null, 2000))
        // An older tetnic: no counters, and none are made up.
        val old = Runners.parseConnections("""{"peers":[{"state":"online","member":"ab12"}],"web":{"connections":1}}""", at = 1)
        assertNull(old.webIn); assertTrue(old.visitors.isEmpty()); assertNull(old.peers[0].received)
        assertEquals(12, Runners.fingerprintOf("secret").length); assertEquals(WalletClient.keyHash("secret").take(12), Runners.fingerprintOf("secret"))
    }

    @Test fun directions() {
        val all = Runners.parseMessages("""[{"conversationId":"0123456789abcdef01234567","id":"1","from":"Laptop","text":"a","direction":"to you"},
            {"conversationId":"0123456789abcdef01234567","id":"2","from":"Phone","text":"b","direction":"from you"},{"id":"3","text":"c"}]""")
        assertEquals(listOf(true, false, null), all.map { it.toMe })
        assertEquals(true, Runners.directionOf("in")); assertEquals(false, Runners.directionOf("SENT")); assertNull(Runners.directionOf("sideways")); assertNull(Runners.directionOf(""))
    }

    @Test fun usageOverTime() {
        val all = Runners.parseSeries("""{"series":[{"name":"usage/tokens_in","unit":"token","step_seconds":3600,"points":[[7200,1500.0],[14400,20]]},
            {"name":"usage/tokens_out","unit":"token","step_seconds":3600,"points":[]},{"name":"usage/calls","unit":"call","step_seconds":3600,"points":[[7200,3]]}]}""")
        assertEquals(listOf("usage/tokens_in", "usage/tokens_out", "usage/calls"), all.map { it.name }); assertEquals(1520.0, all[0].sum, 0.0)
        // A quiet hour is 0 on the line, not a bridge between its neighbours; times in milliseconds.
        assertEquals(listOf(3_600_000L to 0.0, 7_200_000L to 1500.0, 10_800_000L to 0.0, 14_400_000L to 20.0), all[0].filled(3600, 14400))
        // Only what was used is drawn: nothing was written, so there is one curve.
        assertEquals(listOf("read"), io.vogsphere.tetnic.wallet.ui.screens.weekCurves(all, 3600, 14400).map { it.name })
        assertTrue(Runners.parseSeries("""{"series":[]}""").isEmpty())
        val (from, to) = io.vogsphere.tetnic.wallet.ui.screens.weekBefore(1_797_480_123_456L)
        assertEquals(0L, from % 3600); assertEquals(1_797_480_123L, to); assertTrue(to - from in 7 * 86_400L..7 * 86_400L + 3600)
        assertEquals(listOf(0.0, 13.0, 9.0), io.vogsphere.tetnic.wallet.ui.screens.tokensPerHour(listOf(listOf(0L, 10L, 5L) to listOf(0L, 2L, 1L), listOf(3L) to listOf(1L, 0L))))
    }

    @Test fun plansAsNumbers() {
        val b = io.vogsphere.tetnic.wallet.wallet.KeyBalance.parse("""{"covered_by":"pro","values":[{"currency":"group","loaded":"10000000000","left":"4000000000"}],
            "plans":[{"plan":"pro","name":"Pro","terms":{"about":"","currency":"group","use":[{"for":"model:*","read":"0.5","written":"2"}]}},
                     {"plan":"free","name":"Free","terms":{"currency":"group","use":[{"for":"*","free":true}]}}],
            "offers":[{"id":"big","name":"Big","currency":"group","use":[{"for":"*","read":"0.25","written":"4.5"}]}]}""")
        assertEquals(listOf("0.5" to "2"), b.plans[0].rates.map { it.read!!.toPlainString() to it.written!!.toPlainString() }); assertEquals("Every model", b.plans[0].rates[0].what)
        assertTrue(b.plans[1].free); assertTrue(b.plans[1].rates.isEmpty())
        assertEquals(4.5, io.vogsphere.tetnic.wallet.wallet.KeyBalance.dearest(b.plans + b.offers), 0.0)
        assertEquals("Pro", b.applies!!.name); assertEquals("Pro applies now: of several plans, the cheapest one that pays.", b.planSentence())
        assertEquals("Free applies now. It is free, so this key never runs out.", b.copy(coveredBy = "free").planSentence())
        assertEquals("No plan pays now: every call takes from the currency on this key.", b.copy(coveredBy = "loaded value").planSentence())
        assertNull(b.copy(coveredBy = null).planSentence())
    }
}
