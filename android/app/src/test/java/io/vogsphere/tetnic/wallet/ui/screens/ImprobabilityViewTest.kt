package io.vogsphere.tetnic.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The parser of the Improbability runner's one document (the telemetry contract v0.3). The rule the page is built on,
 * is this: a number that was not measured is shown as "not measured", never as zero —
 * so a null in the document has to arrive as a null in the view. And a document that is not a document must not take
 * the screen down with it.
 */
class ImprobabilityViewTest
{
    private val replay = """
    { "source": "replay",
      "runner": { "name": "improbability-lab", "build": "exp9", "model": "qwen4-35b-a3b", "machine": "server-2" },
      "summary": { "prompts": 12, "tokens": 3000 },
      "prediction": { "strategies": [
        { "id": "prefix", "label": "Prefix cache", "kind": "cache", "hit_rate": 0.62, "full_cover": null,
          "share_of_tokens": 0.31, "entries": 120,
          "series": [ { "t": 1, "hit_rate": 0.60 }, { "t": 2, "hit_rate": null }, { "t": 3, "hit_rate": 0.70 } ] },
        { "id": "no-measure", "label": "Not measured", "kind": "cache", "hit_rate": null } ] },
      "prefill": { "series": [ { "t": 1, "tok_per_s": 812.5 } ] },
      "decode":  { "series": [ { "t": 1, "tok_per_s": 21.5 } ] },
      "kv":      { "series": [] },
      "knobs": [ { "id": "agreement_audit", "label": "Agreement audit", "value": false, "writable": true,
                   "kind": "fenced", "limit": null } ] }
    """

    @Test fun aReplayDocumentParsesWithItsStrategiesAndSeries()
    {
        val v = ImprobabilityView.of(replay)
        assertNotNull("the document parses", v)
        assertEquals("the page says where the numbers come from", "replay", v!!.source)
        assertEquals("the runner line is built from what is there",
                "improbability-lab · exp9 · qwen4-35b-a3b · server-2", v.runner)
        assertEquals("both strategies are kept, named", 2, v.strategies.size)
        assertEquals("prefix", v.strategies[0].id)
        assertEquals(0.62, v.strategies[0].hit!!, 1e-9)
        assertEquals("a series keeps its points", 3, v.strategies[0].series.size)
        assertEquals("one prefill sample", 1, v.prefill.size)
        assertEquals("an empty series is empty, not missing", 0, v.kv.size)
    }

    @Test fun aFieldThatWasNotMeasuredStaysNullAndIsNeverZero()
    {
        val v = ImprobabilityView.of(replay)!!
        assertNull("a null in the document is a null in the view, so the screen can say not measured",
                v.strategies[1].hit)
        assertNull("and the same inside a series", v.strategies[0].series[1].second)
        assertNull("a strategy with no full_cover has none", v.strategies[0].cover)
    }

    @Test fun aFencedKnobWithNoLimitIsFencedAndSaysWhatItGates()
    {
        val v = ImprobabilityView.of(replay)!!
        assertEquals("one knob", 1, v.knobs.size)
        val k = v.knobs[0]
        assertEquals("agreement_audit", k.id)
        assertEquals("fenced with no limit approved", true, k.fenced)
        assertEquals("this setting", k.limitMetric)
    }

    @Test fun aMalformedDocumentIsNothingAndNotACrash()
    {
        assertNull("not JSON at all", ImprobabilityView.of("{ this is not json"))
        assertNull("an empty body", ImprobabilityView.of(""))
        assertNull("the door's error answer", ImprobabilityView.of("""{"error":"no runner telemetry configured"}"""))
    }

    @Test fun aDocumentWithNothingInItParsesAsAnEmptyView()
    {
        val v = ImprobabilityView.of("{}")
        assertNotNull("an empty document is a view with nothing in it, not a failure", v)
        assertEquals("unknown", v!!.source)
        assertEquals("", v.runner)
        assertEquals(0, v.strategies.size)
    }
}
