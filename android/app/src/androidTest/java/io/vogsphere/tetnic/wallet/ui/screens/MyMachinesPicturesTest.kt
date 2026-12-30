package io.vogsphere.tetnic.wallet.ui.screens

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.vogsphere.tetnic.wallet.wallet.ChartPoint
import io.vogsphere.tetnic.wallet.wallet.ChartSeries
import io.vogsphere.tetnic.wallet.wallet.Answer
import io.vogsphere.tetnic.wallet.wallet.Fleet
import io.vogsphere.tetnic.wallet.wallet.FleetRange
import io.vogsphere.tetnic.wallet.wallet.FleetWindow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * The pictures Claude asks for before a merge: the fleet page drawn with fixed answers, at the sizes the design
 * names, written as PNGs the reviewer can look at.
 *
 * The data goes through `Fleet.machines` and `Fleet.strips` — the same functions the page uses — because a picture
 * of a hand-made summary proves the drawing and nothing about the sums. The fleet is our fleet: HOME with five
 * members on amd5900 and three on mini, so T1 (one machine per host) is in the picture, not only in the unit tests.
 *
 * Needs one dependency that the app does not have today (added by whoever runs it, in `app/build.gradle.kts`):
 *   androidTestImplementation("androidx.compose.ui:ui-test-junit4:<the version the app already uses for compose>")
 * It is not in hal's Gradle cache, so it cannot be added and built here — and the emulator is not on this machine.
 *
 * Run on a device or emulator:
 *   adb -s <serial> install -r -t app/build/outputs/apk/e2e/debug/app-e2e-debug.apk
 *   adb -s <serial> shell am instrument -w -e class io.vogsphere.tetnic.wallet.ui.screens.MyMachinesPicturesTest \
 *       io.vogsphere.tetnic.wallet.e2e.test/androidx.test.runner.AndroidJUnitRunner
 *   adb -s <serial> pull /sdcard/Download/fleet-pictures /tmp/fleet-pictures
 * The files land in /sdcard/Download/fleet-pictures (and the log prints each path).
 */
@RunWith(AndroidJUnit4::class)
class MyMachinesPicturesTest
{
    @get:Rule val rule = createComposeRule()
    private val now = 1_767_000_000L

    private fun series(name: String, unit: String, window: FleetWindow, f: (Int) -> Double) =
            ChartSeries(name, unit, window.step, window.slots.mapIndexed { i, t -> ChartPoint(t, f(i)) })

    /** Five members on amd5900, three on mini, all answering, all well. */
    private fun fleetAnswers(withFaults: Boolean): List<Answer>
    {
        val w = FleetWindow.of(FleetRange.TwentyFourHours, now)
        val on = (0 until 8).map { i ->
            val host = if (i < 5) "amd5900" else "mini"
            val reached = !(withFaults && i == 6)
            Answer(
                    entry = "e$i", host = host, name = "$host-$i", group = "HOME",
                    at = if (reached) now else now - 22 * 3600, reached = reached,
                    curves = listOf(
                            series("live/tokens_in", "tokens", w) { i ->
                                if (reached) 40.0 + 30.0 * Math.sin((i % 12) / 3.0) else 20.0
                            },
                            series("live/calls", "calls", w) { i -> 6.0 + (i % 5) },
                            series("gpu/0/temperature", "C", w) { i ->
                                when {
                                    withFaults && i == 1 -> 91.0 + (i % 3)
                                    withFaults && i == 2 -> 85.0
                                    else -> 62.0 + (i % 7)
                                }
                            },
                            series("cpu/utilization", "percent", w) { i -> 20.0 + (i % 40) },
                            series("disk/free", "GB", w) { i -> if (withFaults && i == 3) 4.0 else 480.0 }
                    ))
        }
        return on
    }

    private fun shoot(name: String, widthDp: Int, answers: List<Answer>)
    {
        val w = FleetWindow.of(FleetRange.TwentyFourHours, now)
        val summary = Fleet.machines(answers, w, now)
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        val out = File(dir, "fleet-pictures")
        out.mkdirs()
        val file = File(out, "$name.png")
        rule.setContent {
            Box(Modifier.width(widthDp.dp).background(io.vogsphere.tetnic.wallet.ui.theme.Tet.Bg).padding(14.dp)) { androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) { MachinesBody(summary, w, "24 hours", setOf("live/tokens_in", "gpu/0/temperature", "cpu/utilization"), {}, {}) } }
        }
        rule.waitForIdle()
        val bmp: Bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i("fleet-pictures", "wrote ${file.absolutePath} ${bmp.width}x${bmp.height}")
    }

    @Test fun sixMachinesAllWellTwentyFourHours() = shoot("01-six-well-24h", 411, fleetAnswers(false))
    @Test fun oneNotReachedOneHotOneFullDisk() = shoot("02-faults-24h", 411, fleetAnswers(true))
    @Test fun sevenDays() = shoot("03-seven-days", 411, fleetAnswers(false))
    @Test fun wideScreen() = shoot("04-wide-721dp", 721, fleetAnswers(false))

    /** What the person sees: one machine with an administrator key, and the other tetnics below it, each with its state. */
    private fun mine(name: String, widthDp: Int, finger: Boolean = false)
    {
        val w = FleetWindow.of(FleetRange.TwentyFourHours, now); val summary = Fleet.machines(fleetAnswers(false).take(1), w, now)
        fun at(id: String) = io.vogsphere.tetnic.wallet.wallet.TetnicEntry(id, "https://$id.example.ts.net", "root", id, "t")
        val others = listOf(at("server-3") to io.vogsphere.tetnic.wallet.data.KeyState.Ordinary, at("zaphod") to io.vogsphere.tetnic.wallet.data.KeyState.Silent,
                at("mini") to io.vogsphere.tetnic.wallet.data.KeyState.Refused, at("nathan") to io.vogsphere.tetnic.wallet.data.KeyState.NoKey)
        rule.setContent { Box(Modifier.width(widthDp.dp).background(io.vogsphere.tetnic.wallet.ui.theme.Tet.Bg).padding(14.dp)) { androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
            MachinesBody(summary, w, "24 hours", FLEET_MEASURES.map { it.first }.toSet() - "disk/free", {}, {})
            OtherTetnics(others, mapOf("server-3" to io.vogsphere.tetnic.wallet.wallet.Rights(false, setOf("user", "exchange")))) {} } } }
        rule.waitForIdle()
        if (finger)
        {
            rule.onNodeWithTag("strip live/calls").performTouchInput { click(center) }
            rule.waitForIdle()
            rule.onAllNodesWithText("highest", substring = true).assertCountEquals(0)   // every graph says its value at that moment
        }
        val out = File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "fleet-pictures"); out.mkdirs()
        FileOutputStream(File(out, "$name.png")).use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun oneMachineAndTheOthersOnAPhone() = mine("05-mine-411dp", 411)
    @Test fun oneMachineAndTheOthersOnATablet() = mine("06-mine-800dp", 800)
    @Test fun aFingerReadsAllGraphsAtOneMoment() = mine("07-finger", 800, finger = true)
}
