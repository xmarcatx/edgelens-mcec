package it.uniroma1.edgelens.domain

import kotlin.math.ceil
import kotlin.math.sqrt

/** Summary statistics of repeated measurements for one tier (evaluation). */
data class TierStats(
    val tier: ProcessingTier,
    val runs: Int,
    val failures: Int,
    val meanMs: Double,
    val medianMs: Double,
    val p95Ms: Double,
    val stdDevMs: Double,
    val meanBytesSent: Double,
    val energyMicroAh: Long?,
)

object BenchmarkStats {

    fun mean(values: List<Double>): Double = if (values.isEmpty()) 0.0 else values.sum() / values.size

    /** Nearest-rank percentile, p in (0, 100]. */
    fun percentile(values: List<Double>, p: Double): Double {
        require(p > 0 && p <= 100) { "p must be in (0, 100]" }
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 0) (s[m - 1] + s[m]) / 2.0 else s[m]
    }

    fun stdDev(values: List<Double>): Double {
        if (values.size < 2) return 0.0
        val mu = mean(values)
        return sqrt(values.sumOf { (it - mu) * (it - mu) } / (values.size - 1))
    }

    data class Sample(val latencyMs: Double, val bytesSent: Long, val success: Boolean)

    fun summarize(tier: ProcessingTier, samples: List<Sample>, energyMicroAh: Long? = null): TierStats {
        val ok = samples.filter { it.success }
        val lat = ok.map { it.latencyMs }
        return TierStats(
            tier = tier,
            runs = samples.size,
            failures = samples.size - ok.size,
            meanMs = mean(lat),
            medianMs = median(lat),
            p95Ms = percentile(lat.ifEmpty { listOf(0.0) }, 95.0),
            stdDevMs = stdDev(lat),
            meanBytesSent = mean(ok.map { it.bytesSent.toDouble() }),
            energyMicroAh = energyMicroAh,
        )
    }
}
