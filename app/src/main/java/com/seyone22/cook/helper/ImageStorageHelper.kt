package com.seyone22.cook.helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class ImageStorageHelper(private val context: Context) {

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
                java.io.FileInputStream(file).use {
                    BitmapFactory.decodeStream(it)
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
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
