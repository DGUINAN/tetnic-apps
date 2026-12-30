package io.vogsphere.tetnic.wallet.ui

/*
 * How much room the app has. Read once, at the top of the app, and handed down: no page measures for itself whether
 * it is "wide".
 */

/** Compact: a phone, or a foldable closed. Medium: a foldable open (about 721 dp). Expanded: a tablet, also lying down. */
enum class SizeClass { Compact, Medium, Expanded }

const val MEDIUM_FROM = 600
const val EXPANDED_FROM = 840

/** A column of text is not wider than this, in dp. */
const val READABLE = 640

/** A page of cards and graphs is not wider than this, in dp; what is left stays empty beside it. */
const val PAGE_MOST = 840

fun sizeClassOf(widthDp: Float): SizeClass = when { widthDp < MEDIUM_FROM -> SizeClass.Compact; widthDp < EXPANDED_FROM -> SizeClass.Medium; else -> SizeClass.Expanded }

/** One: a page alone. ListDetail: a list or a menu on the left and what was chosen beside it. Split: one page in two columns. */
enum class Panes { One, ListDetail, Split }

/** What stands side by side on the page of [dest]. Compact is always one pane, as it was. */
fun panesFor(size: SizeClass, dest: Dest): Panes = when {
    size == SizeClass.Compact -> Panes.One
    dest == Dest.Home -> Panes.Split
    else -> Panes.ListDetail
}

/** Whether the menu of Manage or Admin stands beside the page it opened. The memories, the developer keys, the decisions and the blockchain bring a list of their own. */
fun menuBeside(size: SizeClass, dest: Dest): Boolean =
    panesFor(size, dest) == Panes.ListDetail && dest != Dest.Memories && dest != Dest.DevKeys && dest != Dest.Decisions && dest != Dest.Chain && (dest == Dest.Manage || dest == Dest.Admin || dest.underManage() || dest.underAdmin())

/** The tabs stand in a rail on the left, and no longer in a bar below. */
fun railFor(size: SizeClass): Boolean = size != SizeClass.Compact

/** On Home the engine stands with the wallets on the right only where both columns are wide enough for cards. */
fun engineBesideWallets(size: SizeClass): Boolean = size == SizeClass.Expanded

/** Load key opened from Home has the whole page: on a tablet its form and what it will do stand side by side. Unfolded (medium) one column is all that fits. */
fun loadInTwoColumns(size: SizeClass): Boolean = size == SizeClass.Expanded
