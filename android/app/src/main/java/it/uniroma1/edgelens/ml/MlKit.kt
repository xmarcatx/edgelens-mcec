package it.uniroma1.edgelens.ml

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import it.uniroma1.edgelens.domain.LabelScore
import kotlinx.coroutines.tasks.await
import java.io.Closeable

/** ML Kit image labeling on a captured photo (ready-to-use on-device model). */
class MlKitLabeler : Closeable {
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build()
    )

    suspend fun label(bitmap: Bitmap, topK: Int = 3): List<LabelScore> =
        labeler.process(InputImage.fromBitmap(bitmap, 0)).await()
            .sortedByDescending { it.confidence }
            .take(topK)
            .map { LabelScore(it.text, it.confidence, "mlkit") }

    override fun close() = labeler.close()
}

/** A detected object, with the box normalised to [0,1] in the upright image. */
data class DetectedBox(val box: RectF, val label: String, val trackingId: Int?)

data class DetectionFrame(
    val boxes: List<DetectedBox>,
    val imageWidth: Int,
    val imageHeight: Int,
    val analysisMs: Long,
)

/**
 * CameraX ImageAnalysis use case -> ML Kit object detection in STREAM mode.
 * Results are drawn by the Compose Canvas overlay (2D graphics).
 */
class ObjectDetectionAnalyzer(private val onFrame: (DetectionFrame) -> Unit) : ImageAnalysis.Analyzer, Closeable {
    private val detector = ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val media = imageProxy.image
        if (media == null) {
            imageProxy.close(); return
        }
        val rotation = imageProxy.imageInfo.rotationDegrees
        val (w, h) = if (rotation == 90 || rotation == 270) imageProxy.height to imageProxy.width
        else imageProxy.width to imageProxy.height
        val start = SystemClock.elapsedRealtime()
        detector.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { objects ->
                val boxes = objects.map { o ->
                    val b = o.boundingBox
                    DetectedBox(
                        RectF(b.left / w.toFloat(), b.top / h.toFloat(), b.right / w.toFloat(), b.bottom / h.toFloat()),
                        o.labels.maxByOrNull { it.confidence }?.text ?: "object",
                        o.trackingId,
                    )
                }
                onFrame(DetectionFrame(boxes, w, h, SystemClock.elapsedRealtime() - start))
            }
            .addOnCompleteListener { imageProxy.close() }
    }

    override fun close() = detector.close()
}
