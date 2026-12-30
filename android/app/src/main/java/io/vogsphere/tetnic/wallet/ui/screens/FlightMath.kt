package io.vogsphere.tetnic.wallet.ui.screens

import io.vogsphere.tetnic.wallet.wallet.ChainClient
import kotlin.math.exp
import kotlin.math.sin

/**
 * The numbers behind the flight along the chain ([ChainFlight]), apart from the drawing so that they can be checked: how big and
 * how bright a block is for what it carries, how it fades into the distance, how a new one arrives, in which order the members'
 * lights go on, and whether the picture moves at all.
 */
object FlightMath {
    /** What a block carries: its entries, without the two that every block has. */
    fun carried(types: List<String>): Int = types.count { it !in ChainClient.ALWAYS }

    /** From 0 (carries nothing) towards 1: the first entries count most, a very full block is not ten times an ordinary one. */
    fun load(carried: Int): Float = if (carried <= 0) 0f else 1f - exp(-carried / 4f)

    /** Half the edge of a block's cube. [near]: 1 for the block in front, towards 0 away from it. [grown]: 0..1 while it arrives. */
    fun half(carried: Int, near: Float, grown: Float = 1f): Float = (0.40f + 0.26f * load(carried) + 0.10f * near.coerceIn(0f, 1f)) * grown.coerceIn(0f, 1f)

    /** How bright a block is drawn, 0..1: an empty one is dim glass, a full one shines; the one in front is never dim. */
    fun bright(carried: Int, near: Float = 0f): Float = (0.50f + 0.50f * load(carried)).coerceAtLeast(0.50f + 0.50f * near.coerceIn(0f, 1f)).coerceIn(0f, 1f)

    /** 1 for the block the eye rests on, falling off to both sides. [d]: blocks behind the one in front. */
    fun near(d: Float): Float = exp(-d * d * 1.5f)

    /** How much of a block is seen through the distance: behind the eye ([d] below 0) it is gone within a block. */
    fun fog(d: Float): Float = if (d < 0) (1f + d / 0.85f).coerceIn(0f, 1f).let { it * it } else exp(-d / 8.5f)

    /** How far a block that the group decided [since] seconds ago has come in, 0..1; at once when nothing may move. */
    fun arrived(since: Float, still: Boolean): Float {
        if (still) return 1f
        val k = (since / ARRIVES).coerceIn(0f, 1f)
        return 1f - (1f - k) * (1f - k) * (1f - k)
    }
    const val ARRIVES = 1.5f

    /**
     * How many of the members that signed have their light on. A block that was there already shows all; one that just arrived
     * ([since] seconds ago) gets them one after the other, once it has come to rest in front.
     */
    fun lit(signed: Int, since: Float?, still: Boolean): Int {
        if (signed <= 0) return 0
        if (still || since == null) return signed
        return ((since - LIGHTS_FROM) / LIGHT_EVERY).toInt().plus(1).coerceIn(0, signed).let { if (since < LIGHTS_FROM) 0 else it }
    }
    const val LIGHTS_FROM = 2.0f
    const val LIGHT_EVERY = 0.14f

    /** The soft light on the newest block: it breathes, and stands still when nothing may move. */
    fun breath(t: Float, still: Boolean): Float = if (still) 0.34f else 0.34f + 0.12f * sin(t * 1.6f)

    /** The part of the picture that is on the screen, 0..1, from its height there and its whole height. */
    fun seen(onScreen: Float, whole: Float): Float = if (whole <= 0f) 0f else (onScreen / whole).coerceIn(0f, 1f)

    /** Whether the picture moves: not when the phone is told to reduce motion, and not when (nearly) nothing of it is on the screen. */
    fun runs(still: Boolean, seen: Float): Boolean = !still && seen > 0.04f
}
