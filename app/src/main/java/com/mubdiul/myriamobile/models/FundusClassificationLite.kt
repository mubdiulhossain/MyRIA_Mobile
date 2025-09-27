package com.mubdiul.myriamobile.models

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.core.graphics.scale
import com.mubdiul.myriamobile.utility.ClassificationState
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.nnapi.NnApiDelegate
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.tensorbuffer.TensorBuffer
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// Corrected class definition
class FundusClassificationLite(
    private val appContext: Context, // Renamed and explicitly noted as application context
    val useNNAPI: Boolean,
) {
    private val TAG = "FundusClassificationLite"
    private val fundusClassificationExecutor = Executors.newSingleThreadExecutor()
    val classificationDispatcher = fundusClassificationExecutor.asCoroutineDispatcher()
    private val initializationMutex = Mutex()
    var isModelInitialized: Boolean = false

    private var interpreter: Interpreter? = null
    private var nnApiDelegate: NnApiDelegate? = null
    private var isModelBusy = false
    private val outputSize = 1

    private val outputBuffer: TensorBuffer = TensorBuffer.createFixedSize(
        intArrayOf(1, outputSize),
        DataType.UINT8
    )

    suspend fun loadModel() : Boolean
    = withContext(classificationDispatcher) {
        try {
            val modelBuffer = loadModelFile()
            val options = setupInterpreterOptions()
            interpreter = Interpreter(modelBuffer, options)

            modelBuffer.rewind()
            isModelInitialized = true
        } catch (e: Exception) {
            Log.e(TAG, "Error loading TFLite model", e)
            isModelInitialized = false
        }
        return@withContext isModelInitialized
    }

    private fun loadModelFile(): ByteBuffer {
        return appContext.assets.openFd(
            "fundus_classifier_int8.tflite"
        ).use { fileDescriptor ->
            FileInputStream(fileDescriptor.fileDescriptor).channel.use { fileChannel ->
                val buffer = fileChannel.map(
                    FileChannel.MapMode.READ_ONLY,
                    fileDescriptor.startOffset,
                    fileDescriptor.declaredLength
                )
                buffer.order(ByteOrder.nativeOrder())
                buffer
            }
        }
    }

    private fun setupInterpreterOptions(): Interpreter.Options {
        closeModel()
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

    suspend fun predictFromBitmap(bitmap: Bitmap, imageSize: Int) : ClassificationState {
        val resized = bitmap.scale(imageSize, imageSize)
        val tensorImage = TensorImage.fromBitmap(resized)
        bitmap.recycle()
        return predict(tensorImage.buffer)
    }

    suspend fun predict(inputBuffer: ByteBuffer): ClassificationState
    = initializationMutex.withLock {
        withContext(classificationDispatcher) {
            var rawOutput: Int

            try {
                if (!isModelInitialized) {
                    throw IllegalStateException("Model is not initialized")
                }
                if (isModelBusy) {
                    throw IllegalStateException("Model is busy")
                }
                isModelBusy = true

                interpreter?.run(inputBuffer, outputBuffer.buffer)
                    ?: throw IllegalStateException("Model is not loaded")

                rawOutput = outputBuffer.getBuffer().get(0).toInt() and 0xFF
            }
            catch (e: Exception){
                rawOutput = 0
                Log.e(TAG, "predict: ", e)
            }
            finally {
                inputBuffer.rewind()
                outputBuffer.buffer.rewind()
                isModelBusy = false
            }
            return@withContext when {
                rawOutput > 128 -> ClassificationState.Fundus
                rawOutput < 128 -> ClassificationState.NonFundus
                else -> ClassificationState.Uncertain
            }
        }
    }
    fun closeModel() {
        interpreter?.let {
            nnApiDelegate?.close()
            nnApiDelegate = null
            it.close()
        }
        interpreter = null
    }
    fun closeDispatchers() {
        if (isModelInitialized) {
            try {
                closeModel()
            } finally {
                isModelInitialized = false // Ensure this is always set, even if closeModel() throws
            }
        }
        try {
            fundusClassificationExecutor.shutdown()
            if (!fundusClassificationExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                fundusClassificationExecutor.shutdownNow()
            }
        } catch (e: InterruptedException) {
            Log.w(TAG, "closeDispatchers: ", e)
            Thread.currentThread().interrupt()
            fundusClassificationExecutor.shutdownNow()
        } finally {
            if (!fundusClassificationExecutor.isShutdown) {
                fundusClassificationExecutor.shutdownNow()
            }
        }
        Log.i(TAG, "closeDispatchers: FundusClassificationRepository resources are closed")
    }
}