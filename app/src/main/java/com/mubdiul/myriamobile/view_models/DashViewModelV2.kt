package com.mubdiul.myriamobile.view_models

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.repository.ServiceRepository
import com.mubdiul.myriamobile.services.ImageProcessingService
import com.mubdiul.myriamobile.utility.ProcessingState
import com.mubdiul.myriamobile.utility.ProcessingTask
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.String

class DashViewModelV2(
    private val serviceRepository: ServiceRepository
) : ViewModel() {

    private val TAG = "DashViewModel"

    val originalImageLiveData: LiveData<ImageData?>
        get() = serviceRepository.originalImageLiveData

    val processedImageLiveData: LiveData<Bitmap?>
        get() = serviceRepository.processedImageLiveData

    val processingState: LiveData<ProcessingState>
        get() = serviceRepository.processingState

    val isAnyTaskRunning: LiveData<Boolean>
        get() = serviceRepository.isAnyTaskRunning


    private val _showProgressEvent = Channel<Runnable>(Channel.BUFFERED)
    val showProgressEvent: LiveData<Runnable> = _showProgressEvent.receiveAsFlow().asLiveData()


    // ------------------- Module & state tracking -------------------
    private var isRBVChecked = false
    private var isODChecked = false
    private var isDRChecked = false

    private var hasInitialized = false
    init {
        serviceRepository.isServiceReady.observeForever { isReady ->
            if (isReady && !hasInitialized) {
                serviceRepository.dashActivityObservers()
                Log.i("MainViewModel", "Service is ready, starting module initialization.")
                hasInitialized = true
            }
        }
    }


    // ------------------- Module toggles -------------------
    fun updateRBVChecked(isChecked: Boolean) {
        this.isRBVChecked = isChecked
    }

    fun updateODChecked(isChecked: Boolean) {
        this.isODChecked = isChecked
    }

    fun updateLesionChecked(isChecked: Boolean) {
        this.isDRChecked = isChecked
    }

    // Command methods to send tasks to the service
    fun loadNewImage(uri: Uri) {
        serviceRepository.requestTask(ProcessingTask.LoadImage(uri))
    }

    fun startProcessing() {
        serviceRepository.requestTask(
            ProcessingTask.RunProcess(isRBVChecked, isODChecked, isDRChecked)
        )
    }

    fun stopProcessing() {
        serviceRepository.requestTask(
            ProcessingTask.StopService
        )
    }

    fun resetProgressAndStartTask(task: Runnable) {
        viewModelScope.launch {
            _showProgressEvent.send(task)
        }
    }
}
data class ImageData(
    val imageBitmap: Bitmap,
    val fileName: String?
)
enum class CameraState { START, STOP }

class DashViewModelFactory(
    private val serviceRepository: ServiceRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DashViewModelV2::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return DashViewModelV2(serviceRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}