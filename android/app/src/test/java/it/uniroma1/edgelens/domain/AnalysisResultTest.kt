package it.uniroma1.edgelens.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisResultTest {
    private fun result(vararg labels: LabelScore) = AnalysisResult(
        ProcessingTier.DEVICE, labels.toList(), 1.0, 1.0, 0.1, 0, null, 10.0, null, 0, 0, "test",
    )

    @Test fun confidentLabelIsShown() {
        val r = result(LabelScore("cup", 0.8f, "mlkit"), LabelScore("mug", 0.1f, "litert"))
        assertTrue(r.isConfident)
        assertEquals("cup", r.topLabel)
    }

    @Test fun lowConfidenceBecomesUncertain() {
        val r = result(LabelScore("shower curtain", 0.2f, "litert"))
        assertFalse(r.isConfident)
        assertEquals("Uncertain", r.topLabel)
        assertEquals("shower curtain", r.bestLabel?.label)
    }

    @Test fun thresholdIsInclusive() {
        assertTrue(result(LabelScore("x", AnalysisResult.CONFIDENCE_THRESHOLD, "t")).isConfident)
    }

    @Test fun noLabelsIsUnknown() {
        assertEquals("unknown", result().topLabel)
    }
}
