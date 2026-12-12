package it.uniroma1.edgelens.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OffloadingPolicyTest {

    @Test fun remoteTime_isTransferPlusLatencyPlusCompute() {
        // 1 MB over 8 Mbps = 1000 ms; RTT 50 ms; 10 GFLOP at 100 GFLOP/s * 0.5 = 200 ms
        val path = OffloadingPolicy.PathModel(bandwidthMbps = 8.0, rttMs = 50.0, peakGflops = 100.0, efficiency = 0.5)
        assertEquals(1250.0, OffloadingPolicy.remoteTimeMs(1_000_000, 10.0, path), 1e-6)
    }

    @Test fun feasibility() {
        assertTrue(OffloadingPolicy.isFeasible(100.0, 100.0))
        assertFalse(OffloadingPolicy.isFeasible(100.1, 100.0))
    }

    @Test fun choose_prefersMeasuredFastestFeasibleTier() {
        val d = OffloadingPolicy.choose(
            dataBytes = 300_000, gflop = 0.7, deadlineMs = 200.0,
            measuredMs = mapOf(ProcessingTier.DEVICE to 180.0, ProcessingTier.EDGE to 60.0, ProcessingTier.CLOUD to 400.0),
        )
        assertEquals(ProcessingTier.EDGE, d.tier)
    }

    @Test fun choose_excludesUnavailableTiers() {
        val d = OffloadingPolicy.choose(
            dataBytes = 300_000, gflop = 0.7, deadlineMs = 200.0,
            measuredMs = mapOf(ProcessingTier.DEVICE to 180.0, ProcessingTier.EDGE to 60.0),
            available = setOf(ProcessingTier.DEVICE),
        )
        assertEquals(ProcessingTier.DEVICE, d.tier)
        assertEquals(setOf(ProcessingTier.DEVICE), d.estimatesMs.keys)
    }

    @Test fun choose_fallsBackToFastestWhenNothingMeetsDeadline() {
        val d = OffloadingPolicy.choose(
            dataBytes = 300_000, gflop = 0.7, deadlineMs = 10.0,
            measuredMs = mapOf(ProcessingTier.DEVICE to 180.0, ProcessingTier.EDGE to 60.0, ProcessingTier.CLOUD to 400.0),
        )
        assertEquals(ProcessingTier.EDGE, d.tier)
        assertTrue(d.reason.startsWith("no tier"))
    }
}
