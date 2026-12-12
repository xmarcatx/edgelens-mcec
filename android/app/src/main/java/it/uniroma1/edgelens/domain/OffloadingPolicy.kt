package it.uniroma1.edgelens.domain

/**
 * Computational offloading decision (course slides "Deadlines: Edge vs Cloud"):
 *
 *   T_remote = D / BW + L + O / (R_peak * eta)
 *
 * and a remote path is feasible iff T_remote <= T_deadline.
 * AUTO mode picks the fastest feasible tier, using measured averages when
 * available (from the Benchmark screen) and the analytical model otherwise.
 */
object OffloadingPolicy {

    data class PathModel(
        val bandwidthMbps: Double,   // BW
        val rttMs: Double,           // L
        val peakGflops: Double,      // R_peak
        val efficiency: Double,      // eta in (0, 1]
    )

    /** Execution time in ms of a task with [dataBytes] input and [gflop] work on a path. */
    fun remoteTimeMs(dataBytes: Long, gflop: Double, path: PathModel): Double {
        require(path.bandwidthMbps > 0 && path.peakGflops > 0 && path.efficiency > 0)
        val transferMs = dataBytes * 8.0 / (path.bandwidthMbps * 1_000_000.0) * 1000.0
        val computeMs = gflop / (path.peakGflops * path.efficiency) * 1000.0
        return transferMs + path.rttMs + computeMs
    }

    fun isFeasible(timeMs: Double, deadlineMs: Double): Boolean = timeMs <= deadlineMs

    /** Default models: phone (no transfer), PC on Wi-Fi, cloud through the Internet. */
    val defaultModels: Map<ProcessingTier, PathModel> = mapOf(
        ProcessingTier.DEVICE to PathModel(bandwidthMbps = 1e9, rttMs = 0.0, peakGflops = 20.0, efficiency = 0.3),
        ProcessingTier.EDGE to PathModel(bandwidthMbps = 100.0, rttMs = 5.0, peakGflops = 200.0, efficiency = 0.5),
        ProcessingTier.CLOUD to PathModel(bandwidthMbps = 20.0, rttMs = 40.0, peakGflops = 400.0, efficiency = 0.5),
    )

    data class Decision(val tier: ProcessingTier, val estimatesMs: Map<ProcessingTier, Double>, val reason: String)

    /**
     * @param measuredMs average measured latency per tier (null if never measured)
     * @param available tiers currently reachable (DEVICE is always available)
     */
    fun choose(
        dataBytes: Long,
        gflop: Double,
        deadlineMs: Double,
        measuredMs: Map<ProcessingTier, Double?> = emptyMap(),
        available: Set<ProcessingTier> = setOf(ProcessingTier.DEVICE, ProcessingTier.EDGE, ProcessingTier.CLOUD),
        models: Map<ProcessingTier, PathModel> = defaultModels,
    ): Decision {
        val candidates = listOf(ProcessingTier.DEVICE, ProcessingTier.EDGE, ProcessingTier.CLOUD)
            .filter { it == ProcessingTier.DEVICE || it in available }
        val estimates = candidates.associateWith { tier ->
            measuredMs[tier] ?: remoteTimeMs(dataBytes, gflop, models.getValue(tier))
        }
        val feasible = estimates.filterValues { isFeasible(it, deadlineMs) }
        return if (feasible.isNotEmpty()) {
            val best = feasible.minBy { it.value }
            Decision(best.key, estimates, "fastest tier within the ${deadlineMs.toInt()} ms deadline")
        } else {
            val best = estimates.minBy { it.value }
            Decision(best.key, estimates, "no tier meets the deadline: using the fastest one")
        }
    }
}
