package it.uniroma1.edgelens.ml

import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.imgproc.Imgproc

data class ImageMetrics(val brightness: Double, val sharpness: Double, val edgeDensity: Double)

/**
 * On-device OpenCV processing (same metrics computed by the Python edge/cloud core,
 * so results are comparable across tiers).
 */
object OpenCvProcessor {
    @Volatile private var ready = false

    fun init(): Boolean {
        if (!ready) ready = OpenCVLoader.initLocal()
        return ready
    }

    fun metrics(bitmap: Bitmap): ImageMetrics {
        check(init()) { "OpenCV not available" }
        val rgba = Mat(); val gray = Mat(); val lap = Mat(); val edges = Mat()
        val mean = MatOfDouble(); val std = MatOfDouble()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.Laplacian(gray, lap, CvType.CV_64F)
            Core.meanStdDev(lap, mean, std)
            val sharpness = std.get(0, 0)[0].let { it * it }  // variance of the Laplacian
            val brightness = Core.mean(gray).`val`[0]
            Imgproc.Canny(gray, edges, 80.0, 160.0)
            val density = Core.countNonZero(edges).toDouble() / (edges.rows() * edges.cols())
            return ImageMetrics(brightness, sharpness, density)
        } finally {
            listOf(rgba, gray, lap, edges, mean, std).forEach { it.release() }
        }
    }

    /** Canny edge map rendered as a bitmap (shown in the detail screen). */
    fun edges(bitmap: Bitmap): Bitmap {
        check(init()) { "OpenCV not available" }
        val rgba = Mat(); val gray = Mat(); val edges = Mat(); val out = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, gray, org.opencv.core.Size(5.0, 5.0), 0.0)
            Imgproc.Canny(gray, edges, 60.0, 140.0)
            Imgproc.cvtColor(edges, out, Imgproc.COLOR_GRAY2RGBA)
            val result = Bitmap.createBitmap(out.cols(), out.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(out, result)
            return result
        } finally {
            listOf(rgba, gray, edges, out).forEach { it.release() }
        }
    }

    /** Grayscale conversion (pixel-level processing). */
    fun grayscale(bitmap: Bitmap): Bitmap {
        check(init()) { "OpenCV not available" }
        val rgba = Mat(); val gray = Mat(); val out = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.cvtColor(gray, out, Imgproc.COLOR_GRAY2RGBA)
            val result = Bitmap.createBitmap(out.cols(), out.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(out, result)
            return result
        } finally {
            listOf(rgba, gray, out).forEach { it.release() }
        }
    }
}
