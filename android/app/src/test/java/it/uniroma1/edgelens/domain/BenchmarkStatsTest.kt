package it.uniroma1.edgelens.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BenchmarkStatsTest {
    private val values = listOf(10.0, 20.0, 30.0, 40.0, 100.0)

    @Test fun mean_median_percentile() {
        assertEquals(40.0, BenchmarkStats.mean(values), 1e-9)
        assertEquals(30.0, BenchmarkStats.median(values), 1e-9)
        assertEquals(25.0, BenchmarkStats.median(listOf(20.0, 30.0)), 1e-9)
        assertEquals(100.0, BenchmarkStats.percentile(values, 95.0), 1e-9)
        assertEquals(30.0, BenchmarkStats.percentile(values, 50.0), 1e-9)
    }

    @Test fun stdDev_sample() {
        assertEquals(35.355, BenchmarkStats.stdDev(values), 1e-3)
        assertEquals(0.0, BenchmarkStats.stdDev(listOf(5.0)), 1e-9)
    }

    @Test fun summarize_ignoresFailedRunsInLatency() {
        val samples = listOf(
            BenchmarkStats.Sample(100.0, 1000, true),
            BenchmarkStats.Sample(200.0, 3000, true),
            BenchmarkStats.Sample(0.0, 0, false),
        )
        val s = BenchmarkStats.summarize(ProcessingTier.EDGE, samples, energyMicroAh = 12)
        assertEquals(3, s.runs)
        assertEquals(1, s.failures)
        assertEquals(150.0, s.meanMs, 1e-9)
        assertEquals(2000.0, s.meanBytesSent, 1e-9)
        assertEquals(12L, s.energyMicroAh)
    }

    @Test fun empty_isZero() {
        assertEquals(0.0, BenchmarkStats.mean(emptyList()), 1e-9)
        assertEquals(0.0, BenchmarkStats.percentile(emptyList(), 95.0), 1e-9)
    }
}
