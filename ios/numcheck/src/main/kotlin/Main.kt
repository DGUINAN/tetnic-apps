import java.util.Random
import java.math.BigDecimal as JD
import java.math.BigInteger as JI
import sh.math.BigDecimal as SD
import sh.math.BigInteger as SI

val r = Random(20261227); var n = 0; var bad = 0; val seen = HashMap<String, Int>()
fun <T> run1(f: () -> T): String = try { f().toString() } catch (e: ArithmeticException) { "ArithmeticException" } catch (e: NumberFormatException) { "NumberFormatException" } catch (e: Exception) { e.javaClass.simpleName }
fun same(what: String, input: String, java: () -> Any?, mine: () -> Any?) { n++; val a = run1(java); val b = run1(mine); if (a != b) { bad++; val c = seen.merge(what, 1, Int::plus)!!; if (c <= 4) println("DIFFERENT $what($input): Java $a, mine $b") } }
fun digits(max: Int): String { val k = 1 + r.nextInt(max); return (1..k).map { if (r.nextInt(4) == 0) '0' else '0' + r.nextInt(10) }.joinToString("") }
fun num(): String { val s = if (r.nextInt(3) == 0) "-" else ""; val d = digits(listOf(3, 12, 30, 60)[r.nextInt(4)]); val f = if (r.nextInt(3) > 0) "." + digits(listOf(2, 8, 18)[r.nextInt(3)]) else ""; val e = if (r.nextInt(8) == 0) "E" + (r.nextInt(40) - 20) else ""; return s + d + f + e }
fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

