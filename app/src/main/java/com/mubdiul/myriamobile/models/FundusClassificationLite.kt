package com.mubdiul.myriamobile.models

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Log
import com.mubdiul.myriamobile.utility.ClassificationState
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.nnapi.NnApiDelegate
import org.tensorflow.lite.support.tensorbuffer.TensorBuffer
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

// Corrected class definition
class FundusClassificationLite private constructor(
    private val appContext: Context, // Renamed and explicitly noted as application context
    val useNNAPI: Boolean,
) {
    private val TAG = "FundusClassificationLite"
    private var interpreter: Interpreter? = null
    private var nnApiDelegate: NnApiDelegate? = null
    private var frameCount = 0
    private var isModelBusy = false
    private val outputSize = 1

    private val outputBuffer: TensorBuffer = TensorBuffer.createFixedSize(
        intArrayOf(1, outputSize),
        DataType.UINT8
    )

    fun load() : Boolean {
        try {
            val modelFile = loadModelFile(appContext)
            val options = setupInterpreterOptions()
            interpreter = Interpreter(modelFile, options)
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Error loading TFLite model", e)
            return false
        }
    }

    private fun loadModelFile(context: Context): ByteBuffer {
        val fileDescriptor = context.assets.openFd("fundus_classifier_int8.tflite")
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val startOffset = fileDescriptor.startOffset
        val declaredLength = fileDescriptor.declaredLength
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }

    private fun setupInterpreterOptions(): Interpreter.Options {
        val options = Interpreter.Options()

        if (useNNAPI && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                nnApiDelegate = NnApiDelegate()
                options.addDelegate(nnApiDelegate)
                options.setNumThreads(1)
                Log.i(TAG, "NNAPI delegate enabled")
                return options
            } catch (e: Exception) {
                Log.e(TAG, "NNAPI delegate failed. Falling back to CPU.", e)
            }
        }

        val cpuThreads = Runtime.getRuntime().availableProcessors()
        options.setNumThreads(cpuThreads)
        Log.i(TAG, "Using $cpuThreads CPU threads")
        return options
    }

    fun predict(inputBuffer: ByteBuffer): ClassificationState? {
        if (interpreter == null || isModelBusy) {
            return null
        }
        isModelBusy = true

        try {
            interpreter?.run(inputBuffer, outputBuffer.buffer)
        } catch (e: Exception) {
            Log.e(TAG, "TFLite inference failed", e)
            return null
        } finally {
            isModelBusy = false
        }
        outputBuffer.getBuffer().rewind()
        val rawOutput = outputBuffer.getBuffer().get(0).toInt() and 0xFF

        Log.i(TAG, "predict: rawOutput: $rawOutput")

        return when {
            rawOutput > 128 -> ClassificationState.Fundus
            rawOutput < 128 -> ClassificationState.NonFundus
            else -> ClassificationState.Uncertain
        }
    }
    fun close() {
        nnApiDelegate?.close()
        interpreter?.close()
    }

    companion object {
        @SuppressLint("StaticFieldLeak")
        // For this application this class is never initialized anywhere else and only uses
        // application context. hence for this application no possibilities of memory leak


        @Volatile
        private var INSTANCE: FundusClassificationLite? = null

        fun getInstance(
            context: Context,
            useNNAPI: Boolean = true
        ): FundusClassificationLite {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: FundusClassificationLite(
                    context.applicationContext, useNNAPI
                ).also { INSTANCE = it }
            }
        }
    }
}