package com.mubdiul.myriamobile.repository

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import com.mubdiul.myriamobile.models.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import java.io.File
import java.io.FileOutputStream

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

    suspend fun saveSettings(userSettings: UserSettings) = withContext(Dispatchers.IO) {
        try {
            val settingsDirPath = createSubDirectory("Settings") ?: return@withContext false
            val settingsFile = File(settingsDirPath, "settings.json")

            settingsFile.writeText(userSettings.toJson())
            true
        }
        catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun loadSettings(): Boolean = withContext(Dispatchers.IO) {
        try {
            val settingsDirPath = createSubDirectory("Settings") ?: return@withContext false
            val settingsFile = File(settingsDirPath, "settings.json")

            if (!settingsFile.exists()) {
                settingsFile.writeText(UserSettings.toJson())
                return@withContext true
            }

            val json = settingsFile.readText()
            UserSettings.fromJson(json)
            true
        }
        catch (e: Exception) {
            Log.e(TAG, "loadSettings: ", e)
            false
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

    suspend fun getFileName(uri: Uri): String = withContext(Dispatchers.Default) {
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
        return@withContext name ?: "Fundus Image"
    }

    // Only for camera, returns a URI where the image will be saved
    suspend fun createCaptureFileUri(): Uri = withContext(Dispatchers.IO) {
        val directory = File(
            context.filesDir, "MyRiaCaptured"
        ).apply { if (!exists()) mkdirs() }
        val file = File(directory, "last_captured.png")
        FileProvider.getUriForFile(context, context.packageName + ".provider", file)
    }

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
    suspend fun loadImageFromStorage(uri: Uri): Bitmap?
            = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream, null, BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                })

                //TODO() resize max scale
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load URI to Bitmap", e)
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

    suspend fun loadMatFromURI(context: Context, uri: Uri): Mat?
    = withContext(Dispatchers.IO) {
        try {
            // Load Bitmap from URI in ARGB_8888 config
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val inputStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
            val bitmap = BitmapFactory.decodeStream(inputStream, null, options)
            inputStream.close()

            if (bitmap == null) return@withContext null

            // Convert Bitmap to OpenCV Mat
            val mat = Mat(bitmap.height, bitmap.width, CvType.CV_8UC4) // ARGB -> 4 channels
            Utils.bitmapToMat(bitmap, mat)

            // Optional: Convert ARGB to BGR if needed
            val matBGR = Mat()
            org.opencv.imgproc.Imgproc.cvtColor(mat, matBGR, org.opencv.imgproc.Imgproc.COLOR_RGBA2BGR)
            mat.release()

            matBGR // return BGR Mat in uint8 0-255
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }


    suspend fun copyFileToInternalStorage(
        uri: Uri,
        newDirName: String,
        newFileName: String = "original_fundus.png"
    ): String? = withContext(Dispatchers.IO){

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

        val finalName = name ?: newFileName
        val outputDir = if (newDirName.isNotEmpty()) {
            val dir = File(context.filesDir, newDirName)
            if (!dir.exists()) dir.mkdir()
            dir
        } else context.filesDir

        val output = File(outputDir, sanitizeFileName(finalName))

        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->

                val originalBitmap = BitmapFactory.decodeStream(inputStream)
                inputStream.close()

                if (originalBitmap == null) {
                    Log.e(TAG, "Failed to decode original image into a Bitmap.")
                    return@use null
                }

                FileOutputStream(output).use { outputStream ->
                    originalBitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
                    outputStream.flush()
                    outputStream.fd.sync()
                }

                originalBitmap.recycle()
                return@withContext output.absolutePath
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error converting and saving image as PNG: ${e.message}")
            return@withContext null
        }
    }
    fun sanitizeFileName(name: String): String {
        // Keep letters, numbers, underscores, hyphens, and dots
        val sanitized = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // Ensure it has a .png extension
        return if (!sanitized.endsWith(".png")) "$sanitized.png" else sanitized
    }

}

