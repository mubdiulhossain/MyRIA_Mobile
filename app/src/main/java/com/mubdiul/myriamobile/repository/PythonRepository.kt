package com.mubdiul.myriamobile.repository

import android.content.Context
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.opencv.core.Mat
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

    suspend fun initAndroidPythonHandler() : Boolean = withContext(pythonDispatcher){
        try {
            androidPythonHandler = pyInstance
                .getModule("androidPythonHandler")
                .callAttr("get_instance")
            true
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

    suspend fun applyRBV(
        rbvKeys : List<String>,
        fundusByteArray: ByteArray,
        rows: Int,
        cols: Int
    ): LinkedHashMap<String, ByteArray>? = withContext(pythonDispatcher) {
        val pyMain = androidPythonHandler ?: return@withContext null

        try {
            // Call Python RBV segmentation and get the byte array
            val rbvBytes = pyMain.callAttr(
                "apply_RBV_seg",
                fundusByteArray,
                rows,
                cols
            ).toJava(ByteArray::class.java)

            return@withContext linkedMapOf(
                rbvKeys[0] to rbvBytes
            )

        } catch (e: Exception) {
            Log.e(TAG, "applyRBV: Error extracting RBV mask", e)
            return@withContext null
        }
    }


    suspend fun applyODLoc(
        odKeys : List<String>,
        fundusByteArray: ByteArray,
        rows: Int,
        cols: Int
    ): LinkedHashMap<String, ByteArray>? = withContext(pythonDispatcher) {
        val pyMain = androidPythonHandler ?: return@withContext null

        try {
            // Call Python OD function
            val result = pyMain.callAttr(
                "apply_OD_Loc",
                fundusByteArray,
                rows,
                cols
            )

            // Convert result tuple → list
            val resultList = result.asList()
            if (resultList.size < 2) {
                Log.e(TAG, "applyODLoc: Python result tuple size < 2")
                return@withContext null
            }

            // Extract circleMask and centerMask
            val circleMaskPy = resultList[0]
            val centerMaskPy = resultList[1]

            // Convert PyObject → ByteArray
            val circleMaskBytes = circleMaskPy.toJava(ByteArray::class.java)
            val centerMaskBytes = centerMaskPy.toJava(ByteArray::class.java)

            // Return as LinkedHashMap
            return@withContext linkedMapOf(
                odKeys[0] to circleMaskBytes,
                odKeys[1] to centerMaskBytes
            )

        } catch (e: Exception) {
            Log.e(TAG, "applyODLoc: Error extracting OD masks", e)
            return@withContext null
        }
    }

    // Call this when ViewModel is cleared TODO()
    fun closeDispatcher() {

        pythonExecutor.shutdown()
        pythonExecutor.awaitTermination(5, TimeUnit.SECONDS)  // wait for current task (just in case)

    }
}
