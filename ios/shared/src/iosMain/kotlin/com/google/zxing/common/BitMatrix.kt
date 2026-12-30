package com.google.zxing.common

/** The squares of a code: true is black. */
class BitMatrix(val width: Int, val height: Int) {
    private val bits = BooleanArray(width * height)
    fun get(x: Int, y: Int): Boolean = bits[y * width + x]
    internal fun set(x: Int, y: Int, value: Boolean = true) { bits[y * width + x] = value }
}
