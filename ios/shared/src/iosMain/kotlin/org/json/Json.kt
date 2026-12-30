package org.json

/** org.json as Android has it, as far as the app uses it: same names, same conversions, same text ("/" is written as "\/", as Android does). */
class JSONException(message: String, cause: Throwable? = null) : Exception(message, cause)

private fun wrap(v: Any?): Any = when (v) {
    null -> JSONObject.NULL
    is JSONObject, is JSONArray, is String, is Boolean, is Number -> v
    is Map<*, *> -> JSONObject(v)
    is Collection<*> -> JSONArray(v)
    is Array<*> -> JSONArray(v.asList())
    else -> v.toString()
}
private fun str(v: Any?): String? = when (v) { null -> null; is String -> v; is Number -> number(v); else -> v.toString() }
private fun num(v: Any?): Number? = when (v) { is Number -> v; is String -> v.toDoubleOrNull(); else -> null }
private fun int(v: Any?): Int? = when (v) { is Int -> v; is Double -> v.toInt(); is Number -> v.toInt(); is String -> v.toDoubleOrNull()?.toInt(); else -> null }
private fun long(v: Any?): Long? = when (v) { is Long -> v; is Number -> v.toLong(); is String -> v.toLongOrNull() ?: v.toDoubleOrNull()?.toLong(); else -> null }
private fun bool(v: Any?): Boolean? = when { v is Boolean -> v; v is String && v.equals("true", true) -> true; v is String && v.equals("false", true) -> false; else -> null }
private fun number(n: Number): String {
    if (n is Double || n is Float) {
        val d = n.toDouble()
        if (d.isNaN() || d.isInfinite()) throw JSONException("Forbidden numeric value: $n")
        if (d == 0.0 && 1 / d < 0) return "-0"
        if (d == d.toLong().toDouble()) return d.toLong().toString()
    }
    return n.toString()
}
private fun checked(v: Any): Any { if (v is Number) number(v); return v }

private fun quoted(s: String, out: StringBuilder) {
    out.append('"')
    for (c in s) when (c) {
        '"', '\\', '/' -> out.append('\\').append(c)
        '\t' -> out.append("\\t"); '\b' -> out.append("\\b"); '\n' -> out.append("\\n"); '\r' -> out.append("\\r"); '\u000C' -> out.append("\\f")
        else -> if (c.code <= 0x1F) out.append("\\u").append(c.code.toString(16).padStart(4, '0')) else out.append(c)
    }
    out.append('"')
}
private fun write(v: Any?, out: StringBuilder, indent: Int, depth: Int) {
    fun line(d: Int) { if (indent > 0) { out.append('\n'); repeat(d * indent) { out.append(' ') } } }
    when (v) {
        null, JSONObject.NULL -> out.append("null")
        is JSONObject -> {
            out.append('{'); var first = true
            for ((k, x) in v.map) { if (!first) out.append(','); first = false; line(depth + 1); quoted(k, out); out.append(if (indent > 0) ": " else ":"); write(x, out, indent, depth + 1) }
            if (!first) line(depth); out.append('}')
        }
        is JSONArray -> {
            out.append('['); var first = true
            for (x in v.list) { if (!first) out.append(','); first = false; line(depth + 1); write(x, out, indent, depth + 1) }
            if (!first) line(depth); out.append(']')
        }
        is Boolean -> out.append(v.toString())
        is Number -> out.append(number(v))
        else -> quoted(v.toString(), out)
    }
}

class JSONObject() {
    internal val map = LinkedHashMap<String, Any>()

    constructor(text: String) : this() {
        val v = JSONTokener(text).nextValue()
        if (v !is JSONObject) throw JSONException("Value $v cannot be converted to JSONObject")
        map.putAll(v.map)
    }
    constructor(from: Map<*, *>) : this() { for ((k, v) in from) map[k as String] = wrap(v) }

    fun length() = map.size
    fun keys(): Iterator<String> = map.keys.iterator()
    fun names(): JSONArray? = if (map.isEmpty()) null else JSONArray(map.keys)
    fun has(k: String) = k in map
    fun isNull(k: String) = map[k].let { it == null || it === NULL }
    fun remove(k: String): Any? = map.remove(k)

