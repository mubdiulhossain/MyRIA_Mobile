package com.mubdiul.myriamobile.view_models


import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.repository.FileHandlingRepository
import com.mubdiul.myriamobile.repository.FundusClassificationRepository
import com.mubdiul.myriamobile.repository.ImageRepository
import com.mubdiul.myriamobile.repository.PythonRepository
import com.mubdiul.myriamobile.repository.Res50UNetRepository
import com.mubdiul.myriamobile.utility.ProcessingState
import kotlinx.coroutines.launch

class MainViewModel(
    private val repositoryFile: FileHandlingRepository
) : ViewModel() {
    private val TAG = "MainViewModel"

    private val _processingState = MutableLiveData<ProcessingState>()
    val processingState: LiveData<ProcessingState> get() = _processingState

    // this function loads the mask color settings stored from app folder, if not exists creates one
    private suspend fun checkMaskSettings() : LinkedHashMap<String, Int>?  {

        try {
            var savedMaskColors = repositoryFile.getMaskColor()

            if (savedMaskColors != null) {
                return savedMaskColors
            }
            savedMaskColors = UserSettings.maskColorSettings
            val result = repositoryFile.saveMaskColor(savedMaskColors)
            return if (result) savedMaskColors else null
        }
        catch (e: Exception) {
            Log.i(TAG, "checkMaskSettings: $e")
            return null
        }
    }
    // same as mask settings, but for image settings.
    private suspend fun checkImageSettings() :  LinkedHashMap<String, Double>? {
        try {
            var savedImageSettings = repositoryFile.getImageSettings()
            if (savedImageSettings != null) {
                return savedImageSettings
            }
            savedImageSettings = ImageRepository.defaultImageSettings()
            val result = repositoryFile.saveImageSettings(savedImageSettings)

            return if (result) savedImageSettings else null
        }
        catch (e : Exception) {
            Log.i(TAG, "checkMaskSettings: $e")
            return null
        }
    }

    fun initProcessingModules() {
        viewModelScope.launch {
            try {
                val totalProcesses = 4

                var stepProcess = 1

                updateProgressStatus(
                    "Loading Settings...",
                    stepProcess,
                    totalProcesses
                )

                val maskSettings = checkMaskSettings()

                if (maskSettings == null) {
                    throw IllegalStateException("Mask Settings not found...")
                }
                val imageSettings = checkImageSettings()

                if (imageSettings == null) {
                    throw IllegalStateException("Image Settings not found.")
                }

                stepProcess++
                updateProgressStatus(
                    "Loading image processing modules...",
                    stepProcess,
                    totalProcesses
                )

                val isPythonSuccess = PythonRepository.initAndroidPythonHandler( //TODO()
                    maskSettings,
                    640)

                if (!isPythonSuccess) {
                    throw IllegalStateException("Failed to init python")
                }

                stepProcess++
                updateProgressStatus(
                    "Loading DR detection model...",
                    stepProcess,
                    totalProcesses
                )

                val isResUNetSuccess = Res50UNetRepository.loadModel()

                if (!isResUNetSuccess) {
                    throw IllegalStateException("Res50UNet failed to load")
                }

                stepProcess++
                updateProgressStatus(
                    "Loading Fundus image detection model",
                    stepProcess,
                    totalProcesses
                )

                val isFundusClassSuccuss = FundusClassificationRepository.loadModel()

                if (!isFundusClassSuccuss) {
                    throw IllegalStateException("Fundus Classifier failed to load")
                }

                _processingState.value =  ProcessingState.CompletedProgress("Loading complete...")
            }
            catch (e : Exception) {
                Log.i(TAG, "initProcessingModules: $e")
                _processingState.value = ProcessingState.Issues(listOf(
                    e.message ?: "Unknown Error"
                ))
            }
        }
    }

    private fun updateProgressStatus(
        mainProcessText: String,
        currentProcess: Int,
        totalProcess: Int,
    ){
        val percentage = (currentProcess.toFloat()/totalProcess)*100

        Log.i(TAG, "updateProgressStatus: $percentage, $currentProcess, $totalProcess")

        _processingState.value  = ProcessingState.CurrentProgress(
            mainProcessText,
            "",
            percentage,
            false
        )
    }

}
class MainViewModelFactory(
    private val repositoryFile: FileHandlingRepository
    ) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(repositoryFile) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
