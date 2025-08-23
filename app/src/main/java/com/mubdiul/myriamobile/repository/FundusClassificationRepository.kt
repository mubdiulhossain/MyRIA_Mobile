package com.mubdiul.myriamobile.repository

import android.content.Context
import android.util.Log
import com.mubdiul.myriamobile.models.FundusClassificationLite
import com.mubdiul.myriamobile.utility.ClassificationState
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object FundusClassificationRepository {

    private val TAG = "FundusClassificationRepository"
    private val fundusClassificationExecutor = Executors.newSingleThreadExecutor()
    val fundusClassificationExecutorDispatcher = fundusClassificationExecutor.asCoroutineDispatcher()

    private lateinit var fundusClassModel: FundusClassificationLite
    private var isInitialized = false

    suspend fun initModelInstance(appContext: Context): Boolean {
        return withContext(fundusClassificationExecutorDispatcher) {
            try {
                fundusClassModel = FundusClassificationLite.getInstance(
                    appContext.applicationContext,
                    useNNAPI = true,
                )
                Log.d(TAG, "initFundusCFModel: Initialization successful")
                return@withContext true
            } catch (e: Exception) {
                Log.e(TAG, "initFundusCFModel: Initialization failed", e)
                return@withContext false
            }
        }
    }

    suspend fun loadModel(): Boolean {
        return withContext(fundusClassificationExecutorDispatcher) {
            isInitialized = fundusClassModel.load()
            isInitialized
        }
    }

    suspend fun getFundusClassPrediction(inputBuffer: ByteBuffer): ClassificationState {

        if (!isInitialized) {
            Log.e(TAG, "getFundusSinglePrediction: Model not initialized.")
            return ClassificationState.NotDetected
        }

        return withContext(fundusClassificationExecutorDispatcher) {
            fundusClassModel.predict(inputBuffer) ?: ClassificationState.NotDetected
        }
    }

    fun closeDispatchers() {
        if (isInitialized) {
            fundusClassModel.close()
        }

        fundusClassificationExecutor.shutdown()
        try {
            if (!fundusClassificationExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                fundusClassificationExecutor.shutdownNow()
            }
        } catch (e: InterruptedException) {
            fundusClassificationExecutor.shutdownNow()
        }
    }
}