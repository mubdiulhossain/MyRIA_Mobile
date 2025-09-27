package com.mubdiul.myriamobile.repository

import android.content.Context
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PythonRepository (appContext: Context) {

    private val TAG = "PythonRepository"
    private var _pyInstance: Python? = null
    private var androidPythonHandler: PyObject? = null

    private val pythonExecutor = Executors.newSingleThreadExecutor()
    private val pythonDispatcher = pythonExecutor.asCoroutineDispatcher()

    init {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(appContext.applicationContext))
        }
        if (_pyInstance == null) {
            _pyInstance = Python.getInstance()
        }
    }

    private val pyInstance: Python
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

    fun closeDispatcher() {
        Log.d(TAG, "Shutting down Python executor.")
        pythonExecutor.shutdown()
        try {
            if (!pythonExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                pythonExecutor.shutdownNow()
                if (!pythonExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    Log.e(TAG, "Python executor did not terminate.")
                }
            }
        } catch (ie: InterruptedException) {
            pythonExecutor.shutdownNow()
            Thread.currentThread().interrupt()
            Log.w(TAG, "Python executor shutdown interrupted.", ie)
        }
        Log.i(TAG, "PythonRepository closed.")
    }
}
