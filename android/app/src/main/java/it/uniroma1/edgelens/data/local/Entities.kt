package it.uniroma1.edgelens.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Local copy of an observation (offline-first: written before any upload). */
@Entity(tableName = "observations")
data class ObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val imagePath: String,
    val createdAt: Long,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyM: Float?,
    val headingDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
    val temperatureC: Double?,
    val windKmh: Double?,
    val weatherCode: Int?,
    /** "label|score|source;label|score|source" */
    val labels: String,
    val tier: String,
    val latencyMs: Double,
    val serverMs: Double?,
    val bytesSent: Long,
    val bytesReceived: Long,
    val sharpness: Double,
    val brightness: Double,
    val edgeDensity: Double,
    val faceCount: Int,
    val dominantColor: String?,
    val classifier: String,
    val syncState: String,
    val remoteId: String? = null,
    val syncError: String? = null,
    val note: String = "",
)

/** One measurement of the evaluation (latency / bandwidth / energy per tier). */
@Entity(tableName = "benchmark_runs")
data class BenchmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val tier: String,
    val timestamp: Long,
    val latencyMs: Double,
    val serverMs: Double?,
    val bytesSent: Long,
    val bytesReceived: Long,
    val success: Boolean,
    val error: String? = null,
    /** Battery charge consumed by the whole tier batch (µAh), stored on the last run of the batch. */
    val energyMicroAh: Long? = null,
)
