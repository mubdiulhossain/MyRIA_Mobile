package com.mubdiul.myriamobile.repository

import android.content.Context
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object PythonRepository {

    private const val TAG = "PythonRepository"
    private var _pyInstance: Python? = null
    private var androidPythonHandler: PyObject? = null

    private val pythonExecutor = Executors.newSingleThreadExecutor()
    private val pythonDispatcher = pythonExecutor.asCoroutineDispatcher()

    init {
        Log.i(TAG, "PythonRepository object created: ${hashCode()}")
    }

    fun initPython(appContext: Context) : Boolean{
        try {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(appContext.applicationContext))
            }
            if (_pyInstance == null) {
                _pyInstance = Python.getInstance()
            }
        }
        catch (e: Exception) {
            Log.i(TAG, "initPython: $e")
            return false
        }
        return true
    }

    val pyInstance: Python

        get() = _pyInstance ?: throw IllegalStateException("Python not initialized")

    suspend fun initAndroidPythonHandler(
        colorMap: LinkedHashMap<String, Int>,
        imgRes: Int
    ) : Boolean = withContext(pythonDispatcher){
        try {
            androidPythonHandler = pyInstance
                .getModule("androidPythonHandler")
                .callAttr("get_instance", colorMap, imgRes)
            true
        }
        catch (e: Exception) {
            Log.e(TAG, "initAndroidPythonHandler: ", e)
            false
        }
    }
    suspend fun updateMaskColorsInHandler(
        colorMap: LinkedHashMap<String, Int>
    ) : Boolean = withContext(pythonDispatcher){
        try {
            val pyMain = androidPythonHandler

            if(pyMain==null) return@withContext false

            pyMain.callAttr(
                "update_mask_color_map", colorMap
            ).toJava(Boolean::class.java)
        }
        catch (e: Exception) {
            Log.e(TAG, "initAndroidPythonHandler: ", e)
            false
        }
    }

    suspend fun setFundus(path: String) : Boolean
    = withContext(pythonDispatcher) {
        val pyMain = androidPythonHandler
        
        if(pyMain==null) return@withContext false

        return@withContext pyMain.callAttr(
            "setFundus",
            path
        ).toJava(Boolean::class.java)
    }

    suspend fun resizeImage(resizeFactor: Double) : Boolean
    = withContext(pythonDispatcher) {

        val pyMain = androidPythonHandler

        if(pyMain==null) return@withContext false
        return@withContext pyMain.callAttr(
            "resize_image",
            resizeFactor
        ).toJava(Boolean::class.java)
    }
    suspend fun identifyROI() : Boolean
    = withContext(pythonDispatcher) {

        val pyMain = androidPythonHandler

        if(pyMain==null) return@withContext false
        return@withContext pyMain.callAttr(
            "identify_roi"
        ).toJava(Boolean::class.java)
    }

    // APH = androidPythonHandler class. save the current self.fundus_image
    suspend fun saveCurrentAPHImage(savePath: String) : Boolean
    = withContext(pythonDispatcher) {

        val pyMain = androidPythonHandler

        if(pyMain==null) return@withContext false
        return@withContext pyMain.callAttr(
            "saveOriginalFundusForAndroid",
            savePath
        ).toJava(Boolean::class.java)
    }

    suspend fun applyRBV(saveFolder: String) : String? //returns absolute path
    = withContext(pythonDispatcher) {

        val pyMain = androidPythonHandler

        if(pyMain==null) return@withContext null
        return@withContext pyMain.callAttr(
            "apply_RBV_seg",
            saveFolder
        ).toJava(String::class.java) as String?
    }

    suspend fun applyODLoc(
        saveFolder: String
    ): LinkedHashMap<String, String>? = withContext(pythonDispatcher) {
        val pyMain = androidPythonHandler ?: return@withContext null

        // Get JSON string from Python
        val resultJson = pyMain.callAttr(
            "apply_OD_Loc",
            saveFolder
        ).toString()

        // Parse JSON into LinkedHashMap
        val jsonObject = JSONObject(resultJson)
        val linkedMap = LinkedHashMap<String, String>()
        jsonObject.keys().forEach { key ->
            linkedMap[key] = jsonObject.getString(key)
        }

        Log.i(TAG, "postProcessPrediction: $linkedMap")

        return@withContext linkedMap
    }

    suspend fun preProcessForPrediction(): FloatArray?  //TODO() use uint8
    = withContext(pythonDispatcher) {
        val pyMain = androidPythonHandler
        if (pyMain == null) return@withContext null

        val pyObject: PyObject? = pyMain.callAttr(
            "preprocess_for_tflite"
        )
        if (pyObject==null) return@withContext null

        return@withContext pyObject.toJava(FloatArray::class.java)
    }

    suspend fun postProcessPrediction(
        flattened: FloatArray,
        lesionFolder: String
    ): LinkedHashMap<String, String>? = withContext(pythonDispatcher) {
        val pyMain = androidPythonHandler ?: return@withContext null

        // Get JSON string from Python
        val resultJson = pyMain.callAttr(
            "prediction_post_process",
            flattened, lesionFolder
        ).toString()

        // Parse JSON into LinkedHashMap
        val jsonObject = JSONObject(resultJson)
        val linkedMap = LinkedHashMap<String, String>()
        jsonObject.keys().forEach { key ->
            linkedMap[key] = jsonObject.getString(key)
        }

        Log.i(TAG, "postProcessPrediction: $linkedMap")
        Log.i(TAG, "postProcessPrediction: lesion_output_0: ${linkedMap["lesion_output_0"]}")

        return@withContext linkedMap
    }

    // Generates overlay, takes the path reference, then returns the generate overlay's absolute path
    suspend fun generateOverlayForDash(
        maskAbsolutePaths: Array<String>,
        overlayMaskFolder: String
    ) : String?
    = withContext(pythonDispatcher) {

        val pyMain = androidPythonHandler

        if(pyMain==null) return@withContext null

        val absolutePath = pyMain.callAttr(
            "overlay_masks_on_image",
            maskAbsolutePaths, overlayMaskFolder
        ).toJava(String::class.java) as String?

        return@withContext absolutePath
    }

    // Call this when ViewModel is cleared TODO()
    fun closeDispatcher() {

        pythonExecutor.shutdown()
        pythonExecutor.awaitTermination(5, TimeUnit.SECONDS)  // wait for current task (just in case)

    }
}
