package it.uniroma1.edgelens.domain

/** Where an image is analysed (2-tier = DEVICE/CLOUD, 3-tier adds EDGE). */
enum class ProcessingTier { DEVICE, EDGE, CLOUD, AUTO }

/** Upload state of a locally stored observation (offline-first). */
enum class SyncState { PENDING, SYNCED, FAILED }

data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float = 0f,
    val altitudeM: Double = 0.0,
)

/** Device orientation in degrees (Android convention, see OrientationMath). */
data class DeviceOrientation(
    val headingDeg: Float = 0f,          // yaw, 0 = magnetic North, clockwise (CW+)
    val pitchDeg: Float = 0f,            // rotation around X
    val rollDeg: Float = 0f,             // rotation around Y
    val pitchComplementaryDeg: Float = 0f, // pitch from our own gyro+acc complementary filter
    val accelerationMagnitude: Float = 9.81f,
    val isSteady: Boolean = true,        // low motion -> good moment for a sharp photo
)

data class Weather(val temperatureC: Double, val windKmh: Double, val weatherCode: Int) {
    val description: String
        get() = when (weatherCode) {
            0 -> "Clear sky"
            1, 2, 3 -> "Partly cloudy"
            45, 48 -> "Fog"
            in 51..67 -> "Rain"
            in 71..77 -> "Snow"
            in 80..82 -> "Showers"
            in 95..99 -> "Thunderstorm"
            else -> "Code $weatherCode"
        }
}

data class LabelScore(val label: String, val score: Float, val source: String)

/** Result of analysing one image on one tier, with the measured costs. */
data class AnalysisResult(
    val tier: ProcessingTier,
    val labels: List<LabelScore>,
    val sharpness: Double,
    val brightness: Double,
    val edgeDensity: Double,
    val faceCount: Int,
    val dominantColor: String?,
    val latencyMs: Double,       // end-to-end, measured on the phone
    val serverMs: Double?,       // processing time reported by edge/cloud
    val bytesSent: Long,
    val bytesReceived: Long,
    val classifier: String,
) {
    val networkMs: Double? get() = serverMs?.let { (latencyMs - it).coerceAtLeast(0.0) }
    val bestLabel: LabelScore? get() = labels.maxByOrNull { it.score }

    /** True when the best label reaches [CONFIDENCE_THRESHOLD]. */
    val isConfident: Boolean get() = (bestLabel?.score ?: 0f) >= CONFIDENCE_THRESHOLD

    /** Best label, "Uncertain" when the classifiers are not confident enough, "unknown" without labels. */
    val topLabel: String
        get() = bestLabel?.let { if (it.score >= CONFIDENCE_THRESHOLD) it.label else "Uncertain" } ?: "unknown"

    companion object {
        /** Below this score a label is shown as low confidence (MobileNet v1 top-1 is ~70%). */
        const val CONFIDENCE_THRESHOLD = 0.35f
    }
}

data class Observation(
    val id: Long,
    val imagePath: String,
    val createdAt: Long,
    val location: GeoPoint?,
    val orientation: DeviceOrientation,
    val weather: Weather?,
    val analysis: AnalysisResult,
    val syncState: SyncState,
    val remoteId: String?,
    val note: String,
)

/** An observation stored in the cloud (Firestore), possibly from another user. */
data class CloudObservation(
    val id: String,
    val uid: String,
    val label: String,
    val latitude: Double?,
    val longitude: Double?,
    val source: String,
    val createdAtMillis: Long,
)
