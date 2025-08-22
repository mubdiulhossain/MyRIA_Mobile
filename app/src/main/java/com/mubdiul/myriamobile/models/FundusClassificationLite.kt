package com.mubdiul.myriamobile.models

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.core.graphics.createBitmap
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.nnapi.NnApiDelegate
import org.tensorflow.lite.support.common.ops.NormalizeOp
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.image.ops.ResizeOp
import org.tensorflow.lite.support.tensorbuffer.TensorBuffer
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.roundToInt

// Corrected class definition
class FundusClassificationLite private constructor(
    private val appContext: Context, // Renamed and explicitly noted as application context
    val useNNAPI: Boolean = true,
    val framesToSkip: Int = 2
) {
    private val TAG = "FundusClassificationLite"
    private var interpreter: Interpreter? = null
    private var nnApiDelegate: NnApiDelegate? = null
    private var frameCount = 0
    private var isModelBusy = false

    private val inputHeight = 256
    private val inputWidth = 256
    private val outputSize = 1
    private val imageProcessor: ImageProcessor = ImageProcessor.Builder()
        .add(ResizeOp(inputWidth, inputHeight, ResizeOp.ResizeMethod.BILINEAR))
        .add(NormalizeOp(0.0f, 255.0f))
        .build()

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

    fun predict(bitmap: Bitmap): FloatArray? {
        if (interpreter == null || isModelBusy) {
            return null
        }
        if (frameCount++ % framesToSkip != 0) {
            return null
        }

        isModelBusy = true
        val startTime = System.currentTimeMillis()

        val mat = Mat()
        Utils.bitmapToMat(bitmap, mat)
        val resizedMat = Mat()
        val dsize = Size(inputWidth.toDouble(), inputHeight.toDouble())
        Imgproc.resize(mat, resizedMat, dsize, 0.0, 0.0, Imgproc.INTER_AREA)

        val processedBitmap = createBitmap(resizedMat.cols(), resizedMat.rows())
        Utils.matToBitmap(resizedMat, processedBitmap)

        var tensorImage = TensorImage(DataType.UINT8)
        tensorImage.load(processedBitmap)
        tensorImage = imageProcessor.process(tensorImage)

        val inputBuffer = tensorImage.buffer
        val outputBuffer = TensorBuffer.createFixedSize(
            intArrayOf(1, outputSize),
            DataType.UINT8
        )

        try {
            interpreter?.run(inputBuffer, outputBuffer.buffer)
        } catch (e: Exception) {
            Log.e(TAG, "TFLite inference failed", e)
            return null
        } finally {
            isModelBusy = false
        }

        val output = outputBuffer.floatArray
        Log.d(TAG, "Inference time: ${System.currentTimeMillis() - startTime}ms")

        return floatArrayOf(output[0].roundToInt().toFloat())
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
            useNNAPI: Boolean = true,
            framesToSkip: Int = 2
        ): FundusClassificationLite {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: FundusClassificationLite(
                    context.applicationContext, useNNAPI, framesToSkip
                ).also { INSTANCE = it }
            }
        }
    }
}