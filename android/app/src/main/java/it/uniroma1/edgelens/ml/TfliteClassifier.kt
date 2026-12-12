package it.uniroma1.edgelens.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import it.uniroma1.edgelens.domain.LabelScore
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * On-device neural network: MobileNet v1 (ImageNet, 1001 classes) executed by the
 * LiteRT runtime (formerly TensorFlow Lite). Works with quantized (uint8) and
 * float models. The model is downloaded into assets by the Gradle task `downloadModel`.
 */
class TfliteClassifier(
    context: Context,
    modelAsset: String = "mobilenet_v1_1.0_224_quant.tflite",
    labelsAsset: String = "labels_mobilenet_quant_v1_224.txt",
) : Closeable {

    private val interpreter: Interpreter?
    private val labels: List<String>

    init {
        var interp: Interpreter? = null
        var lbls = emptyList<String>()
        try {
            interp = Interpreter(loadModel(context, modelAsset), Interpreter.Options().setNumThreads(4))
            lbls = context.assets.open(labelsAsset).bufferedReader().readLines()
        } catch (e: Exception) {
            Log.w(TAG, "LiteRT model not available: ${e.message}")
        }
        interpreter = interp
        labels = lbls
    }

    val isAvailable: Boolean get() = interpreter != null

    @Synchronized
    fun classify(bitmap: Bitmap, topK: Int = 3): List<LabelScore> {
        val interp = interpreter ?: return emptyList()
        val inputTensor = interp.getInputTensor(0)
        val shape = inputTensor.shape() // [1, h, w, 3]
        val h = shape[1]; val w = shape[2]
        val quantizedInput = inputTensor.dataType() == DataType.UINT8

        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        val input = ByteBuffer.allocateDirect(w * h * 3 * if (quantizedInput) 1 else 4).order(ByteOrder.nativeOrder())
        for (p in pixels) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            if (quantizedInput) {
                input.put(r.toByte()); input.put(g.toByte()); input.put(b.toByte())
            } else {
                input.putFloat((r - 127.5f) / 127.5f); input.putFloat((g - 127.5f) / 127.5f); input.putFloat((b - 127.5f) / 127.5f)
            }
        }
        input.rewind()

        val outputTensor = interp.getOutputTensor(0)
        val classes = outputTensor.shape()[1]
        val scores = FloatArray(classes)
        if (outputTensor.dataType() == DataType.UINT8) {
            val out = Array(1) { ByteArray(classes) }
            interp.run(input, out)
            val q = outputTensor.quantizationParams()
            for (i in 0 until classes) scores[i] = ((out[0][i].toInt() and 0xFF) - q.zeroPoint) * q.scale
        } else {
            val out = Array(1) { FloatArray(classes) }
            interp.run(input, out)
            out[0].copyInto(scores)
        }
        return scores.indices.sortedByDescending { scores[it] }.take(topK)
            .map { LabelScore(labels.getOrElse(it) { "class $it" }, scores[it], SOURCE) }
    }

    override fun close() {
        interpreter?.close()
    }

    companion object {
        const val SOURCE = "litert"
        private const val TAG = "TfliteClassifier"

        private fun loadModel(context: Context, asset: String): MappedByteBuffer {
            context.assets.openFd(asset).use { fd ->
                FileInputStream(fd.fileDescriptor).use { stream ->
                    return stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
        }
    }
}
