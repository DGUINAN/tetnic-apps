package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The views of the home of the app. Today's Home is `Money`, unchanged, and keeps its name in the code. */
enum class HomeView(val label: String) { Machines("My machines"), Groups("My groups"), Agents("My agents"), Money("My money") }

/**
 * Which views a person gets, and where they land — the rule from the design document (§2, "Who sees what"), in one
 * place so the switch, the landing and the memory of the last view cannot disagree.
 *
 * A person with the administrator right on at least one tetnic sees all four and lands on My machines. Everybody
 * else sees My agents and My money and lands on My money, which is today's Home, so nobody loses a page. The app
 * remembers the view that was open last — and forgets it politely if the rights changed under it.
 */
object HomeViews
{
    /** The views that have a page. A view joins the switch on the day its page is there: an empty page is worse than none. */
    val BUILT = setOf(HomeView.Machines, HomeView.Money)

    fun available(adminOnAnyTetnic: Boolean): List<HomeView> =
            (if (adminOnAnyTetnic) listOf(HomeView.Machines, HomeView.Groups, HomeView.Agents, HomeView.Money)
            else listOf(HomeView.Agents, HomeView.Money)).filter { it in BUILT }

    fun landing(adminOnAnyTetnic: Boolean): HomeView =
            if (adminOnAnyTetnic) HomeView.Machines else HomeView.Money

    /** The remembered view, if the person is still allowed it; otherwise the landing. */
    fun restore(adminOnAnyTetnic: Boolean, last: HomeView?): HomeView =
            last?.takeIf { it in available(adminOnAnyTetnic) } ?: landing(adminOnAnyTetnic)
}

@Composable
fun HomeViewSwitch(views: List<HomeView>, selected: HomeView, onSelect: (HomeView) -> Unit, modifier: Modifier = Modifier)
{
    if (views.size < 2) return          // one view is not a choice; the page is the app
    io.vogsphere.tetnic.wallet.ui.components.Segments(views.map { it.label }, views.indexOf(selected), modifier.padding(bottom = 10.dp)) { onSelect(views[it]) }
}

@Composable
fun ViewNeedsAttention(words: String, modifier: Modifier = Modifier)
{
    Text(words, style = MaterialTheme.typography.bodyMedium, modifier = modifier.padding(horizontal = 12.dp, vertical = 2.dp))
}
