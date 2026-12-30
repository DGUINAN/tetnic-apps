package io.vogsphere.tetnic.wallet.payment

import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger

class PaymentAddressTest {

    private val address = "b58:2apRYtTapp7LLzceWFB55nwEfxiMdbp3MdEnp1mRbnbPB9JcnocXPM3p9bsicaAmxntVspBK7Lvd"

    // ---- format + parse round-trip --------------------------------------------------------------------------------

    @Test fun formatAndParseRoundTrip() {
        val uri = PaymentAddressParser.format(address)
        val parsed = PaymentAddressParser.parse(uri)
        assertEquals(address, parsed.address)
        assertNull(parsed.amount)
        assertNull(parsed.memo)
    }

    @Test fun formatAndParseRoundTripWithAmount() {
        val uri = PaymentAddressParser.format(address, amount = BigInteger("1000000"))
        val parsed = PaymentAddressParser.parse(uri)
        assertEquals(address, parsed.address)
        assertEquals(BigInteger("1000000"), parsed.amount)
    }

    @Test fun formatAndParseRoundTripWithMemo() {
        val uri = PaymentAddressParser.format(address, memo = "hello world")
        val parsed = PaymentAddressParser.parse(uri)
        assertEquals("hello world", parsed.memo)
    }

    @Test fun formatAndParseRoundTripWithAmountAndMemo() {
        val uri = PaymentAddressParser.format(address, amount = BigInteger("500"), memo = "test memo")
        val parsed = PaymentAddressParser.parse(uri)
        assertEquals(BigInteger("500"), parsed.amount)
        assertEquals("test memo", parsed.memo)
    }

    @Test fun formatAndParseRoundTripWithB58Prefix() {
        val uri = PaymentAddressParser.format("b58:2apRYtTapp7LLzceWFB55nwEfxiMdbp3MdEnp1mRbnbPB9JcnocXPM3p9bsicaAmxntVspBK7Lvd")
        val parsed = PaymentAddressParser.parse(uri)
        assertEquals("b58:2apRYtTapp7LLzceWFB55nwEfxiMdbp3MdEnp1mRbnbPB9JcnocXPM3p9bsicaAmxntVspBK7Lvd", parsed.address)
    }

    // ---- malformed -------------------------------------------------------------------------------------------------

    @Test fun emptyInputRefused() {
        try {
            PaymentAddressParser.parse("")
            fail("should have thrown")
        } catch (e: PaymentAddressError.Malformed) {
            assertTrue(e.message!!.contains("empty"))
        }
    }

    @Test fun missingPrefixRefused() {
        try {
            PaymentAddressParser.parse(address)
            fail("should have thrown")
        } catch (e: PaymentAddressError.Malformed) {
            assertTrue(e.message!!.contains("prefix"))
        }
    }

    @Test fun invalidAddressRefused() {
        try {
            PaymentAddressParser.parse("tetnic:not-base58!")
            fail("should have thrown")
        } catch (e: PaymentAddressError.Malformed) {
            assertTrue(e.message!!.contains("base58"))
        }
    }

    @Test fun unknownQueryParamRefused() {
        try {
            PaymentAddressParser.parse("tetnic:$address?unknown=1")
            fail("should have thrown")
        } catch (e: PaymentAddressError.Malformed) {
            assertTrue(e.message!!.contains("unknown query param"))
        }
    }

    @Test fun duplicateParamsRefused() {
        try {
            PaymentAddressParser.parse("tetnic:$address?amount=1&amount=2")
            fail("should have thrown")
        } catch (e: PaymentAddressError.DuplicateParam) {
            assertTrue(e.message!!.contains("duplicate"))
        }
    }

    @Test fun emptyQueryParamRefused() {
        try {
            PaymentAddressParser.parse("tetnic:$address?")
            fail("should have thrown")
        } catch (e: PaymentAddressError.Malformed) {
            assertTrue(e.message!!.contains("empty query param"))
        }
    }

    @Test fun queryParamMissingEqualsRefused() {
        try {
            PaymentAddressParser.parse("tetnic:$address?amount")
            fail("should have thrown")
        } catch (e: PaymentAddressError.Malformed) {
            assertTrue(e.message!!.contains("missing '='"))
        }
    }

    // ---- memo (P-5) ------------------------------------------------------------------------------------------------

    @Test fun memoWithSpecialCharsRoundTrip() {
        val memo = "hello & world = test?"
        val uri = PaymentAddressParser.format(address, memo = memo)
        val parsed = PaymentAddressParser.parse(uri)
        assertEquals(memo, parsed.memo)
    }

    @Test fun memoExceedingLengthRefused() {
        val longMemo = "x".repeat(300)
        try {
            PaymentAddressParser.format(address, memo = longMemo)
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadMemo) {
            assertTrue(e.message!!.contains("256"))
        }
    }

    // ---- format validation -----------------------------------------------------------------------------------------

    @Test fun formatRefusesInvalidAddress() {
        try {
            PaymentAddressParser.format("not-base58!")
            fail("should have thrown")
        } catch (e: PaymentAddressError.Malformed) {
            assertTrue(e.message!!.contains("base58"))
        }
    }

