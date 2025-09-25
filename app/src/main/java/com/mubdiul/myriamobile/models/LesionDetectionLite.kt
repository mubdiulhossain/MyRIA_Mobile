package com.mubdiul.myriamobile.models

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Half
import android.util.Log
import com.mubdiul.myriamobile.utility.FundusProcessingAndroid
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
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
    private val numClass = 6


    private var interpreter: Interpreter? = null
    private var isModelBusy = false
    private var gpuDelegate: GpuDelegate? = null
    private var nnApiDelegate: NnApiDelegate? = null

    // Preallocate buffers
    private val inputSize = 1 * height * width * 3      // 1×H×W×3
    private val outputSize = 1 * height * width * numClass     // 1×H×W×6

    // FP16 input → 2 bytes per element
    private val inputBuffer: ByteBuffer = ByteBuffer.allocateDirect(inputSize * 4)
        .order(ByteOrder.nativeOrder())

    // FP16 output → 2 bytes per element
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

    /**
     * Preprocesses a fundus image for a TFLite model.
     *
     * @param fundusImage The input image as an OpenCV Mat.
     * @param targetSize The desired output size (width and height).
     * @return A ByteBuffer containing the preprocessed image data as float16.
     */
    @SuppressLint("HalfFloat")
    fun preprocessToFloat16(fundusImage: Mat): Boolean {
        val resizedImage = Mat()
        val float32Image = Mat()

        try {
            val targetSize = Size(width.toDouble(), height.toDouble())
            Imgproc.resize(
                fundusImage,
                resizedImage,
                targetSize,
                0.0, 0.0,
                Imgproc.INTER_LINEAR
            )
            resizedImage.convertTo(float32Image, CvType.CV_32F, 1.0 / 255.0)

            val float32Array = FloatArray(
                float32Image.total().toInt() * float32Image.channels()
            )
            float32Image.get(0, 0, float32Array)

            inputBuffer.rewind()
            inputBuffer.asFloatBuffer().put(float32Array)

            return true
        } catch (e: Exception) {
            Log.e(TAG, "preprocessForTfliteToFloat: ", e)
            return false
        } finally {
            // Release the native memory for the Mats
            resizedImage.release()
            float32Image.release()
            // fundusImage is an input parameter and should not be released here
        }
    }

    fun predict(): Boolean {
        try {
            if (isModelBusy) {
                throw IllegalStateException("Model is busy")
            }
            if (interpreter == null) {
                throw IllegalStateException("Model is not loaded")
            }
            isModelBusy = true
            outputBuffer.rewind() // Rewind the output buffer for a fresh prediction.
            try {
                // Pass the pre-filled inputBuffer directly to the interpreter.
                interpreter?.run(inputBuffer, outputBuffer)
            } catch (e: Exception) {
                Log.e(TAG, "TFLite inference failed", e)
                return false
            } finally {
                /*// Return the output buffer directly. The caller can then process it.
                val flatOutput = FloatArray(outputBuffer.capacity() / 4)
                outputBuffer.rewind()
                outputBuffer.asFloatBuffer().get(flatOutput)*/
                isModelBusy = false
            }
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Lesion Predict Failed: $e")
            return false
        }
    }

    fun postProcessOutput(
        lesionKeys: List<String>,
        originalWidth: Int,
        originalHeight: Int
    ): LinkedHashMap<String, Mat> {
        val lesionMasks = LinkedHashMap<String, Mat>()
        val tempMats = mutableListOf<Mat>() // track all mats to release

        try {
            // 1. Rewind output buffer and get FloatBuffer view
            outputBuffer.rewind()
            val floatBuffer = outputBuffer.asFloatBuffer()

            // 2. Read data directly into a FloatArray
            val totalElements = width * height * numClass
            val floatData = FloatArray(totalElements)
            floatBuffer.get(floatData)

            // 3. Put into Mat [H, W, C]
            val floatMat = Mat(height, width, CvType.CV_32FC(numClass))
            floatMat.put(0, 0, floatData)
            tempMats.add(floatMat)

            // 4. Split channels for argmax
            val channels = mutableListOf<Mat>()
            Core.split(floatMat, channels)
            tempMats.addAll(channels)

            // 5. Compute max across channels
            val maxMat = channels[0].clone()
            tempMats.add(maxMat)
            for (c in 1 until numClass) {
                Core.max(maxMat, channels[c], maxMat)
            }

            // 6. Generate one-hot masks for classes 1..numClass-1
            for (c in 1 until numClass) {
                val mask = Mat()
                Core.compare(channels[c], maxMat, mask, Core.CMP_EQ)
                mask.convertTo(mask, CvType.CV_8UC1, 255.0)

                // Invert the mask
                val invertedMask = Mat()
                Core.bitwise_not(mask, invertedMask)

                // Resize to original image size
                val resizedMask = Mat()
                Imgproc.resize(
                    invertedMask, resizedMask,
                    Size(originalWidth.toDouble(), originalHeight.toDouble()),
                    0.0, 0.0, Imgproc.INTER_NEAREST
                )

                lesionMasks[lesionKeys[c - 1]] = resizedMask
                tempMats.add(mask)
                tempMats.add(invertedMask)
            }

            return lesionMasks
        } catch (e: Exception) {
            e.printStackTrace()
            return lesionMasks // may be empty or partially filled
        } finally {
            // Release all intermediate Mats
            for (m in tempMats) {
                if (!m.empty()) m.release()
            }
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