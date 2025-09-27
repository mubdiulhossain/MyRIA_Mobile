package com.mubdiul.myriamobile.models

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LesionDetectionLite(
    private val appContext: Context
) {
    private val TAG = "LesionDetectionLite"

    private val inferenceExecutor = Executors.newSingleThreadExecutor()
    private val inferenceDispatcher = inferenceExecutor.asCoroutineDispatcher()
    private val initializationMutex = Mutex()

    var isModelInitialized: Boolean = false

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

    private val inputBuffer: ByteBuffer = ByteBuffer.allocateDirect(inputSize * 4)
        .order(ByteOrder.nativeOrder()) //still needs to be 4 bytes (float32)

    private val outputBuffer: ByteBuffer = ByteBuffer.allocateDirect(outputSize * 4)
        .order(ByteOrder.nativeOrder())

    suspend fun loadModel(useGPU: Boolean) : Boolean
    = withContext(inferenceDispatcher){
        try {
            Log.i(TAG, "Initializing Resnet50UNet...")
            val modelBuffer = loadModelFile(appContext)
            val options = setupInterpreterOptions(useGPU)
            interpreter = Interpreter(modelBuffer, options)
            modelBuffer.rewind()
            Log.i(TAG, "Resnet50UNet initialized.")
            isModelInitialized = true
        }
        catch (e : Exception) {
            Log.e(TAG, "loadModel: ", e)
            isModelInitialized = false
        }
        return@withContext isModelInitialized
    }
    private fun loadModelFile(appContext: Context): ByteBuffer {
        return appContext.assets.openFd(
            "res50UNet_loss_tflite.tflite"
        ).use { fileDescriptor->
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
    private fun setupInterpreterOptions(useGPU: Boolean): Interpreter.Options {

        closeModel()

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

    /**
     * Preprocesses a fundus image for a TFLite model.
     *
     * @param fundusImage The input image as an OpenCV Mat.
     * @param targetSize The desired output size (width and height).
     * @return A ByteBuffer containing the preprocessed image data as float16.
     */
    //@SuppressLint("HalfFloat")
    suspend fun preProcess(fundusImage: Mat)
    = initializationMutex.withLock {
        withContext(inferenceDispatcher) {
            val resizedImage = Mat()
            val float32Image = Mat()

            try {
                if (!isModelInitialized) {
                    throw IllegalStateException("Model is not initialized")
                }

                Imgproc.resize(
                    fundusImage,
                    resizedImage,
                    Size(width.toDouble(), height.toDouble()),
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
            }
            catch (e: Exception) {
                Log.e(TAG, "Preprocess Failed: $e")
                throw e
            }
            finally {
                // Release the native memory for the Mats
                resizedImage.release()
                float32Image.release()
            }
            return@withContext
        }
    }

    suspend fun predict() = initializationMutex.withLock {
        withContext(inferenceDispatcher) {
            try {
                if (!isModelInitialized) {
                    throw IllegalStateException("Model is not initialized")
                }
                if (isModelBusy) {
                    throw IllegalStateException("Model is busy")
                }
                isModelBusy = true
                outputBuffer.rewind() // Rewind the output buffer for a fresh prediction.
                interpreter?.run(inputBuffer, outputBuffer)
                    ?: throw IllegalStateException("Model is not loaded")
            }
            catch (e: Exception) {
                Log.e(TAG, "Lesion Predict Failed: $e")
                throw e
            }
            finally {
                inputBuffer.rewind()
                isModelBusy = false
            }
        }
    }

    suspend fun postProcessOutput(
        lesionKeys: List<String>,
        originalWidth: Int,
        originalHeight: Int
    ): LinkedHashMap<String, Mat>
    = initializationMutex.withLock {
        withContext(inferenceDispatcher) {
            val lesionMasks = LinkedHashMap<String, Mat>()
            val tempMats = mutableListOf<Mat>() // track all mats to release

            try {
                outputBuffer.rewind()
                val floatBuffer = outputBuffer.asFloatBuffer()

                val totalElements = width * height * numClass
                val floatData = FloatArray(totalElements)
                floatBuffer.get(floatData)

                val floatMat = Mat(height, width, CvType.CV_32FC(numClass))
                floatMat.put(0, 0, floatData)
                tempMats.add(floatMat)

                val channels = mutableListOf<Mat>()
                Core.split(floatMat, channels)
                tempMats.addAll(channels)

                val maxMat = channels[0].clone()
                tempMats.add(maxMat)

                for (c in 1 until numClass) {
                    Core.max(maxMat, channels[c], maxMat)
                }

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
            } catch (e: Exception) {
                throw e
            } finally {
                // Release all intermediate Mats
                for (m in tempMats) {
                    if (!m.empty()) m.release()
                }
                outputBuffer.rewind()
            }
            return@withContext lesionMasks
        }
    }

   private fun closeModel() {
        interpreter?.let {
            nnApiDelegate?.close()
            nnApiDelegate = null
            gpuDelegate?.close()
            gpuDelegate = null
            it.close()
        }
        interpreter = null
    }
    fun closeDispatcher() {
        if (isModelInitialized) {
            closeModel()
            isModelInitialized = false
        }

        inferenceExecutor.shutdown() // Disable new tasks from being submitted
        try {
            // Wait a while for existing tasks to terminate
            if (!inferenceExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                inferenceExecutor.shutdownNow() // Cancel currently executing tasks
                // Wait a while for tasks to respond to being cancelled
                if (!inferenceExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    Log.e(TAG, "Inference executor did not terminate")
                }
            }
        } catch (ie: InterruptedException) {
            // (Re-)Cancel if current thread also interrupted
            inferenceExecutor.shutdownNow()
            // Preserve interrupt status
            Thread.currentThread().interrupt()
            Log.w(TAG, "Inference executor shutdown interrupted", ie)
        }

        Log.i(TAG, "closeDispatcher: Res50UNetRepository is closed")
    }

}