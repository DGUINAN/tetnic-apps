package io.vogsphere.tetnic.wallet.wallet

import io.vogsphere.tetnic.wallet.ui.screens.Holding
import io.vogsphere.tetnic.wallet.ui.screens.byValue
import io.vogsphere.tetnic.wallet.ui.screens.shown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MoneyTest {
    @Test fun aGroupsCurrencyIdIsItsChainIdInBase58() {
        val zeros = "00".repeat(32)
        assertEquals("tc1:" + "1".repeat(32), Money.currencyId(zeros))
        assertNull(Money.currencyId("not hex"))
        assertNull(Money.currencyId("ab"))
        val id = Money.currencyId("477a203301479f2ced049d42c039fa0bc2d49f67ad07df2d4c05588b6635336d")!!
        assertEquals(true, id.startsWith("tc1:") && id.length in 47..48)
    }

    @Test fun pricesAreFoundUnderWhatWasAsked() {
        val json = """{"fiat":"USD","prices":[
            {"asset":"TET","id":"tc1:Abc","name":"Tetnic","value":"1","source":"default","exchange":{"value":"2"}},
            {"asset":"BTC","value":"50000","source":"fake"},
            {"asset":"tc1:Zzz","value":null,"source":"none","reason":"no USD/PHP rate"}]}"""
        val p = Money.parse(json, listOf("tc1:Abc", "BTC", "tc1:Zzz"))
        assertEquals(BigDecimal("1"), p["tc1:Abc"]!!.value)
        assertEquals(BigDecimal("2"), p["tc1:Abc"]!!.traded)
        assertEquals(BigDecimal("50000"), p["BTC"]!!.value)
        assertNull(p["tc1:Zzz"]!!.value)
        assertEquals("no USD/PHP rate", p["tc1:Zzz"]!!.reason)
    }

    @Test fun theBiggestLocalValueComesFirstAndNoPriceLast() {
        val one = Price("TET", "tc1:A", null, BigDecimal.ONE, "default", null, null)
        val btc = Price("BTC", null, null, BigDecimal("50000"), "x", null, null)
        val list = byValue(listOf(
            Holding("tc1:A", "Coins of A", BigDecimal("300"), 4, one),
            Holding("BTC", "Bitcoin", BigDecimal("0.01"), 8, btc),
            Holding("tc1:B", "Coins of B", BigDecimal("9999"), 4, null)))
        assertEquals(listOf("BTC", "tc1:A", "tc1:B"), list.map { it.key })
    }

    @Test fun eachViewShowsItsOwnWay() {
        val btc = Price("BTC", null, null, BigDecimal("50000"), "x", null, null)
        assertEquals("0.01" to null, shown(BigDecimal("0.01"), 8, btc, MoneyView.Units, "USD"))
        assertEquals("0.01", shown(BigDecimal("0.01"), 8, btc, MoneyView.Both, "USD").first)
        assertEquals(true, shown(BigDecimal("0.01"), 8, btc, MoneyView.Both, "USD").second!!.contains("500"))
        assertEquals("no price: units only", "0.01" to null, shown(BigDecimal("0.01"), 8, null, MoneyView.Local, "USD"))
        assertEquals(MoneyView.Local, MoneyView.Units.next())
        assertEquals(MoneyView.Units, MoneyView.Both.next())
    }

    @Test fun coinAmountsAndTheTrialFromTheTetnic() {
        assertEquals("50000", Coin.BTC.minor("0.0005"))
        assertEquals("10000000000000000", Coin.ETH.minor("0.01"))
        assertNull(Coin.BTC.minor("0.000000001"))
        assertNull(Coin.ETH.minor("-1"))
        val w = CoinClient.parseList(Coin.BTC, """{"network":"bitcoin","on":true,"trial":{"max_send_sats":100000,"why":"during the Bitcoin trial one send moves at most 100 USD","may_send":true},
            "wallets":[{"address":"bc1qxyz","name":"Savings","confirmed_sats":12345,"unconfirmed_sats":-5}]}""", "t1")
        assertEquals(true, w.trial!!.why!!.contains("100 USD"))
        assertEquals(BigDecimal("0.00012345"), w.wallets.single().amount)
        assertEquals(BigDecimal("-5E-8"), w.wallets.single().pending)
        val e = CoinClient.parseList(Coin.ETH, """{"network":"mainnet","on":true,"wallets":[{"address":"0xAbC","name":"Gas","wei":"1500000000000000000","eth":"1.5"}]}""", "t1")
        assertEquals(BigDecimal("1.5"), e.wallets.single().amount)
        val sent = CoinClient.parseSent(Coin.ETH, """{"hash":"0x12","wei":"10000000000000000","most_fee_wei":"63000000000000","explorer":"https://etherscan.io/tx/0x12"}""")
        assertEquals(BigDecimal("0.01"), sent.amount)
        assertEquals("https://etherscan.io/tx/0x12", sent.link)
    }
}