fun main() {
    val edge = listOf("0", "-0", "0.0", "0.00", "1", "-1", "1E3", "1e-7", "0.000001", "0.0000001", "100", "1000000", "9223372036854775807", "9223372036854775808", "-9223372036854775808", "4294967296", "4294967295", "18446744073709551616", "0.5", "1.5", "2.5", "-2.5", "0.005", "1.005", "999999.999999", "", "-", "+5", "1.", ".5", "1..2", "abc", "1e", " 1", "٣", "٣.٥", "1E99999999999")
    for (t in edge) { same("parse", t, { JD(t) }, { SD(t) }); same("int", t, { JI(t) }, { SI(t) }) }
    val modes = java.math.RoundingMode.entries
    repeat(200_000) { i ->
        val x = if (i < 1300) edge[i % edge.size].let { if (run1 { JD(it) }.contains("Exc") ) "7" else it } else num(); val y = if (i < 1300) edge[(i / edge.size) % edge.size].let { if (run1 { JD(it) }.contains("Exc")) "3" else it } else num()
        val a = JD(x); val b = JD(y); val c = SD(x); val d = SD(y); val m = modes[r.nextInt(modes.size)]; val sm = sh.math.RoundingMode.valueOf(m.name); val s = r.nextInt(24) - 4; val p = 1 + r.nextInt(34); val xy = "$x, $y"
        when (i % 8) {
            0 -> { same("add", xy, { a.add(b) }, { c.add(d) }); same("subtract", xy, { a.subtract(b) }, { c.subtract(d) }); same("multiply", xy, { a.multiply(b) }, { c.multiply(d) }) }
            1 -> { same("divide", "$xy, $s, $m", { a.divide(b, s, m) }, { c.divide(d, s, sm) }); same("divide mode", "$xy, $m", { a.divide(b, m) }, { c.divide(d, sm) }) }
            2 -> { same("divide digits", "$xy, $p, $m", { a.divide(b, java.math.MathContext(p, m)) }, { c.divide(d, sh.math.MathContext(p, sm)) }); same("divide exact", xy, { a.divide(b) }, { c.divide(d) }) }
            3 -> { same("setScale", "$x, $s, $m", { a.setScale(s, m) }, { c.setScale(s, sm) }); same("round", "$x, $p, $m", { a.round(java.math.MathContext(p, m)) }, { c.round(sh.math.MathContext(p, sm)) }) }
            4 -> { same("strip", x, { a.stripTrailingZeros() }, { c.stripTrailingZeros() }); same("plain", x, { a.toPlainString() }, { c.toPlainString() }); same("plain strip", x, { a.stripTrailingZeros().toPlainString() }, { c.stripTrailingZeros().toPlainString() }); same("precision", x, { a.precision() }, { c.precision() }) }
            5 -> { same("left", "$x, $s", { a.movePointLeft(s) }, { c.movePointLeft(s) }); same("right", "$x, $s", { a.movePointRight(s) }, { c.movePointRight(s) }); same("whole", x, { a.toBigInteger() }, { c.toBigInteger() }); same("whole exact", x, { a.toBigIntegerExact() }, { c.toBigIntegerExact() }); same("long exact", x, { a.longValueExact() }, { c.longValueExact() }); same("long", x, { a.toLong() }, { c.toLong() }) }
            6 -> { same("compare", xy, { a.compareTo(b) }, { c.compareTo(d) }); same("equals", xy, { a == b }, { c == d }); same("double", x, { a.toDouble() }, { c.toDouble() }); same("remainder", xy, { a.remainder(b) }, { c.remainder(d) }); same("signum", x, { a.signum() }, { c.signum() }) }
            7 -> { val u = Double.fromBits(r.nextLong()); val v = (r.nextDouble() - 0.5) * Math.pow(10.0, r.nextInt(18).toDouble()); if (u.isFinite() && Math.abs(u) < 1e60 && Math.abs(u) > 1e-60) same("from double", "$u", { JD(u) }, { SD(u) }); same("from double", "$v", { JD(v) }, { SD(v) }); same("valueOf", "$v", { JD.valueOf(v) }, { SD.valueOf(v) }) }
        }
        val g = digits(70).let { if (r.nextInt(2) == 0) "-$it" else it }; val h = digits(40).let { if (r.nextInt(2) == 0) "-$it" else it }; val ga = JI(g); val ha = JI(h); val gs = SI(g); val hs = SI(h)
        if (i % 4 == 0) { same("big divide", "$g, $h", { ga.divide(ha) }, { gs.divide(hs) }); same("big remainder", "$g, $h", { ga.remainder(ha) }, { gs.remainder(hs) }); same("big mod", "$g, $h", { ga.mod(ha) }, { gs.mod(hs) })
            same("big bytes", g, { hex(ga.toByteArray()) }, { hex(gs.toByteArray()) }); val by = ByteArray(1 + r.nextInt(40)).also { r.nextBytes(it) }; same("from bytes", hex(by), { JI(by) }, { SI(by) }); same("from bytes +", hex(by), { JI(1, by) }, { SI(1, by) })
            same("big hex", g, { ga.toString(16) }, { gs.toString(16) }); same("bits", g, { ga.bitLength() }, { gs.bitLength() }); val q = r.nextInt(300); same("testBit", "$g, $q", { ga.testBit(q) }, { gs.testBit(q) }); same("big long", g, { ga.toLong() }, { gs.toLong() }) }
        // text
        val dv = when (r.nextInt(4)) { 0 -> r.nextDouble(); 1 -> (r.nextInt(2_000_000) - 1_000_000) / 1000.0; 2 -> (r.nextInt(20001) - 10000) / 200.0; else -> (r.nextDouble() - .5) * Math.pow(10.0, r.nextInt(20).toDouble()) }
        val f = listOf("%.2f", "%.1f", "%.0f", "%,.2f", "%,.0f", "%+.2f", "%8.3f", "%-9.1f|", "%09.2f", "%f", "%.8f", "%,.6f")[r.nextInt(12)]
        same("format $f", "$dv", { String.format(java.util.Locale.US, f, dv) }, { sh.lang.Format.of(f, arrayOf(dv)) }); same("format $f", x, { String.format(java.util.Locale.US, f, a) }, { sh.lang.Format.of(f, arrayOf(c)) })
        val l = r.nextLong() shr r.nextInt(64); val fl = listOf("%d", "%,d", "%05d", "%8d", "%-8d|", "%x", "%016x", "%X", "%+d", "%s", "%02x")[r.nextInt(11)]
        same("format $fl", "$l", { String.format(java.util.Locale.US, fl, l) }, { sh.lang.Format.of(fl, arrayOf(l)) }); same("format $fl", "${l.toInt()}", { String.format(java.util.Locale.US, fl, l.toInt()) }, { sh.lang.Format.of(fl, arrayOf(l.toInt())) }); same("format %02x byte", "${l.toByte()}", { "%02x".format(l.toByte()) }, { sh.lang.Format.of("%02x", arrayOf(l.toByte())) })
    }
    // JSON: what goes in comes out, and other programs read it the same way
    val texts = listOf("{\"a\":1,\"b\":[1,2.5,\"x\\u00e9\\n\\\"/\\\\\",null,true,{\"c\":-0.0}],\"e\":1e3,\"big\":123456789012345678901234567890,\"l\":9007199254740993,\"s\":\"\\ud83d\\ude00 ü\"}", "[]", "{}", " [ 1 , 2 ] ", "{\"a\":\"\"}", "[\"\\t\\b\\f\\r\"]", "[1.10, 100, 1E2, 0.1, 1.0]")
    for (t in texts) { val mine = if (t.trim().startsWith("{")) sh.json.JSONObject(t).toString() else sh.json.JSONArray(t).toString(); println("JSON $t\n  -> $mine"); same("json round trip", t, { mine }, { if (mine.startsWith("{")) sh.json.JSONObject(mine).toString() else sh.json.JSONArray(mine).toString() })
        same("json read by the other", t, { true }, { if (mine.startsWith("{")) org.json.JSONObject(mine).similar(org.json.JSONObject(t)) else org.json.JSONArray(mine).similar(org.json.JSONArray(t)) }) }
    for (t in listOf("{", "[1", "{\"a\"}", "{\"a\":}", "[1 2]", "\"x", "", "nul", "{\"a\":1}x")) println("JSON broken $t -> " + run1 { sh.json.JSONObject(t) })
    val o = sh.json.JSONObject("{\"n\":null,\"i\":\"12\",\"d\":\"1.5\",\"t\":\"TRUE\",\"z\":3.0,\"m\":12345678901}")
    println("optString(n)=${o.optString("n")} optInt(i)=${o.optInt("i")} optDouble(d)=${o.optDouble("d")} optBoolean(t)=${o.optBoolean("t")} optString(z)=${o.optString("z")} optLong(m)=${o.optLong("m")} optInt(m)=${o.optInt("m")} isNull(n)=${o.isNull("n")} has(n)=${o.has("n")} optString(x,null)=${o.optString("x", null)}")
    println("$n comparisons, $bad different: $seen")
}
