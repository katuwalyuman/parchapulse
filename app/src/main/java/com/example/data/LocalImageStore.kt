package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max

/** Keeps slip photos in app-private storage. Image bytes are never written to Firestore. */
object LocalImageStore {
    private const val PRESCRIPTIONS_DIR = "prescriptions"
    private const val CAMERA_DIR = "camera_captures"
    private const val MAX_DIMENSION = 1600

    fun createCameraCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, CAMERA_DIR).apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }

    fun saveUriLocally(context: Context, sourceUri: Uri): String? {
        return try {
            val bitmap = decodeScaledBitmap(context, sourceUri) ?: return null
            val dir = File(context.filesDir, PRESCRIPTIONS_DIR).apply { mkdirs() }
            val fileName = "rx_${System.currentTimeMillis()}.jpg"
            val dest = File(dir, fileName)
            FileOutputStream(dest).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            bitmap.recycle()
            // The saved copy is the one in use, so no camera original is left behind in the cache.
            File(context.cacheDir, CAMERA_DIR).listFiles()?.forEach { it.delete() }
            fileName
        } catch (_: Exception) {
            null
        }
    }

    /** Saves the photo again turned clockwise by [degrees], and returns the new file's name. */
    fun turnLocalFile(context: Context, fileName: String, degrees: Int): String {
        if (degrees == 0) return fileName
        val turned = upright(loadLocalBitmap(context, fileName) ?: return fileName, degrees.toFloat())
        // A new name, so that no screen keeps showing its cached copy of the sideways photo.
        val newName = "rx_${System.currentTimeMillis()}_$degrees.jpg"
        return try {
            FileOutputStream(File(File(context.filesDir, PRESCRIPTIONS_DIR), newName)).use { out ->
                turned.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            deleteLocalFile(context, fileName)
            newName
        } catch (_: IOException) {
            deleteLocalFile(context, newName)
            fileName
        } finally {
            turned.recycle()
        }
    }

    fun loadLocalBitmap(context: Context, fileName: String): Bitmap? {
        if (fileName.isBlank()) return null
        val file = File(File(context.filesDir, PRESCRIPTIONS_DIR), fileName)
        if (!file.exists()) return null
        return decodeScaledBitmap(context, Uri.fromFile(file))
    }

    fun loadLocalFile(context: Context, fileName: String): File? {
        if (fileName.isBlank()) return null
        val file = File(File(context.filesDir, PRESCRIPTIONS_DIR), fileName)
        return file.takeIf { it.exists() }
    }

    fun deleteLocalFile(context: Context, fileName: String) {
        loadLocalFile(context, fileName)?.delete()
    }

    fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
            // Halving stops just above the limit, then the photo is scaled to it exactly. Halving
            // alone could leave a 4000-pixel photo at 1000, too small for the print on a strip.
            var sampleSize = 1
            while (maxDim / (sampleSize * 2) >= MAX_DIMENSION) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }?.let { upright(withinLimit(it), rotationDegrees(context, uri)) }
        } catch (_: Exception) {
            null
        }
    }

    /** Cameras save sideways photos with a rotation tag, which [BitmapFactory] ignores. */
    private fun rotationDegrees(context: Context, uri: Uri): Float = try {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (_: IOException) {
        0f // Formats without this tag, such as most PNG files.
    }

    private fun withinLimit(bitmap: Bitmap): Bitmap {
        val scale = MAX_DIMENSION.toFloat() / max(bitmap.width, bitmap.height)
        if (scale >= 1f) return bitmap
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true).also { bitmap.recycle() }
    }

    private fun upright(bitmap: Bitmap, degrees: Float): Bitmap {
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also { bitmap.recycle() }
    }
}