    fun put(k: String, v: Any?): JSONObject { if (v == null) map.remove(k) else map[k] = checked(v); return this }
    fun putOpt(k: String?, v: Any?): JSONObject = if (k == null || v == null) this else put(k, v)

    fun opt(k: String?): Any? = map[k]
    fun get(k: String): Any = map[k] ?: throw JSONException("No value for $k")
    private fun <T> need(k: String, type: String, v: T?): T { get(k); return v ?: throw JSONException("Value ${map[k]} at $k of type ${map[k]!!::class.simpleName} cannot be converted to $type") }

    fun optString(k: String?, or: String = ""): String = str(map[k]) ?: or
    fun optString(k: String?, or: Nothing?): String? = str(map[k])
    fun getString(k: String): String = need(k, "String", str(map[k]))
    fun optInt(k: String?, or: Int = 0): Int = int(map[k]) ?: or
    fun getInt(k: String): Int = need(k, "int", int(map[k]))
    fun optLong(k: String?, or: Long = 0L): Long = long(map[k]) ?: or
    fun getLong(k: String): Long = need(k, "long", long(map[k]))
    fun optDouble(k: String?, or: Double = Double.NaN): Double = num(map[k])?.toDouble() ?: or
    fun getDouble(k: String): Double = need(k, "double", num(map[k])?.toDouble())
    fun optBoolean(k: String?, or: Boolean = false): Boolean = bool(map[k]) ?: or
    fun getBoolean(k: String): Boolean = need(k, "boolean", bool(map[k]))
    fun optJSONObject(k: String?): JSONObject? = map[k] as? JSONObject
    fun getJSONObject(k: String): JSONObject = need(k, "JSONObject", map[k] as? JSONObject)
    fun optJSONArray(k: String?): JSONArray? = map[k] as? JSONArray
    fun getJSONArray(k: String): JSONArray = need(k, "JSONArray", map[k] as? JSONArray)

    override fun toString(): String = StringBuilder().also { write(this, it, 0, 0) }.toString()
    fun toString(indent: Int): String = StringBuilder().also { write(this, it, indent, 0) }.toString()

    companion object {
        val NULL: Any = object {
            override fun equals(other: Any?) = other === this || other == null
            override fun hashCode() = 0
            override fun toString() = "null"
        }
        fun quote(s: String?): String = if (s == null) "\"\"" else StringBuilder().also { quoted(s, it) }.toString()
    }
}

class JSONArray() {
    internal val list = ArrayList<Any?>()

    constructor(text: String) : this() {
        val v = JSONTokener(text).nextValue()
        if (v !is JSONArray) throw JSONException("Value $v cannot be converted to JSONArray")
        list.addAll(v.list)
    }
    constructor(from: Collection<*>) : this() { for (v in from) list.add(wrap(v)) }

    fun length() = list.size
    fun put(v: Any?): JSONArray { list.add(v?.let(::checked)); return this }
    fun put(i: Int, v: Any?): JSONArray { while (list.size <= i) list.add(null); list[i] = v?.let(::checked); return this }
    fun remove(i: Int): Any? = if (i in list.indices) list.removeAt(i) else null
    fun isNull(i: Int) = opt(i).let { it == null || it === JSONObject.NULL }

    fun opt(i: Int): Any? = list.getOrNull(i)
    fun get(i: Int): Any = opt(i) ?: throw JSONException("Value at $i is null or out of range [0..${list.size})")
    private fun <T> need(i: Int, type: String, v: T?): T { get(i); return v ?: throw JSONException("Value ${list[i]} at $i cannot be converted to $type") }

