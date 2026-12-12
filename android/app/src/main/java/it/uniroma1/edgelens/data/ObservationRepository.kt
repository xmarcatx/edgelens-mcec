package it.uniroma1.edgelens.data

import com.google.gson.Gson
import it.uniroma1.edgelens.data.firebase.AuthRepository
import it.uniroma1.edgelens.data.firebase.FirebaseCloudRepository
import it.uniroma1.edgelens.data.local.ObservationDao
import it.uniroma1.edgelens.data.local.newObservationEntity
import it.uniroma1.edgelens.data.local.toDomain
import it.uniroma1.edgelens.data.remote.ApiFactory
import it.uniroma1.edgelens.data.settings.SettingsRepository
import it.uniroma1.edgelens.domain.AnalysisResult
import it.uniroma1.edgelens.domain.CloudObservation
import it.uniroma1.edgelens.domain.DeviceOrientation
import it.uniroma1.edgelens.domain.GeoPoint
import it.uniroma1.edgelens.domain.Observation
import it.uniroma1.edgelens.domain.SyncState
import it.uniroma1.edgelens.domain.Weather
import it.uniroma1.edgelens.ml.ImageUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/** Read/write contract used by the ViewModels (lets tests use a fake). */
interface ObservationStore {
    fun observeAll(): Flow<List<Observation>>
    fun observe(id: Long): Flow<Observation?>
    fun cloudFeed(): Flow<List<CloudObservation>>
    suspend fun syncPending(): SyncReport
    suspend fun delete(id: Long)
    suspend fun updateNote(id: Long, note: String)
}

data class SyncReport(val viaEdge: Int, val viaFirebase: Int, val failed: Int) {
    val synced: Int get() = viaEdge + viaFirebase
}

/**
 * Offline-first repository: Room is the single source of truth for the UI;
 * uploads happen later (WorkManager). Upload path:
 *   1) Mobile -> Edge  (/observations)  -> Edge -> Cloud      [3-tier]
 *   2) fallback Mobile -> Firebase Storage + Firestore         [2-tier]
 */
class ObservationRepository(
    private val dao: ObservationDao,
    private val api: ApiFactory,
    private val settings: SettingsRepository,
    private val auth: AuthRepository,
    private val firebase: FirebaseCloudRepository,
    private val uploadDir: File,
) : ObservationStore {
    private val gson = Gson()

    override fun observeAll(): Flow<List<Observation>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observe(id: Long): Flow<Observation?> = dao.observeById(id).map { it?.toDomain() }

    override fun cloudFeed(): Flow<List<CloudObservation>> = firebase.observeFeed()

    suspend fun save(
        imagePath: String,
        location: GeoPoint?,
        orientation: DeviceOrientation,
        weather: Weather?,
        analysis: AnalysisResult,
    ): Long = dao.insert(newObservationEntity(imagePath, location, orientation, weather, analysis))

    /** Latest captured photo (input of the benchmark). */
    suspend fun latestImage(): File? = dao.latest()?.imagePath?.let(::File)?.takeIf { it.exists() }

    override suspend fun delete(id: Long) {
        dao.getById(id)?.let { File(it.imagePath).delete() }
        dao.delete(id)
    }

    override suspend fun updateNote(id: Long, note: String) = dao.updateNote(id, note)

    override suspend fun syncPending(): SyncReport {
        var viaEdge = 0; var viaFirebase = 0; var failed = 0
        val s = settings.current()
        val uid = auth.currentUser?.uid ?: "anonymous"
        for (entity in dao.pending()) {
            val obs = entity.toDomain()
            val upload = ImageUploadCopy.create(File(obs.imagePath), uploadDir)
            try {
                // 1) 3-tier path through the edge node
                val edgeResult = runCatching {
                    api.edge(s.edgeUrl).submit(
                        auth.authorizationHeader(), uid,
                        ApiFactory.imagePart(upload),
                        ApiFactory.jsonBody(gson.toJson(metadataOf(obs))),
                    )
                }
                if (edgeResult.isSuccess) {
                    val r = edgeResult.getOrThrow()
                    dao.updateSync(entity.id, SyncState.SYNCED.name, r.cloudId ?: "edge:${r.id}", null)
                    viaEdge++
                    continue
                }
                // 2) 2-tier fallback straight to Firebase
                val remoteId = runCatching { firebase.upload(uid, obs) }
                if (remoteId.isSuccess) {
                    dao.updateSync(entity.id, SyncState.SYNCED.name, remoteId.getOrThrow(), null)
                    viaFirebase++
                } else {
                    val msg = "edge: ${edgeResult.exceptionOrNull()?.message}; firebase: ${remoteId.exceptionOrNull()?.message}"
                    dao.updateSync(entity.id, SyncState.FAILED.name, null, msg.take(300))
                    failed++
                }
            } finally {
                upload.delete()
            }
        }
        return SyncReport(viaEdge, viaFirebase, failed)
    }

    private fun metadataOf(o: Observation): Map<String, Any?> = mapOf(
        "lat" to o.location?.latitude,
        "lon" to o.location?.longitude,
        "accuracy" to o.location?.accuracyM,
        "heading" to o.orientation.headingDeg,
        "pitch" to o.orientation.pitchDeg,
        "roll" to o.orientation.rollDeg,
        "temperature" to o.weather?.temperatureC,
        "weatherCode" to o.weather?.weatherCode,
        "deviceTier" to o.analysis.tier.name,
        "deviceLabels" to o.analysis.labels.map { mapOf("label" to it.label, "score" to it.score, "source" to it.source) },
        "note" to o.note,
        "capturedAt" to o.createdAt,
    )
}

/** Upright 1280px JPEG made just for the upload (EXIF rotation applied, less data). */
private object ImageUploadCopy {
    fun create(source: File, dir: File): File {
        dir.mkdirs()
        return ImageUtils.writeUploadCopy(source, File(dir, "upload_${source.name}"))
    }
}
