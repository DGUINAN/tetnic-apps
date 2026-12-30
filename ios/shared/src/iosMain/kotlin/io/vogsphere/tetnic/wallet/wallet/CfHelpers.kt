@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.vogsphere.tetnic.wallet.wallet

import kotlinx.cinterop.*
import platform.CoreFoundation.*

/** A (key, value) pair for cfArrayOf. */
infix fun CFTypeRef?.to(value: CFTypeRef?): Pair<CFTypeRef?, CFTypeRef?> = Pair(this, value)

/** Build a CFDictionary from (key, value) pairs. Caller releases. */
fun cfArrayOf(vararg pairs: Pair<CFTypeRef?, CFTypeRef?>): CFDictionaryRef = memScoped {
    val keys = allocArray<CFTypeRefVar>(pairs.size)
    val vals = allocArray<CFTypeRefVar>(pairs.size)
    pairs.forEachIndexed { i, (k, v) -> keys[i] = k; vals[i] = v }
    CFDictionaryCreate(kCFAllocatorDefault, keys, vals, pairs.size.toLong(),
        kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)!!
}

/** CFData -> ByteArray. */
fun cfDataToBytes(data: CFDataRef): ByteArray {
    val n = CFDataGetLength(data).toInt()
    val out = ByteArray(n)
    if (n > 0) {
        val ptr = CFDataGetBytePtr(data)!!
        for (i in 0 until n) out[i] = ptr[i].toByte()
    }
    return out
}

/** ByteArray -> CFData. Caller releases. */
fun bytesToCFData(bytes: ByteArray): CFDataRef = memScoped {
    if (bytes.isEmpty()) CFDataCreate(kCFAllocatorDefault, null, 0)!!
    else bytes.usePinned { CFDataCreate(kCFAllocatorDefault, it.addressOf(0).reinterpret<UByteVar>(), bytes.size.toLong())!! }
}

/** A CFString from a Kotlin string. Caller releases. */

/** Lowercase hex of a byte array. */
fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
