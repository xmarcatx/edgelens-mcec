package it.uniroma1.edgelens.benchmark

import android.content.Context
import android.os.BatteryManager
import it.uniroma1.edgelens.data.AnalysisService
import it.uniroma1.edgelens.data.local.BenchmarkDao
import it.uniroma1.edgelens.data.local.BenchmarkEntity
import it.uniroma1.edgelens.domain.ProcessingTier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import java.util.UUID

data class BenchmarkProgress(val tier: ProcessingTier, val run: Int, val total: Int, val lastLatencyMs: Double?)

/**
 * Evaluation: runs the same image N times on each tier and stores latency,
 * transferred bytes and battery charge used (BatteryManager charge counter).
 * Results can be exported as CSV and analysed with evaluation/analyze.py.
 */
class BenchmarkRunner(
    private val context: Context,
    private val analysis: AnalysisService,
    private val dao: BenchmarkDao,
) {
    private val battery = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    /** Remaining battery charge in µAh (Long.MIN_VALUE when unsupported, e.g. emulator). */
    private fun chargeMicroAh(): Long = battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)

    fun run(
        image: File,
        runsPerTier: Int,
        tiers: List<ProcessingTier> = listOf(ProcessingTier.DEVICE, ProcessingTier.EDGE, ProcessingTier.CLOUD),
    ): Flow<BenchmarkProgress> = flow {
        val session = UUID.randomUUID().toString().take(8)
        for (tier in tiers) {
            // Warm-up run, not recorded: the first request loads models and opens
            // connections (cold start) and would inflate mean and p95.
            runCatching { analysis.analyze(image, tier) }
            val before = chargeMicroAh()
            for (i in 1..runsPerTier) {
                val ts = System.currentTimeMillis()
                val entity = try {
                    val r = analysis.analyze(image, tier)
                    BenchmarkEntity(sessionId = session, tier = tier.name, timestamp = ts, latencyMs = r.latencyMs,
                        serverMs = r.serverMs, bytesSent = r.bytesSent, bytesReceived = r.bytesReceived, success = true)
                } catch (e: Exception) {
                    BenchmarkEntity(sessionId = session, tier = tier.name, timestamp = ts, latencyMs = 0.0,
                        serverMs = null, bytesSent = 0, bytesReceived = 0, success = false, error = e.message?.take(200))
                }
                val isLast = i == runsPerTier
                val after = if (isLast) chargeMicroAh() else 0L
                // null = not measurable (emulator, or batch too short for the charge counter)
                val energy = if (isLast && before > 0 && after > 0) (before - after).takeIf { it > 0 } else null
                dao.insert(if (energy != null) entity.copy(energyMicroAh = energy) else entity)
                emit(BenchmarkProgress(tier, i, runsPerTier, entity.latencyMs.takeIf { entity.success }))
            }
        }
    }

    suspend fun exportCsv(): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "edgelens_benchmark_${System.currentTimeMillis()}.csv")
        file.bufferedWriter().use { w ->
            w.appendLine("session,tier,timestamp,latency_ms,server_ms,network_ms,bytes_sent,success,energy_uah,error")
            for (b in dao.all()) {
                val net = b.serverMs?.let { (b.latencyMs - it).coerceAtLeast(0.0) }
                w.appendLine(listOf(b.sessionId, b.tier, b.timestamp, b.latencyMs, b.serverMs ?: "", net ?: "",
                    b.bytesSent, b.success, b.energyMicroAh ?: "", (b.error ?: "").replace(",", ";")).joinToString(","))
            }
        }
        return file
    }
}
