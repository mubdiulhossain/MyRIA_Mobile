package com.mubdiul.myriamobile.view_models

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.repository.ServiceRepository
import com.mubdiul.myriamobile.utility.ClassificationState
import com.mubdiul.myriamobile.utility.Constants
import kotlinx.coroutines.flow.StateFlow

class CameraViewModel(
    private val serviceRepository: ServiceRepository
) : ViewModel() {
    private val TAG = "CameraViewModel"

    // ------------------- Camera Fragment -------------------
    val cameraState = MutableLiveData<CameraState>()
    val classificationState: StateFlow<ClassificationState>
        get() = serviceRepository.classificationState

    // ------------------- UI Flows -------------------
    private val _loadRequestFromCameraFragment = MutableLiveData<Uri>()
    val loadRequestFromCameraFragment: LiveData<Uri> = _loadRequestFromCameraFragment

    // ------------------- Load & preprocess -------------------
    fun requestCameraFromUri(uri: Uri) {
        _loadRequestFromCameraFragment.value = uri
    }

    //Fundus Classification var
    private var frameCount = 0
    private val framesToSkip = 20

    val userSettings = UserSettings

    // ------------------- Classification -------------------
    fun resetFrameCounter() {
        frameCount = 0
    }
    fun classifyCameraFundusImage(
        bitmap : Bitmap,
    ) {
        if (frameCount++ % framesToSkip != 0) {
            return
        }
        val imageSize = Constants.FUNDUS_CLASSIFIER_IMAGE_SIZE
        serviceRepository.classifyFundusImage(bitmap, imageSize)
    }
}
class CameraViewModelFactory(
    private val serviceRepository: ServiceRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(CameraViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return CameraViewModel(serviceRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}