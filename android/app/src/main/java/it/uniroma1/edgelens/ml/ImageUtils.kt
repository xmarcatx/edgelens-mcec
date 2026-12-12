package it.uniroma1.edgelens.ml

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

object ImageUtils {

    /** Decodes a JPEG subsampled to roughly [maxSide] px and rotated upright using EXIF. */
    fun loadUpright(file: File, maxSide: Int = 1024): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Cannot decode ${file.name}")
        val degrees = when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        return if (degrees == 0f) bitmap else rotate(bitmap, degrees)
    }

    fun rotate(bitmap: Bitmap, degrees: Float): Bitmap {
        val m = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }

    /** Upright, downscaled JPEG used for uploads (data reduction before the network). */
    fun writeUploadCopy(source: File, target: File, maxSide: Int = 1280, quality: Int = 85): File {
        val bmp = loadUpright(source, maxSide)
        FileOutputStream(target).use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return target
    }
}
