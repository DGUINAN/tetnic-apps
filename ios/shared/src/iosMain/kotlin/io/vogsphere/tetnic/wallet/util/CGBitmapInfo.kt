package io.vogsphere.tetnic.wallet.util

import platform.CoreGraphics.CGBitmapInfo

/**
 * The two CoreGraphics bitmap-info bits every raw picture here is drawn with. The Kotlin/Native
 * bindings do not expose the `kCGImage*` constants by name in this build, so their C values are
 * kept under their C names here. The bytes are R, G, B, A: alpha last, 32-bit byte order big
 * (the row's bytes run in the same order the buffer fills them), so the context reads back what
 * was written.
 */
internal const val kCGImageAlphaPremultipliedLast: CGBitmapInfo = 1u
internal const val kCGBitmapByteOrder32Big: CGBitmapInfo = 0x4000u
