package it.uniroma1.edgelens.data.local

import it.uniroma1.edgelens.domain.AnalysisResult
import it.uniroma1.edgelens.domain.DeviceOrientation
import it.uniroma1.edgelens.domain.GeoPoint
import it.uniroma1.edgelens.domain.LabelScore
import it.uniroma1.edgelens.domain.Observation
import it.uniroma1.edgelens.domain.ProcessingTier
import it.uniroma1.edgelens.domain.SyncState
import it.uniroma1.edgelens.domain.Weather

/** Pure (de)serialisation of the label list stored in a single column. */
object LabelCodec {
    fun encode(labels: List<LabelScore>): String =
        labels.joinToString(";") { "${it.label.replace("|", "/").replace(";", ",")}|${it.score}|${it.source}" }

    fun decode(raw: String): List<LabelScore> =
        raw.split(";").filter { it.isNotBlank() }.mapNotNull { part ->
            val p = part.split("|")
            if (p.size == 3) LabelScore(p[0], p[1].toFloatOrNull() ?: 0f, p[2]) else null
        }
}

fun ObservationEntity.toDomain(): Observation = Observation(
    id = id,
    imagePath = imagePath,
    createdAt = createdAt,
    location = if (latitude != null && longitude != null) GeoPoint(latitude, longitude, accuracyM ?: 0f) else null,
    orientation = DeviceOrientation(headingDeg = headingDeg, pitchDeg = pitchDeg, rollDeg = rollDeg),
    weather = if (temperatureC != null && weatherCode != null) Weather(temperatureC, windKmh ?: 0.0, weatherCode) else null,
    analysis = AnalysisResult(
        tier = ProcessingTier.valueOf(tier),
        labels = LabelCodec.decode(labels),
        sharpness = sharpness,
        brightness = brightness,
        edgeDensity = edgeDensity,
        faceCount = faceCount,
        dominantColor = dominantColor,
        latencyMs = latencyMs,
        serverMs = serverMs,
        bytesSent = bytesSent,
        bytesReceived = bytesReceived,
        classifier = classifier,
    ),
    syncState = SyncState.valueOf(syncState),
    remoteId = remoteId,
    note = note,
)

fun newObservationEntity(
    imagePath: String,
    location: GeoPoint?,
    orientation: DeviceOrientation,
    weather: Weather?,
    analysis: AnalysisResult,
    now: Long = System.currentTimeMillis(),
): ObservationEntity = ObservationEntity(
    imagePath = imagePath,
    createdAt = now,
    latitude = location?.latitude,
    longitude = location?.longitude,
    accuracyM = location?.accuracyM,
    headingDeg = orientation.headingDeg,
    pitchDeg = orientation.pitchDeg,
    rollDeg = orientation.rollDeg,
    temperatureC = weather?.temperatureC,
    windKmh = weather?.windKmh,
    weatherCode = weather?.weatherCode,
    labels = LabelCodec.encode(analysis.labels),
    tier = analysis.tier.name,
    latencyMs = analysis.latencyMs,
    serverMs = analysis.serverMs,
    bytesSent = analysis.bytesSent,
    bytesReceived = analysis.bytesReceived,
    sharpness = analysis.sharpness,
    brightness = analysis.brightness,
    edgeDensity = analysis.edgeDensity,
    faceCount = analysis.faceCount,
    dominantColor = analysis.dominantColor,
    classifier = analysis.classifier,
    syncState = SyncState.PENDING.name,
)
