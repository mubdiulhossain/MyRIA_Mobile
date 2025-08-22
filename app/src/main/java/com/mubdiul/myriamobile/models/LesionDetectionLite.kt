package com.mubdiul.myriamobile.models

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Log
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.nnapi.NnApiDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class LesionDetectionLite private constructor(
    private val appContext: Context,
    private val useGPU: Boolean,
) {
    private val TAG = "LesionDetectionLite"
    private val height = 640
    private val width = 640
    private var interpreter: Interpreter? = null
    private var isModelBusy = false
    private var gpuDelegate: GpuDelegate? = null
    private var nnApiDelegate: NnApiDelegate? = null

    // Preallocate buffers
    private val inputSize = 1 * height * width * 3
    private val outputSize = 1 * height * width * 6

    private val inputBuffer: ByteBuffer = ByteBuffer.allocateDirect(inputSize * 4)
        .order(ByteOrder.nativeOrder())
    private val outputBuffer: ByteBuffer = ByteBuffer.allocateDirect(outputSize * 4)
        .order(ByteOrder.nativeOrder())

    fun load() : Boolean {
        try {
            Log.i(TAG, "Initializing Resnet50UNet...")
            val modelBuffer = loadModelFile()
            val options = setupInterpreterOptions()
            interpreter = Interpreter(modelBuffer, options)
        }
        catch (e: Exception) {
            Log.i(TAG, "load: Resnet50UNet $e")
            return false
        }
        return true
    }


    private fun setupInterpreterOptions(): Interpreter.Options {
        val options = Interpreter.Options()

        if (useGPU) {
            try {
                val compatList = CompatibilityList()
                if (compatList.isDelegateSupportedOnThisDevice) {
                    gpuDelegate = GpuDelegate(compatList.bestOptionsForThisDevice)
                    options.addDelegate(gpuDelegate)
                    Log.i(TAG, "GPU delegate enabled")
                    return options
                } else {
                    Log.i(TAG, "GPU not supported")
                }
            }
            catch (e: Throwable) {
                Log.e(TAG, "GPU delegate creation failed", e)
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 27){  // NNAPI available since Android 8.1
                nnApiDelegate = NnApiDelegate() // default options
                options.addDelegate(nnApiDelegate)
                options.setUseNNAPI(true)
                Log.i(TAG, "NNAPI delegate enabled")
                return options
            }
            throw Exception("Android API doesn't support NNAPI")
        }
        catch (e: Throwable) {
            Log.e(TAG, "NNAPI delegate not supported.", e)
        }

        val cpuThreads = Runtime.getRuntime().availableProcessors()
        options.setNumThreads(cpuThreads)
        Log.i(TAG, "Using $cpuThreads CPU threads")
        return options
    }

    private fun loadModelFile(): ByteBuffer {
        val afd = appContext.assets.openFd("res50UNet_loss_tflite.tflite")
        FileInputStream(afd.fileDescriptor).channel.use { fileChannel ->
            val buffer = fileChannel.map(
                FileChannel.MapMode.READ_ONLY,
                afd.startOffset,
                afd.declaredLength
            )
            buffer.order(ByteOrder.nativeOrder())
            return buffer
        }
    }

    fun predict(flatInput: FloatArray): FloatArray? {
        try {
            if (isModelBusy) {
                throw IllegalStateException("Model is busy")
            }
            if (interpreter == null) {
                throw IllegalStateException("Model is not loaded")
            }

            inputBuffer.rewind()
            inputBuffer.asFloatBuffer().put(flatInput)

            outputBuffer.rewind()

            try {
                interpreter?.run(inputBuffer, outputBuffer)
            } catch (e: Exception) {
                Log.e(TAG, "TFLite inference failed", e)
                return null
            } finally {
                isModelBusy = false
            }

            val flatOutput = FloatArray(outputBuffer.capacity() / 4)
            outputBuffer.rewind()
            outputBuffer.asFloatBuffer().get(flatOutput)

            return flatOutput
        }
        catch (e: Exception){
            Log.e(TAG, "Lesion Predict Failed: $e")
            return null
        }
    }

    fun close() {
        nnApiDelegate?.close()
        gpuDelegate?.close()
        interpreter?.close()
    }

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var INSTANCE: LesionDetectionLite? = null

        fun getInstance(
            context: Context,
            useGPU: Boolean = false
        ): LesionDetectionLite {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: LesionDetectionLite(
                    context.applicationContext, useGPU
                ).also { INSTANCE = it }
            }
        }
    }
}