package com.mubdiul.myriamobile.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.mubdiul.myriamobile.services.ImageProcessingService
import com.mubdiul.myriamobile.services.ImageProcessingServiceConnection
import com.mubdiul.myriamobile.services.ServiceConnectionCallback
import com.mubdiul.myriamobile.utility.ClassificationState
import com.mubdiul.myriamobile.utility.ProcessingState
import com.mubdiul.myriamobile.utility.ProcessingTask
import com.mubdiul.myriamobile.view_models.ImageData
import kotlinx.coroutines.flow.StateFlow

object ServiceRepository {
    private const val TAG = "ServiceRepository"
    private var serviceConnection: ImageProcessingServiceConnection? = null
    private var imageProcessingService: ImageProcessingService? = null

    private val _isServiceReady = MutableLiveData(false)
    val isServiceReady: LiveData<Boolean> get() = _isServiceReady

    // Public properties to be assigned directly from the service
    lateinit var processingState: LiveData<ProcessingState?>
        private set
    lateinit var originalImageLiveData: LiveData<ImageData?>
        private set
    lateinit var processedImageLiveData: LiveData<Bitmap?>
        private set
    lateinit var isAnyTaskRunning: LiveData<Boolean>
        private set
    lateinit var darkMode: LiveData<Int>
        private set
    lateinit var classificationState: StateFlow<ClassificationState>
        private set

    init {
        Log.i(TAG, "ServiceRepository instance created, Hashcode: ${hashCode()}")
    }

    fun bindService(appContext: Context) {
        if (serviceConnection == null) {
            serviceConnection = ImageProcessingServiceConnection(
                object : ServiceConnectionCallback {
                    override fun onServiceConnected(service: ImageProcessingService) {
                        imageProcessingService = service
                        Log.i(TAG, "onServiceConnected: true")

                        // Directly assign the service's LiveData and StateFlow to the repository's properties.
                        // This eliminates the need for redundant observers.
                        processingState = service.processingState
                        originalImageLiveData = service.originalImageLiveData
                        processedImageLiveData = service.processedImageLiveData
                        isAnyTaskRunning = service.isServiceBusy
                        darkMode = service.darkMode
                        classificationState = service.classificationState

                        _isServiceReady.postValue(true)
                    }
                }
            )
            Intent(
                appContext,
                ImageProcessingService::class.java
            ).also { intent ->
                ContextCompat.startForegroundService(appContext, intent)
                appContext.bindService(
                    intent,
                    serviceConnection!!,
                    Context.BIND_AUTO_CREATE
                )
            }
        }
    }
    fun isServiceRunning(): Boolean {
        return serviceConnection != null
    }

    fun requestTask(task: ProcessingTask) {
        if (isServiceRunning()){
            imageProcessingService?.requestTask(task)
                ?: throw RuntimeException("imageProcessingService is null")
        }
        else {
            throw RuntimeException("Service is not running")
        }
    }

    fun classifyFundusImage(bitmap: Bitmap, imageSize: Int) {
        imageProcessingService?.classifySingleImage(bitmap, imageSize)
            ?: throw RuntimeException("imageProcessingService is null")
    }

    fun stopAndUnbindService(appContext: Context) {
        if (serviceConnection?.isBound == true) {
            _isServiceReady.postValue(false)

            appContext.unbindService(serviceConnection!!)
            appContext.stopService(Intent(appContext, ImageProcessingService::class.java))

            serviceConnection = null
            imageProcessingService = null

            Log.i(TAG, "stopAndUnbindService: onDestroy: service is unbounded")
        }
    }
}