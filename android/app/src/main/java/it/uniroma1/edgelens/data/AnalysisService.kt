package it.uniroma1.edgelens.data

import android.os.SystemClock
import it.uniroma1.edgelens.data.firebase.AuthRepository
import it.uniroma1.edgelens.data.local.BenchmarkDao
import it.uniroma1.edgelens.data.remote.AnalysisResponseDto
import it.uniroma1.edgelens.data.remote.ApiFactory
import it.uniroma1.edgelens.data.settings.SettingsRepository
import it.uniroma1.edgelens.domain.AnalysisResult
import it.uniroma1.edgelens.domain.LabelScore
import it.uniroma1.edgelens.domain.OffloadingPolicy
import it.uniroma1.edgelens.domain.ProcessingTier
import it.uniroma1.edgelens.ml.ImageUtils
import it.uniroma1.edgelens.ml.MlKitLabeler
import it.uniroma1.edgelens.ml.OpenCvProcessor
import it.uniroma1.edgelens.ml.TfliteClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Runs the same analysis on the chosen tier and measures its cost:
 *  DEVICE: OpenCV + ML Kit + LiteRT on the phone (no network)
 *  EDGE  : POST /analyze to the edge node (PC on the LAN)
 *  CLOUD : POST /analyze to the Load Balancer (Compute Engine MIG)
 *  AUTO  : OffloadingPolicy (deadline-based) picks one of the three
 */
class AnalysisService(
    private val api: ApiFactory,
    private val settings: SettingsRepository,
    private val auth: AuthRepository,
    private val benchmarkDao: BenchmarkDao,
    private val tflite: TfliteClassifier,
    private val mlKit: MlKitLabeler,
) {
    /** Approximate work of the MobileNet + OpenCV pipeline (0.57 GFLOP MobileNet v1 + OpenCV). */
    private val taskGflop = 0.7

    suspend fun resolveTier(requested: ProcessingTier, imageBytes: Long): OffloadingPolicy.Decision {
        if (requested != ProcessingTier.AUTO) {
            return OffloadingPolicy.Decision(requested, emptyMap(), "chosen by the user")
        }
        val s = settings.current()
        val available = buildSet {
            add(ProcessingTier.DEVICE)
            if (isReachable(ProcessingTier.EDGE)) add(ProcessingTier.EDGE)
            if (isReachable(ProcessingTier.CLOUD)) add(ProcessingTier.CLOUD)
        }
        val measured = ProcessingTier.entries.filter { it != ProcessingTier.AUTO }
            .associateWith { benchmarkDao.averageLatency(it.name) }
        return OffloadingPolicy.choose(imageBytes, taskGflop, s.deadlineMs.toDouble(), measured, available)
    }

    suspend fun isReachable(tier: ProcessingTier): Boolean = withTimeoutOrNull(2_000) {
        val s = settings.current()
        runCatching {
            when (tier) {
                ProcessingTier.EDGE -> api.edge(s.edgeUrl).health().status == "ok"
                ProcessingTier.CLOUD -> api.cloud(s.cloudUrl).health().status == "ok"
                else -> true
            }
        }.getOrDefault(false)
    } ?: false

    suspend fun analyze(file: File, tier: ProcessingTier): AnalysisResult = when (tier) {
        ProcessingTier.DEVICE -> analyzeOnDevice(file)
        ProcessingTier.EDGE, ProcessingTier.CLOUD -> analyzeRemote(file, tier)
        ProcessingTier.AUTO -> analyze(file, resolveTier(ProcessingTier.AUTO, file.length()).tier)
    }

    private suspend fun analyzeOnDevice(file: File): AnalysisResult = withContext(Dispatchers.Default) {
        val start = SystemClock.elapsedRealtimeNanos()
        val bitmap = ImageUtils.loadUpright(file, 1024)
        coroutineScope {
            val mlKitLabels = async { runCatching { mlKit.label(bitmap) }.getOrDefault(emptyList()) }
            val nnLabels = async { tflite.classify(bitmap) }
            val metrics = OpenCvProcessor.metrics(bitmap)
            val labels = nnLabels.await() + mlKitLabels.await()
            AnalysisResult(
                tier = ProcessingTier.DEVICE,
                labels = labels,
                sharpness = metrics.sharpness,
                brightness = metrics.brightness,
                edgeDensity = metrics.edgeDensity,
                faceCount = 0,
                dominantColor = null,
                latencyMs = (SystemClock.elapsedRealtimeNanos() - start) / 1e6,
                serverMs = null,
                bytesSent = 0,
                bytesReceived = 0,
                classifier = if (tflite.isAvailable) "litert-mobilenet+mlkit" else "mlkit",
            )
        }
    }

    private suspend fun analyzeRemote(file: File, tier: ProcessingTier): AnalysisResult = withContext(Dispatchers.IO) {
        val s = settings.current()
        val authHeader = auth.authorizationHeader()
        val uid = auth.currentUser?.uid
        val start = SystemClock.elapsedRealtimeNanos()
        val part = ApiFactory.imagePart(file)
        val dto: AnalysisResponseDto = if (tier == ProcessingTier.EDGE) {
            api.edge(s.edgeUrl).analyze(authHeader, uid, part)
        } else {
            api.cloud(s.cloudUrl).analyze(authHeader, uid, part)
        }
        val latency = (SystemClock.elapsedRealtimeNanos() - start) / 1e6
        dto.toDomain(tier, latency, bytesSent = file.length())
    }

    private fun AnalysisResponseDto.toDomain(tier: ProcessingTier, latencyMs: Double, bytesSent: Long) = AnalysisResult(
        tier = tier,
        labels = labels.orEmpty().map { LabelScore(it.label, it.score, "${tier.name.lowercase()}-${classifier ?: "opencv"}") },
        sharpness = sharpness,
        brightness = brightness,
        edgeDensity = edgeDensity,
        faceCount = faceCount,
        dominantColor = dominantColor,
        latencyMs = latencyMs,
        serverMs = serverMs ?: processingMs,
        bytesSent = bytesSent,
        bytesReceived = 0, // response body size is negligible (~1 KB JSON)
        classifier = classifier ?: "opencv",
    )
}
