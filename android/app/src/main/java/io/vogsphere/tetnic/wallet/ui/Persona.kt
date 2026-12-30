package io.vogsphere.tetnic.wallet.ui

import android.content.Context
import io.vogsphere.tetnic.wallet.ui.screens.HomeView
import io.vogsphere.tetnic.wallet.wallet.Rights

/**
 * What a person mainly wants to do with the app. It decides what stands in front: the tabs, the first page, the short menu. It gives no
 * right and takes none, and wallets, keys and tetnics are the same in all of them. Every page stays reachable: what is not in front is
 * under "All pages" in the menu.
 *
 * @param tabs the tabs before the menu, the first one is where the app opens
 * @param menu the pages in the short menu; null: the whole menu, as it was before there was a choice
 */
enum class Persona(val label: String, val below: String, private val tabs: List<Dest>, private val menu: List<Dest>?, val homeView: HomeView?) {
    Talk("Talk to my AI", "Questions, writing, pictures, everyday help",
        listOf(Dest.Chat, Dest.Wallet), listOf(Dest.Memories), HomeView.Money),
    Business("Run my business", "Money, agents, and what was decided",
        listOf(Dest.Home, Dest.Playground, Dest.Wallet), listOf(Dest.Chat, Dest.Conversations, Dest.Decisions, Dest.Usage), HomeView.Money),
    Code("Write code", "Coding agents, their work and their access keys",
        listOf(Dest.Playground, Dest.Conversations, Dest.Keys), listOf(Dest.Chat, Dest.Messages, Dest.Usage, Dest.Memories), HomeView.Money),
    Markets("Money and markets", "Wallets, prices, buying and selling",
        listOf(Dest.Home, Dest.Markets, Dest.Wallet), listOf(Dest.Chat, Dest.Venues), HomeView.Money),
    Tetnics("Look after my tetnics", "Is everything running, and who has access",
        listOf(Dest.Home, Dest.Admin, Dest.Chat), listOf(Dest.Wallet, Dest.Keys, Dest.Decisions), HomeView.Machines),
    Everything("Show me everything", "All pages, for people who like to look inside",
        listOf(Dest.Home, Dest.Markets, Dest.Wallet, Dest.Chat, Dest.Manage, Dest.Admin), null, null);

    /** The tabs of this person. What a key may not use is not there; a tetnic that says nothing about it hides nothing. */
    fun tabs(r: Rights?): List<Dest> = (if (menu == null) tabs else tabs + Dest.Manage).filter { allowed(it, r) }

    /** Where the app opens, and where the way back ends. */
    fun start(r: Rights?): Dest = tabs(r).first()

    /** The pages in the short menu, or null when the whole menu is shown. An administrator finds the way to the Admin pages in every choice. */
    fun shortMenu(r: Rights?): List<Dest>? = menu?.let { m -> (ALWAYS + m + Dest.Admin).filter { it !in tabs(r) && allowed(it, r) } }

    companion object {
        /** Nobody may lose these, whatever was chosen: without them there is no way in, and no way to approve a sign-in. */
        val ALWAYS = listOf(Dest.Bootstrap, Dest.Tetnics, Dest.Login)

        fun allowed(d: Dest, r: Rights?): Boolean = when {
            d == Dest.Markets -> r == null || r.may("exchange")
            d == Dest.Admin || d.underAdmin() -> r?.admin == true
            else -> true
        }

        /** What was chosen on this phone; null while nobody was asked. */
        fun chosen(context: Context): Persona? =
            context.getSharedPreferences("look", Context.MODE_PRIVATE).getString("persona", null)?.let { n -> entries.firstOrNull { it.name == n } }

        fun choose(context: Context, p: Persona) =
            context.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putString("persona", p.name).apply()
    }
}
