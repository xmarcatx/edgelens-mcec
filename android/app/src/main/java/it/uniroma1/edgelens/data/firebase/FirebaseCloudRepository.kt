package it.uniroma1.edgelens.data.firebase

import android.net.Uri
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import it.uniroma1.edgelens.domain.CloudObservation
import it.uniroma1.edgelens.domain.Observation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * Direct Mobile -> Firebase path (used when the edge is unreachable):
 *  - image to Cloud Storage for Firebase: observations/<uid>/<docId>.jpg
 *  - document to Cloud Firestore: observations/<docId>   (same schema the cloud service writes)
 * and realtime retrieval of everybody's observations (snapshot listener -> Flow).
 */
class FirebaseCloudRepository(private val firebaseEnabled: Boolean) {
    private val db get() = FirebaseFirestore.getInstance()
    private val storage get() = FirebaseStorage.getInstance()

    suspend fun upload(uid: String, observation: Observation): String {
        check(firebaseEnabled) { "Firebase not configured" }
        val doc = db.collection("observations").document()
        val path = "observations/$uid/${doc.id}.jpg"
        val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
        storage.reference.child(path).putFile(Uri.fromFile(File(observation.imagePath)), metadata).await()
        val a = observation.analysis
        val data = hashMapOf(
            "uid" to uid,
            "source" to "mobile",
            "imagePath" to path,
            "createdAt" to FieldValue.serverTimestamp(),
            "lat" to observation.location?.latitude,
            "lon" to observation.location?.longitude,
            "heading" to observation.orientation.headingDeg,
            "pitch" to observation.orientation.pitchDeg,
            "temperature" to observation.weather?.temperatureC,
            "tier" to a.tier.name,
            "note" to observation.note,
            "analysis" to hashMapOf(
                "labels" to a.labels.map { mapOf("label" to it.label, "score" to it.score) },
                "sharpness" to a.sharpness,
                "brightness" to a.brightness,
                "edge_density" to a.edgeDensity,
                "face_count" to a.faceCount,
                "classifier" to a.classifier,
            ),
        )
        doc.set(data).await()
        return doc.id
    }

    /** Realtime feed of the latest observations of all users (data retrieval from the cloud). */
    fun observeFeed(limit: Long = 30): Flow<List<CloudObservation>> {
        if (!firebaseEnabled) return flowOf(emptyList())
        return callbackFlow {
            val registration = db.collection("observations")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    trySend(snapshot.documents.map { d ->
                        @Suppress("UNCHECKED_CAST")
                        val labels = (d.get("analysis.labels") as? List<Map<String, Any?>>).orEmpty()
                        CloudObservation(
                            id = d.id,
                            uid = d.getString("uid") ?: "?",
                            label = labels.firstOrNull()?.get("label") as? String ?: "unknown",
                            latitude = d.getDouble("lat"),
                            longitude = d.getDouble("lon"),
                            source = d.getString("source") ?: "?",
                            createdAtMillis = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                        )
                    })
                }
            awaitClose { registration.remove() }
        }
    }
}