    @Test fun formatRefusesNegativeAmount() {
        try {
            PaymentAddressParser.format(address, amount = BigInteger("-1"))
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("non-negative"))
        }
    }
}

class PaymentAddressRefusalTest {

    // ---- parseAmount refusals (P-4) — called directly ──────────────────────────────────────────────────────────────

    @Test fun amountWithNegativeSignRefused() {
        try {
            PaymentAddressParser.parseAmount("-5")
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("non-integer") || e.message!!.contains("non-digit"))
        }
    }

    @Test fun amountWithLowercaseExponentRefused() {
        try {
            PaymentAddressParser.parseAmount("1e3")
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("non-integer") || e.message!!.contains("non-digit"))
        }
    }

    @Test fun amountWithUppercaseExponentRefused() {
        try {
            PaymentAddressParser.parseAmount("1E3")
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("non-integer") || e.message!!.contains("non-digit"))
        }
    }

    @Test fun amountWithDecimalPointRefused() {
        try {
            PaymentAddressParser.parseAmount("1.5")
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("non-integer"))
        }
    }

    @Test fun amountWithLeadingZeroRefused() {
        try {
            PaymentAddressParser.parseAmount("01")
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("leading zero"))
        }
    }

    @Test fun amountWithLeadingPlusRefused() {
        try {
            PaymentAddressParser.parseAmount("+1")
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("leading"))
        }
    }

    @Test fun amountWithEmptyStringRefused() {
        try {
            PaymentAddressParser.parseAmount("")
            fail("should have thrown")
        } catch (e: PaymentAddressError.BadAmount) {
            assertTrue(e.message!!.contains("empty"))
        }
    }

    @Test fun amountWithValidDigitsAccepted() {
        assertEquals(BigInteger("100"), PaymentAddressParser.parseAmount("100"))
        assertEquals(BigInteger("0"), PaymentAddressParser.parseAmount("0"))
    }

    // ---- isBase58 ─────────────────────────────────────────────────────────────────────────────────────────────────

    @Test fun isBase58RejectsInvalidChars() {
        assertFalse(PaymentAddressParser.isBase58(""))
        assertFalse(PaymentAddressParser.isBase58("abc!def"))
        assertFalse(PaymentAddressParser.isBase58("abc:def"))
        assertFalse(PaymentAddressParser.isBase58("abc def"))
    }

    @Test fun isBase58AcceptsValidChars() {
        assertTrue(PaymentAddressParser.isBase58("abc123def456"))
        assertTrue(PaymentAddressParser.isBase58("ABC123DEF456"))
    }
}

// ---- foreign-chain refusal (P-3) --------------------------------------------------------------------------------

class ForeignChainTest {

    private val chainId1Address = "b58:2apRYtTapp7LLzceWFB55nwEfxiMdbp3MdEnp1mRbnbPB9JcnocXPM3p9bsicaAmxntVspBK7Lvd"
    private val chainId2Address = "b58:u3WHpnwfyaTxxXq8hfD4iY7kTaZpVjQxh3KLmovwibKX7bs66HBS5oFdBpZDwVkT8P8gv4m4V4iT"

    private fun chainIdHex(address: String): String {
        val body = if (address.startsWith("b58:")) address.substring(4) else address
        val raw = PaymentAddressParser.decodeBase58(body)
        return raw.copyOfRange(0, 32).joinToString("") { "%02x".format(it) }
    }

    @Test fun validAddressParsesWithOwnChain() {
        val chainId = chainIdHex(chainId1Address)
        val parsed = PaymentAddressParser.parse("tetnic:$chainId1Address", knownChainIds = setOf(chainId))
        assertEquals(chainId1Address, parsed.address)
    }

    @Test fun validAddressRefusedWithForeignChain() {
        val chainId = chainIdHex(chainId1Address)
        val foreignChainId = chainIdHex(chainId2Address)
        try {
            PaymentAddressParser.parse("tetnic:$chainId1Address", knownChainIds = setOf(foreignChainId))
            fail("should have thrown UnknownChain")
        } catch (e: PaymentAddressError.UnknownChain) {
            assertTrue(e.message!!.contains("chain"))
        }
    }

    @Test fun foreignChainAddressParsesWithOwnChain() {
        val chainId = chainIdHex(chainId2Address)
        val parsed = PaymentAddressParser.parse("tetnic:$chainId2Address", knownChainIds = setOf(chainId))
        assertEquals(chainId2Address, parsed.address)
    }

    @Test fun foreignChainAddressRefusedWithForeignChain() {
        val chainId = chainIdHex(chainId2Address)
        val foreignChainId = chainIdHex(chainId1Address)
        try {
            PaymentAddressParser.parse("tetnic:$chainId2Address", knownChainIds = setOf(foreignChainId))
            fail("should have thrown UnknownChain")
        } catch (e: PaymentAddressError.UnknownChain) {
            assertTrue(e.message!!.contains("chain"))
        }
    }
}
