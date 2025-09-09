package com.mubdiul.myriamobile.view_models

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.graphics.scale
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.repository.FundusClassificationRepository
import com.mubdiul.myriamobile.utility.ClassificationState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.tensorflow.lite.support.image.TensorImage

class CameraViewModel() : ViewModel() {
    private val TAG = "CameraViewModel"

    // ------------------- Camera Fragment -------------------
    val cameraState = MutableLiveData<CameraState>()

    private val _classificationState = MutableStateFlow<ClassificationState>(ClassificationState.NotDetected)
    val classificationState = _classificationState.asStateFlow()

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


    // ------------------- Classification -------------------
    fun resetFrameCounter() {
        frameCount = 0
    }
    fun classifyCameraFundusImage(
        bitmap : Bitmap,
    ) {
        val imageSize = UserSettings.FUNDUS_CLASSIFIER_IMAGE_SIZE

        viewModelScope.launch(FundusClassificationRepository.fundusClassificationExecutorDispatcher) {
            if (frameCount++ % framesToSkip != 0) {
                return@launch
            }
            val resized = bitmap.scale(imageSize, imageSize)
            val tensorImage = TensorImage.fromBitmap(resized)
            val inputBuffer = tensorImage.buffer

            val classificationResult  = FundusClassificationRepository.getFundusClassPrediction(inputBuffer)
            _classificationState.value = classificationResult
            Log.i(TAG, "processCameraFrame: prediction = $classificationResult")
            bitmap.recycle() // TODO() if image is fundus we may need this. idk
        }
    }

}