    fun optString(i: Int, or: String = ""): String = str(opt(i)) ?: or
    fun getString(i: Int): String = need(i, "String", str(opt(i)))
    fun optInt(i: Int, or: Int = 0): Int = int(opt(i)) ?: or
    fun getInt(i: Int): Int = need(i, "int", int(opt(i)))
    fun optLong(i: Int, or: Long = 0L): Long = long(opt(i)) ?: or
    fun getLong(i: Int): Long = need(i, "long", long(opt(i)))
    fun optDouble(i: Int, or: Double = Double.NaN): Double = num(opt(i))?.toDouble() ?: or
    fun getDouble(i: Int): Double = need(i, "double", num(opt(i))?.toDouble())
    fun optBoolean(i: Int, or: Boolean = false): Boolean = bool(opt(i)) ?: or
    fun getBoolean(i: Int): Boolean = need(i, "boolean", bool(opt(i)))
    fun optJSONObject(i: Int): JSONObject? = opt(i) as? JSONObject
    fun getJSONObject(i: Int): JSONObject = need(i, "JSONObject", opt(i) as? JSONObject)
    fun optJSONArray(i: Int): JSONArray? = opt(i) as? JSONArray
    fun getJSONArray(i: Int): JSONArray = need(i, "JSONArray", opt(i) as? JSONArray)

    override fun toString(): String = StringBuilder().also { write(this, it, 0, 0) }.toString()
    fun toString(indent: Int): String = StringBuilder().also { write(this, it, indent, 0) }.toString()
    override fun equals(other: Any?) = other is JSONArray && other.list == list
    override fun hashCode() = list.hashCode()
}

class JSONTokener(private val s: String) {
    private var i = if (s.startsWith("\uFEFF")) 1 else 0
    private fun bad(m: String): Nothing = throw JSONException("$m at character $i")
    private fun space() { while (i < s.length && s[i] in " \t\r\n") i++ }

    fun nextValue(): Any = value(0)

    private fun value(depth: Int): Any {
        if (depth > 200) bad("Nested too deeply")
        space()
        if (i >= s.length) bad("End of input")
        when (val c = s[i]) {
            '{' -> {
                i++; val o = JSONObject(); space()
                if (i < s.length && s[i] == '}') { i++; return o }
                while (true) {
                    space(); if (i >= s.length || s[i] != '"') bad("Expected a name"); i++
                    val k = text(); space()
                    if (i >= s.length || s[i] != ':') bad("Expected ':' after $k"); i++
                    o.map[k] = value(depth + 1); space()
                    if (i >= s.length) bad("Unterminated object")
                    when (s[i++]) { ',' -> continue; '}' -> return o; else -> bad("Unterminated object") }
                }
            }
            '[' -> {
                i++; val a = JSONArray(); space()
                if (i < s.length && s[i] == ']') { i++; return a }
                while (true) {
                    a.list.add(value(depth + 1)); space()
                    if (i >= s.length) bad("Unterminated array")
                    when (s[i++]) { ',' -> continue; ']' -> return a; else -> bad("Unterminated array") }
                }
            }
            '"' -> { i++; return text() }
            else -> {
                val from = i
                while (i < s.length && s[i] !in "{}[]/\\:,=;# \t\r\n\"") i++
                val w = s.substring(from, i)
                if (w.isEmpty()) bad("Unexpected '$c'")
                if (w.equals("null", true)) return JSONObject.NULL
                if (w.equals("true", true)) return true
                if (w.equals("false", true)) return false
                if ('.' !in w) w.toLongOrNull()?.let { return if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else it }
                return w.toDoubleOrNull() ?: w
            }
        }
    }

    private fun text(): String {
        val out = StringBuilder()
        while (i < s.length) when (val c = s[i++]) {
            '"' -> return out.toString()
            '\\' -> {
                if (i >= s.length) bad("Unterminated escape")
                when (val e = s[i++]) {
                    'u' -> { if (i + 4 > s.length) bad("Unterminated escape"); out.append((s.substring(i, i + 4).toIntOrNull(16) ?: bad("Invalid escape")).toChar()); i += 4 }
                    't' -> out.append('\t'); 'b' -> out.append('\b'); 'n' -> out.append('\n'); 'r' -> out.append('\r'); 'f' -> out.append('\u000C')
                    else -> out.append(e)
                }
            }
            else -> out.append(c)
        }
        bad("Unterminated string")
    }
}
