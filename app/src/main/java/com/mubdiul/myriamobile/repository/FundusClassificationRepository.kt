package com.mubdiul.myriamobile.repository

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.mubdiul.myriamobile.models.FundusClassificationLite
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object FundusClassificationRepository {

    private val TAG = "FundusClassificationRepository"
    private val fundusClassificationExecutor = Executors.newSingleThreadExecutor()
    private val fundusClassificationExecutorDispatcher = fundusClassificationExecutor.asCoroutineDispatcher()

    private lateinit var fundusClassModel: FundusClassificationLite
    private var isInitialized = false

    suspend fun initModelInstance(appContext: Context): Boolean {
        return withContext(fundusClassificationExecutorDispatcher) {
            try {
                fundusClassModel = FundusClassificationLite.getInstance(
                    appContext.applicationContext,
                    useNNAPI = true,
                    framesToSkip = 5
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

    suspend fun getFundusPrediction(bitmap: Bitmap): Float? {

        if (!isInitialized) {
            Log.e(TAG, "getFundusPrediction: Model not initialized.")
            return null
        }

        return withContext(fundusClassificationExecutorDispatcher) {
            val output = fundusClassModel.predict(bitmap)
            output?.get(0)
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