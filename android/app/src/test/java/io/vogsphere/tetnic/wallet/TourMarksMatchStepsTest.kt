package io.vogsphere.tetnic.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every mark on a page has a step, and every step has a mark — checked per PAGE, not per app.
 *
 * A tour is a pairing: `tour.json` names the steps of a page, the screen marks the elements of that page. The two
 * rot apart in three ways, all of them found by Claude's review of 2026-12-20: a mark with no step (Home's markets:
 * the overlay lights a card and Jag has nothing to say about it), a step with no mark in one of the two layouts
 * (Receive's code on a narrow phone, the engine on a tablet), and an id built in code that no plain scan sees
 * (`tourId`, `routeTourId`). A check that only asks "does this id exist somewhere" passes all three, so it asks per
 * page: the files that render a page must carry exactly the steps of that page.
 *
 * The table is by hand on purpose. It is the pairing that rots, and a test that derives it from the sources would
 * derive the same mistake.
 */
class TourMarksMatchStepsTest {
    private val screens = File("src/main/java/io/vogsphere/tetnic/wallet/ui/screens")
    private val assets = File("src/main/assets/tour.json")

    /** Which page each screen file renders. A file serving two pages carries the union of their steps. */
    private val fileToPages = mapOf(
        "HomeScreen.kt" to listOf("app/home"),
        "MyMachines.kt" to listOf("app/machines"),
        "DeepThinkScreen.kt" to listOf("app/deepthink"),
        "ResearchScreen.kt" to listOf("app/research"),
        "DecisionScreens.kt" to listOf("app/home", "app/decisions"),
        "Screens.kt" to listOf("app/wallet", "app/venues"),
        "PayScreens.kt" to listOf("app/send", "app/receive"),
        "ChatScreen.kt" to listOf("app/chat"),
        "PeopleScreens.kt" to listOf("app/chat"),
        "ManageScreen.kt" to listOf("app/manage", "app/admin"),
        "AdminHint.kt" to listOf("app/manage", "app/admin"),
        "PortalScreens.kt" to listOf("app/keys", "app/routes", "app/usage"),
        "UsageScreen.kt" to listOf("app/usage"),
        "ExplorerScreen.kt" to listOf("app/chain"),
        "MarketScreens.kt" to listOf("app/markets"),
        "MemoriesScreen.kt" to listOf("app/memories"),
        "TetnicsScreen.kt" to listOf("app/tetnics"),
        "MessageScreens.kt" to listOf("app/messages", "app/conversations", "app/allconversations"),
        "PlaygroundScreen.kt" to listOf("app/playground"),
        "LiveScreen.kt" to listOf("app/live"),
        "AdminScreens.kt" to listOf("app/log", "app/allkeys", "app/phones", "app/admin/telemetry"),
        "DevKeysScreen.kt" to listOf("app/devkeys"),
        "AboutScreen.kt" to listOf("app/about"),
        "BootstrapScreen.kt" to listOf("app/bootstrap"),
        "LoginApproveScreen.kt" to listOf("app/login"),
    )

    private val markRx = Regex("""\.tour\([^"]{0,40}"([A-Za-z0-9_]+)"""")
    private val idInCodeRx = Regex("""->\s*"([a-z]+)"""")

    /** The ids a screen builds in code: `tourId(group)` and `routeTourId(title)` map a name to an id. */
    private fun codeBuiltIds(text: String): Set<String> {
        val out = mutableSetOf<String>()
        for (fn in listOf("tourId", "routeTourId")) {
            val body = Regex("fun $fn\\b[\\s\\S]*?\\n\\}").find(text)?.value ?: continue
            out += idInCodeRx.findAll(body).map { it.groupValues[1] }
        }
        out -= "group"   // the `else -> "group"` fallback of tourId: a name we do not know, not a step
        return out
    }

    private fun stepsOf(page: String): Set<String> {
        val json = org.json.JSONObject(assets.readText()).getJSONObject("pages")
        assertTrue("tour.json has no page '$page' — the table is out of date", json.has(page))
        val steps = json.getJSONObject(page).getJSONArray("steps")
        return (0 until steps.length()).map { steps.getJSONObject(it).getString("id") }.toSet()
    }

    @Test fun everyPageCarriesExactlyTheStepsOfItsScreens() {
        assertTrue("no screens at ${screens.path} — run the test from the app module", screens.isDirectory)
        val pageToFiles = mutableMapOf<String, MutableSet<String>>()
        for ((file, pages) in fileToPages) pages.forEach { pageToFiles.getOrPut(it) { mutableSetOf() } += file }
        val marksOf = fileToPages.keys.associateWith { f ->
            val text = File(screens, f).readText()
            markRx.findAll(text).map { it.groupValues[1] }.toSet() + codeBuiltIds(text)
        }
        val problems = mutableListOf<String>()
        // A: a step of a page must be marked in at least one of the files that render it.
        for ((page, files) in pageToFiles) {
            val marks = files.flatMap { marksOf[it].orEmpty() }.toSet()
            (stepsOf(page) - marks).forEach { problems += "$page: step '$it' has no mark in ${files.joinToString()} (missing in a layout?)" }
        }
        // B: a mark must belong to some page that file renders, else the overlay lights it and Jag has nothing to say.
        for ((file, pages) in fileToPages) {
            val steps = pages.flatMap { stepsOf(it) }.toSet()
            (marksOf[file].orEmpty() - steps).forEach { problems += "$file: mark '$it' has no step in ${pages.joinToString()}" }
        }
        assertEquals(problems.joinToString("\n"), "", problems.joinToString("\n"))
    }

    /** The pairing must be complete app-wide: no page in tour.json is left out of the table above. */
    @Test fun everyPageInThePackIsCovered() {
        val json = org.json.JSONObject(assets.readText()).getJSONObject("pages")
        val covered = fileToPages.values.flatten().toSet()
        val pages = json.keys().asSequence().toSet()
        // app/admin/telemetry is the portal's own tour, shipped in the tetnic, not by a screen file here.
        val uncovered = pages - covered - setOf("app/admin/telemetry")
        assertTrue("pages in tour.json with no file in the table: $uncovered", uncovered.isEmpty())
    }
}
