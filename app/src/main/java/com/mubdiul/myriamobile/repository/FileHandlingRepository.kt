package com.mubdiul.myriamobile.repository

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.FileReader
import java.io.FileWriter
import java.io.IOException

class FileHandlingRepository private constructor(private val context: Context) {

    private val TAG = "FileHandlingRepository"

    companion object {
        // as long as context is applicationContext (not activity or fragment context),
        // it should be fine without leaking memory
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: FileHandlingRepository? = null

        fun getInstance(context: Context): FileHandlingRepository {
            return instance ?: synchronized(this) {
                instance ?: FileHandlingRepository(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
    //TODO() USE DISPATCHERS.IO FOR EVERY IO

    suspend fun createSubDirectory(directoryName: String): String? = withContext(Dispatchers.IO) {

        val newDir = File(context.filesDir, directoryName)
        when {
            newDir.exists() -> newDir.absolutePath
            newDir.mkdirs() -> newDir.absolutePath
            else -> null
        }
    }


    fun getFileName(path: String): String {
        val cut = path.lastIndexOf('/')
        return if (cut != -1) path.substring(cut + 1) else path
    }

    suspend fun getFileName(uri: Uri): String? = withContext(Dispatchers.Default) {
        var name: String? = null
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    name = it.getString(index)
                }
            }
        }
        return@withContext name
    }

    suspend fun saveMaskColor(colorCodes: LinkedHashMap<String, Int>): Boolean =
        saveSettingsMapToFile(
            "maskColorPref",
            "maskColorConfig.conf",
            colorCodes
        )

    suspend fun saveImageSettings(imageSettings: LinkedHashMap<String, Double>): Boolean =
        saveSettingsMapToFile(
            "imageSettingPref",
            "imageSettingPref.conf",
            imageSettings
        )

    suspend fun getImageSettings(): LinkedHashMap<String, Double>? =
        readSettingsFileToMap(
            "imageSettingPref",
            "imageSettingPref.conf"
        ) { it.toDoubleOrNull() ?: 0.0 }

    suspend fun getMaskColor(): LinkedHashMap<String, Int>? =
        readSettingsFileToMap(
            "maskColorPref",
            "maskColorConfig.conf"
        ) { it.toIntOrNull() ?: 0 }

    // Helper to write LinkedHashMap<String, T> to a file with "key:value" lines
    //e.g, for mask and image
    private suspend fun <T> saveSettingsMapToFile(
        directoryName: String,
        fileName: String,
        data: LinkedHashMap<String, T>
    ): Boolean = withContext(Dispatchers.IO) {
        val dir = context.getDir(directoryName, Context.MODE_PRIVATE)
        val file = File(dir, fileName)

        try {
            BufferedWriter(FileWriter(file, false)).use { bw ->
                data.forEach { (key, value) ->
                    bw.write("$key:$value")
                    bw.newLine()
                }
            }
            true
        } catch (e: IOException) {
            Log.e(TAG, "Error saving $fileName", e)
            false
        }
    }

    // Helper to read LinkedHashMap<String, T> from a file with "key:value" lines
    private suspend fun <T> readSettingsFileToMap(
        directoryName: String,
        fileName: String,
        parseValue: (String) -> T?
    ): LinkedHashMap<String, T>? = withContext(Dispatchers.IO) {

        val dir = context.getDir(directoryName, Context.MODE_PRIVATE)
        val file = File(dir, fileName)
        if (!file.exists()) {
            Log.i(TAG, "$fileName not found in $directoryName")
            null
        }

        try {
            val map = LinkedHashMap<String, T>()
            BufferedReader(FileReader(file)).use { br ->
                br.lineSequence().forEach { line ->
                    val parts = line.split(":")
                    if (parts.size == 2) {
                        val value = parseValue(parts[1])
                        if (value != null) map[parts[0]] = value
                    }
                }
            }
            map
        } catch (e: IOException) {
            Log.e(TAG, "Error reading $fileName", e)
            null
        }
    }

    // Only for camera, returns a URI where the image will be saved
    suspend fun createCaptureFileUri(): Uri = withContext(Dispatchers.IO) {
        val directory = File(
            context.filesDir, "MyRiaCaptured"
        ).apply { if (!exists()) mkdirs() }
        val file = File(directory, "last_captured.png")
        FileProvider.getUriForFile(context, context.packageName + ".provider", file)
    }

    /*    fun saveToInternalStorage(bitmapImage: Bitmap, imageID: String): String? {
        return try {
            val directory = context.getDir("mask", Context.MODE_PRIVATE)
            val file = File(directory, "$imageID.png")
            FileOutputStream(file).use { fos ->
                bitmapImage.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }*/

/*    suspend fun loadImageFromStorage(path: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            BitmapFactory.decodeStream(FileInputStream(File(path)))
        } catch (e: FileNotFoundException) {
            Log.e(TAG, "File not found at $path", e)
            null
        }
    }*/

    suspend fun loadImageFromStorage(path: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            } // or RGB_565 for lower memory
            BitmapFactory.decodeFile(path, options)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load bitmap at $path", e)
            null
        }
    }

    suspend fun deleteSavedImages(imagesToBeDeleted: LinkedHashMap<String, String>): Boolean
            = withContext(Dispatchers.IO) {
        var allDeleted = true
        imagesToBeDeleted.forEach { (_, path) ->
            val file = File(path)
            if (!file.delete())
                allDeleted = false
        }
        allDeleted
    }
    // Save image to public Pictures/MyRIASaved directory
    fun saveImage(finalBitmap: Bitmap): String? {
        val root = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES)
        val myDir = File(root, "MyRIASaved")
        if (!myDir.exists()) {
            myDir.mkdirs()
        }
        val countFile = myDir.list()?.size ?: 0
        val file = File(myDir, "Image_${countFile + 1}.png")

        return try {
            FileOutputStream(file).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            file.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Error saving image to external storage", e)
            null
        }
    }
    suspend fun copyFileToInternalStorage(uri: Uri, newDirName: String, newFileName: String? = null): String?
            =withContext(Dispatchers.IO){
        val returnCursor = context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null
        )

        var name: String? = null
        returnCursor?.use {
            if (it.moveToFirst()) {
                name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            }
        }

        val finalName = newFileName ?: name
        val outputDir = if (newDirName.isNotEmpty()) {
            val dir = File(context.filesDir, newDirName)
            if (!dir.exists()) dir.mkdir()
            dir
        } else context.filesDir

        val safeName = finalName?.let { sanitizeFileName(it) } ?: "original_fundus.png"
        val output = File(outputDir, safeName)

        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                // 1. Decode the image bytes from the input stream into a Bitmap object.
                val originalBitmap = BitmapFactory.decodeStream(inputStream)
                inputStream.close() // Close the input stream as we no longer need it.

                if (originalBitmap == null) {
                    Log.e(TAG, "Failed to decode original image into a Bitmap.")
                    return@use null
                }

                // 2. Open a new FileOutputStream for the output PNG file.
                FileOutputStream(output).use { outputStream ->
                    // 3. Compress the Bitmap as a PNG and write it to the output stream.
                    originalBitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)

                    // 4. Flush and sync to ensure the data is written to disk.
                    outputStream.flush()
                    outputStream.fd.sync()
                }

                // 5. Recycle the Bitmap to free up memory.
                originalBitmap.recycle()

                // Return the path of the newly created PNG file.
                return@withContext output.absolutePath
            }


        } catch (e: Exception) {
            Log.e(TAG, "Error converting and saving image as PNG: ${e.message}")
            return@withContext null
        }
        /*
        TODO() may needed for tiff
        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                FileOutputStream(output).use { outputStream ->
                    val buffer = ByteArray(1024)
                    var read: Int
                    while (inputStream.read(buffer).also { read = it } != -1) {
                        outputStream.write(buffer, 0, read)
                    }
                    // Ensures all data is written to the file system.
                    outputStream.flush()
                    outputStream.fd.sync()
                }
            }
            return@withContext output.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Exception in copyFileToInternalStorage: ${e.message}")
        }

        return@withContext null
        */

    }
    fun sanitizeFileName(name: String): String {
        // Keep letters, numbers, underscores, hyphens, and dots
        val sanitized = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // Ensure it has a .png extension
        return if (!sanitized.endsWith(".png")) "$sanitized.png" else sanitized
    }

}

