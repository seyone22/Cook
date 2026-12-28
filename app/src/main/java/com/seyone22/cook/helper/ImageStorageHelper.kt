package com.seyone22.cook.helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class ImageStorageHelper(private val context: Context) {

    companion object {
        fun applyExifOrientation(bitmap: Bitmap, exifInputStream: InputStream?): Bitmap {
            if (exifInputStream == null) return bitmap
            val orientation = runCatching {
                ExifInterface(exifInputStream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.preScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.preScale(-1f, 1f)
                }
                else -> return bitmap
            }

            return try {
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated != bitmap) bitmap.recycle()
                rotated
            } catch (e: Exception) {
                Log.e("ImageHelper", "Failed to rotate bitmap for EXIF orientation $orientation", e)
                bitmap
            }
        }
    }

    // Saves a bitmap as a JPEG to internal storage
    fun saveImageToInternalStorage(bitmap: Bitmap, fileName: String): String? {
        return try {
            val fileOutputStream = context.openFileOutput(fileName, Context.MODE_PRIVATE)
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, fileOutputStream)
            fileOutputStream.close()
            context.filesDir.absolutePath + "/" + fileName
        } catch (e: Exception) {
            Log.e("ImageHelper", "Error saving image to internal storage", e)
            null
        }
    }

    // Loads a bitmap from any URI (content://, file://, http://, https://, or raw path)
    suspend fun loadBitmap(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val scheme = uri.scheme
            if (scheme == "http" || scheme == "https") {
                val connection = URL(uri.toString()).openConnection() as HttpURLConnection
                connection.doInput = true
                connection.connect()
                connection.inputStream.use { BitmapFactory.decodeStream(it) }
            } else if (scheme == "file" || scheme == null) {
                val path = uri.path ?: uri.toString()
                val cleanPath = if (path.startsWith("file://")) path.substring(7) else path
                val file = File(cleanPath)
                val decoded = java.io.FileInputStream(file).use {
                    BitmapFactory.decodeStream(it)
                } ?: return@withContext null
                java.io.FileInputStream(file).use { exifStream ->
                    applyExifOrientation(decoded, exifStream)
                }
            } else {
                val decoded = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                } ?: return@withContext null
                context.contentResolver.openInputStream(uri)?.use { exifStream ->
                    applyExifOrientation(decoded, exifStream)
                } ?: decoded
            }
        } catch (e: Exception) {
            Log.e("ImageHelper", "Failed to load bitmap from URI: $uri", e)
            null
        }
    }

    // Deletes image file from internal storage
    fun deleteImageFromInternalStorage(fileUri: Uri): Boolean {
        return try {
            val path = fileUri.path ?: return false
            val cleanPath = if (path.startsWith("file://")) path.substring(7) else path
            val file = File(cleanPath)
            if (file.exists()) {
                file.delete()
            } else {
                val relativeFile = File(context.filesDir, file.name)
                if (relativeFile.exists()) {
                    relativeFile.delete()
                } else {
                    false
                }
            }
        } catch (e: Exception) {
            Log.e("ImageHelper", "Error deleting image: $fileUri", e)
            false
        }
    }
}
