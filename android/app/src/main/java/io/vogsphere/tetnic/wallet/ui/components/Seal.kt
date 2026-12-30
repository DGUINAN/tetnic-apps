package io.vogsphere.tetnic.wallet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/*
 * The one way the app shows a consensus signature. Blocks in the explorer use it
 * now; proofs of the promotion schedule and the record that activates a currency are to use the same.
 */

/** Who signed: [signers] are member numbers out of [members]; [needed] of them make it the group's word. [verified]: the signature
 *  was checked against the group's keys of its time (true/false), or could not be (null). [names]: members by number, when known. */
data class Seal(val signers: List<Int>, val members: Int, val needed: Int, val verified: Boolean?, val generation: Long? = null,
                val names: Map<Int, String> = emptyMap()) {
    val enough: Boolean get() = needed > 0 && signers.distinct().size >= needed
    /** The whole state in one plain sentence, for the screen and for a screen reader. */
    fun says(): String = "signed by ${signers.distinct().size} of $members, $needed needed" + when {
        verified == false -> ": the signature is WRONG"
        verified == true && enough -> ": checked, this is the group's word"
        verified == true -> ": checked, but not enough members signed"
        else -> ": not checked here"
    }
}

/** A Merkle tree as the group built it: [layers] from the root (layer 0) down, a fingerprint or null where none is; [leaves] the
 *  places (layer, position) of the entries, in their order. */
data class MerkleView(val layers: List<List<String?>>, val leaves: List<Pair<Int, Int>>) {
    companion object {
        /** The places from a leaf up to the root, the way that proves it. */
        fun way(leaf: Pair<Int, Int>): List<Pair<Int, Int>> = generateSequence(leaf) { (l, p) -> if (l <= 0) null else l - 1 to p / 2 }.toList()
    }
}

/** Small: one square per member, lit when it signed. For lists. */
@Composable
fun SealDots(seal: Seal, dot: Dp = 9.dp) = Row(Modifier.semantics { contentDescription = seal.says() }, horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.CenterVertically) {
    if (seal.members in 1..16) repeat(seal.members) {
        Box(Modifier.size(dot).background(if (it in seal.signers) (if (seal.verified == false) Tet.Down else Tet.Green) else Tet.Line, RoundedCornerShape(3.dp)))
    }
    else Text("${seal.signers.distinct().size}/${seal.members}", color = Tet.Muted, style = Type.small)
}

/** The checked / wrong / not checked mark. */
@Composable
fun SealPill(seal: Seal) = when (seal.verified) {
    true -> if (seal.enough) Pill("signature checked", kind = PillKind.Ok) else Pill("too few signers", kind = PillKind.Bad)
    false -> Pill("signature wrong", kind = PillKind.Bad)
    null -> Pill("not checked")
}

/** Large: who signed, how many were needed, whether it was checked, with which keys; and, given a [tree], the Merkle tree under it,
 *  where tapping an entry lights the way that ties it to the signed root. */
@Composable
fun SealCard(seal: Seal, modifier: Modifier = Modifier.fillMaxWidth(), title: String = "Signed by the group", tree: MerkleView? = null,
             chosen: Int? = null, onChoose: ((Int) -> Unit)? = null) = QuietCard(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = Tet.Ink, style = Type.h, modifier = Modifier.weight(1f))
            SealPill(seal)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SealDots(seal, 14.dp)
            Text("${seal.signers.distinct().size} of ${seal.members}, ${seal.needed} needed", color = Tet.Ink, style = Type.small)
        }
        if (seal.names.isNotEmpty()) Text(seal.signers.distinct().sorted().joinToString(" · ") { seal.names[it] ?: "member ${it + 1}" }, color = Tet.Muted, style = Type.small)
        seal.generation?.let { Text("Checked against the group's keys of generation $it", color = Tet.Faint, style = Type.small) }
        if (tree != null && tree.layers.isNotEmpty()) {
            Text(if (chosen == null) "Tap an entry to see the way that proves it." else "The way from entry ${chosen + 1} to the signed fingerprint.",
                color = Tet.Muted, style = Type.small, modifier = Modifier.padding(top = 4.dp))
            MerkleTree(tree, chosen, onChoose ?: {})
        }
    }
}

/** The tree: the root on top, one dot for each fingerprint; the way of the chosen entry is bright. */
@Composable
fun MerkleTree(tree: MerkleView, chosen: Int?, onChoose: (Int) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val widest = tree.layers.maxOf { it.size }.coerceAtLeast(1)
    val wide = maxOf(maxWidth, 20.dp * widest); val step = 46.dp
    val way = chosen?.let { tree.leaves.getOrNull(it) }?.let { MerkleView.way(it).toSet() } ?: emptySet()
    val leaves = tree.leaves.withIndex().associate { (i, x) -> x to i }
    Box(Modifier.horizontalScroll(rememberScrollState())) {
        Canvas(Modifier.width(wide).height(step * (tree.layers.size - 1) + 28.dp)
            .semantics { contentDescription = "Merkle tree with ${tree.layers.size} layers and ${tree.leaves.size} entries" }
            .pointerInput(tree, chosen) { detectTapGestures { at ->
                fun place(l: Int, p: Int): Offset { val n = 1 shl l.coerceAtMost(20); return Offset(size.width * (p + 0.5f) / n, 14.dp.toPx() + l * step.toPx()) }
                leaves.minByOrNull { (place(it.key.first, it.key.second) - at).getDistance() }?.let { if ((place(it.key.first, it.key.second) - at).getDistance() < 30.dp.toPx()) onChoose(it.value) }
            } }) {
            fun place(l: Int, p: Int): Offset { val n = 1 shl l.coerceAtMost(20); return Offset(size.width * (p + 0.5f) / n, 14.dp.toPx() + l * step.toPx()) }
            val there = tree.layers.flatMapIndexed { l, row -> row.mapIndexedNotNull { p, h -> if (h == null) null else l to p } }
            there.filter { it.first > 0 }.forEach { (l, p) ->
                val bright = l to p in way
                drawLine(if (bright) Tet.Lime else Tet.Line, place(l, p), place(l - 1, p / 2), (if (bright) 3.dp else 1.5.dp).toPx())
            }
            there.forEach { (l, p) ->
                val bright = l to p in way; val leaf = l to p in leaves
                drawCircle(Tet.Card, 9.dp.toPx(), place(l, p))
                drawCircle(if (bright) Tet.Lime else if (leaf) Tet.Green else Tet.Teal.copy(alpha = 0.7f), (if (l == 0) 7.dp else 5.5.dp).toPx(), place(l, p))
            }
        }
    }
}
