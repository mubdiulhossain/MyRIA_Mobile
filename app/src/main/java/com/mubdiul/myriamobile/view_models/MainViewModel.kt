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

    private val _darkMode = MutableLiveData<Int>()
    val darkMode: LiveData<Int> = _darkMode

    // this function loads the mask color settings stored from app folder, if not exists creates one
    private suspend fun initSettings() : Boolean {
        try {
            val result = repositoryFile.loadSettings()
            _darkMode.value = UserSettings.uiSettings.darkModeConfig


            val captured = repositoryFile.createSubDirectory("MyRiaCaptured")
                ?: throw IllegalStateException("captured folder failed to create")
            val chosenImageTemp = repositoryFile.createSubDirectory("ChosenImageTemp")
                ?: throw IllegalStateException("chosenImageTemp folder failed to create")
            val rbv = repositoryFile.createSubDirectory("RBVOutputs")
                ?: throw IllegalStateException("rbv folder failed to create")
            val od = repositoryFile.createSubDirectory("ODOutputs")
                ?: throw IllegalStateException("od folder failed to create")
            val lesion = repositoryFile.createSubDirectory("LesionOutputs")
                ?: throw IllegalStateException("lesion folder failed to create")
            val overlay = repositoryFile.createSubDirectory("MaskOverlay")
                ?: throw IllegalStateException("overlay folder failed to create")
            val settings = repositoryFile.createSubDirectory("Settings")
                ?: throw IllegalStateException("settings folder failed to create")

            UserSettings.initImageDirs(
                captured,
                "$chosenImageTemp/${UserSettings.ORIGINAL_IMAGE_FILE_NAME}",
                rbv,
                od,
                lesion,
                "$overlay/${UserSettings.OVERLAY_IMAGE_FILE_NAME}",
                settings
            )

            return result
        }
        catch (e: Exception) {
            Log.i(TAG, "initSettings: $e")
            return false
        }
    }

    fun initProcessingModules() {
        viewModelScope.launch {
            try {
                val totalProcesses = 3

                var stepProcess = 1

                updateProgressStatus(
                    "Loading image processing modules...",
                    stepProcess,
                    totalProcesses
                )

                if (!initSettings()) throw IllegalStateException("Failed to init settings, settings file might be corrupted or missing permissions.")

                val isPythonSuccess = PythonRepository.initAndroidPythonHandler( //TODO()
                    UserSettings.maskColorSettings,
                    640)

                if (!isPythonSuccess) {
                    throw IllegalStateException("Failed to init python.")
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
