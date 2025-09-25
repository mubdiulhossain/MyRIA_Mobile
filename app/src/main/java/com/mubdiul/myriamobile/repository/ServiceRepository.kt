package com.mubdiul.myriamobile.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.mubdiul.myriamobile.services.ImageProcessingService
import com.mubdiul.myriamobile.services.ImageProcessingServiceConnection
import com.mubdiul.myriamobile.services.ServiceConnectionCallback
import com.mubdiul.myriamobile.utility.ProcessingState
import com.mubdiul.myriamobile.utility.ProcessingTask
import com.mubdiul.myriamobile.view_models.ImageData

object ServiceRepository {
    private const val TAG = "ServiceRepository"
    private var serviceConnection: ImageProcessingServiceConnection? = null
    private var imageProcessingService: ImageProcessingService? = null

    private val _isServiceReady = MutableLiveData<Boolean>()
    val isServiceReady: LiveData<Boolean> get() = _isServiceReady

    private val _processingState = MutableLiveData<ProcessingState>()
    private val _originalImageLiveData = MutableLiveData<ImageData?>()
    private val _processedImageLiveData = MutableLiveData<Bitmap?>()
    private val _isAnyTaskRunning = MutableLiveData<Boolean>()
    private val _darkMode = MutableLiveData<Int>()

    val processingState: LiveData<ProcessingState> get() = _processingState
    val originalImageLiveData: LiveData<ImageData?> get() = _originalImageLiveData
    val processedImageLiveData: LiveData<Bitmap?> get() = _processedImageLiveData
    val isAnyTaskRunning: LiveData<Boolean> get() = _isAnyTaskRunning
    val darkMode: LiveData<Int> get() = _darkMode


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

                        _isServiceReady.postValue(true)

                        service.processingState.observeForever { state ->
                            _processingState.postValue(state)
                        }
                        service.isServiceBusy.observeForever { isServiceBusy ->
                            _isAnyTaskRunning.postValue(isServiceBusy)
                        }
                    }
                }
            )
            Intent(appContext, ImageProcessingService::class.java).also { intent ->
                appContext.bindService(intent, serviceConnection!!, Context.BIND_AUTO_CREATE)
            }
        }
    }

    fun unbindService(appContext: Context) {
        if (serviceConnection?.isBound == true) {
            appContext.unbindService(serviceConnection!!)
            serviceConnection = null
            imageProcessingService = null
        }
    }
    fun requestTask(task: ProcessingTask) {
        imageProcessingService?.requestTask(task)
            ?: throw RuntimeException("imageProcessingService is null")
    }
    fun mainActivityObservers() {

        val service = imageProcessingService
            ?:throw RuntimeException("imageProcessingService is null")

        service.darkMode.observeForever { mode ->
            _darkMode.postValue(mode)
        }
    }

    fun dashActivityObservers() {

        val service = imageProcessingService
            ?:throw RuntimeException("imageProcessingService is null")

        service.originalImageLiveData.observeForever { imageData ->
            _originalImageLiveData.postValue(imageData)
        }

        service.processedImageLiveData.observeForever { processedImage ->
            _processedImageLiveData.postValue(processedImage)
        }
    }
}