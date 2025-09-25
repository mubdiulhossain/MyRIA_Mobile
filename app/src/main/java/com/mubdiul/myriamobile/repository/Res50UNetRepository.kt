package com.mubdiul.myriamobile.repository

import android.content.Context
import android.util.Log
import com.mubdiul.myriamobile.models.LesionDetectionLite
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object Res50UNetRepository {

    private const val TAG = "Res50UNetRepository"
    private lateinit var resnetUNetModel: LesionDetectionLite

    private val inferenceExecutor = Executors.newSingleThreadExecutor()
    private val inferenceDispatcher = inferenceExecutor.asCoroutineDispatcher()
    private var isInitialized = false

    init {
        Log.i(TAG, "Res50UNetRepository object created: ${hashCode()}")
    }

    suspend fun initModelInstance(appContext: Context, useGPU: Boolean) : Boolean {
        return withContext(inferenceDispatcher) {
            try {
                resnetUNetModel = LesionDetectionLite.getInstance(
                    appContext.applicationContext,
                    useGPU = useGPU
                ) //TODO() hard coded for now
                return@withContext true
            }
            catch (e: Exception){
                Log.e(TAG, "initLesionModel: ", e)
                return@withContext false
            }
        }
    }

    suspend fun loadModel() : Boolean {
        return withContext(inferenceDispatcher) {
            isInitialized = resnetUNetModel.load()
            isInitialized
        }
    }

    suspend fun preprocess(
        originalMat : Mat
    ) : Boolean {
        return withContext(inferenceDispatcher) {
            resnetUNetModel.preprocessToFloat16(
                originalMat,
            )
        }
    }


    suspend fun inference(): Boolean { //TODO() use uint8
        return withContext(inferenceDispatcher) {

            if (!isInitialized) {
                Log.e(TAG, "getFundusPrediction: Model not initialized.")
                null
            }
            resnetUNetModel.predict()
        }
    }

    suspend fun postProcess(
        lesionKeys: List<String>,
        originalWidth: Int,
        originalHeight: Int
    ): LinkedHashMap<String, Mat>? { //TODO() use uint8
        return withContext(inferenceDispatcher) {
            if (!isInitialized) {
                Log.e(TAG, "getFundusPrediction: Model not initialized.")
                null
            }
            resnetUNetModel.postProcessOutput(lesionKeys, originalWidth, originalHeight)
        }
    }


    fun closeDispatcher() {

        if (isInitialized) {
            resnetUNetModel.close()
        }

        inferenceExecutor.shutdown()
        try {
            if (!inferenceExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                inferenceExecutor.shutdownNow()
            }
        } catch (e: InterruptedException) {
            inferenceExecutor.shutdownNow()
        }

        inferenceExecutor.awaitTermination(15, TimeUnit.SECONDS)  // wait for current task (just in case)

    }
}