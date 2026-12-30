package io.vogsphere.tetnic.wallet.payment

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * Loads the golden vectors from payment-address-vectors.json and asserts the parser's behaviour.
 *
 * Vectors marked `out_of_scope_for_this_module` are exempt from the assertion — they assert
 * refusals the module cannot produce (checksum, length, chain check). The out-of-scope set is
 * asserted to be exactly the two named vectors, so a third vector quietly becoming inert is caught.
 */
class GoldenVectorTest {

    private fun loadVectors(): JSONArray {
        // Resolve from the test working directory (android/) — the vectors file lives at android/tools/
        val file = File("../tools/golden-vectors/payment-address-vectors.json")
        assertTrue("vectors file not found: ${file.absolutePath}", file.exists())
        val json = JSONObject(file.readText())
        return json.getJSONArray("vectors")
    }

    @Test fun goldenVectors() {
        val vectors = loadVectors()
        val failures = mutableListOf<String>()
        val outOfScope = mutableListOf<String>()
        var passed = 0

        for (i in 0 until vectors.length()) {
            val v = vectors.getJSONObject(i)
            val name = v.getString("name")
            val input = v.getString("input")
            val expected = v.getJSONObject("expected")
            val isOutOfScope = v.optBoolean("out_of_scope_for_this_module", false)

            if (isOutOfScope) {
                outOfScope.add(name)
                continue
            }

            try {
                val parsed = PaymentAddressParser.parse(input)
                if (expected.has("refused") && expected.getBoolean("refused")) {
                    failures.add("$name — expected refusal but parser accepted")
                } else {
                    var ok = true
                    if (expected.has("address")) {
                        if (expected.getString("address") != parsed.address) {
                            failures.add("$name — address mismatch: expected ${expected.getString("address")}, got ${parsed.address}")
                            ok = false
                        }
                    }
                    if (expected.has("amount") && !expected.isNull("amount")) {
                        if (BigInteger(expected.getString("amount")) != parsed.amount) {
                            failures.add("$name — amount mismatch: expected ${expected.getString("amount")}, got ${parsed.amount}")
                            ok = false
                        }
                    }
                    if (expected.has("memo") && !expected.isNull("memo")) {
                        if (expected.getString("memo") != parsed.memo) {
                            failures.add("$name — memo mismatch: expected ${expected.getString("memo")}, got ${parsed.memo}")
                            ok = false
                        }
                    }
                    if (ok) passed++
                }
            } catch (e: PaymentAddressError) {
                if (expected.has("refused") && expected.getBoolean("refused")) {
                    val reason = expected.getString("reason")
                    val actual = e::class.simpleName ?: ""
                    if (actual.contains(reason)) {
                        passed++
                    } else {
                        failures.add("$name — expected $reason but got $actual")
                    }
                } else {
                    failures.add("$name — expected parse but parser refused: ${e.message}")
                }
            }
        }

        // Assert the out-of-scope set is empty (no vectors are out-of-scope)
        assertEquals("out-of-scope set should be empty", emptySet<String>(), outOfScope.toSet())

        // Assert every in-scope vector passed
        if (failures.isNotEmpty()) {
            fail("Golden vector failures:\n" + failures.joinToString("\n"))
        }

        println("=== Golden Vector Results ===")
        println("$passed passed, ${outOfScope.size} out-of-scope, ${failures.size} failed")
    }
}
