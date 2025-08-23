package com.mubdiul.myriamobile.view_models


import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.graphics.scale
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.mubdiul.myriamobile.repository.FileHandlingRepository
import com.mubdiul.myriamobile.repository.FundusClassificationRepository
import com.mubdiul.myriamobile.repository.ImageRepository
import com.mubdiul.myriamobile.repository.PythonRepository
import com.mubdiul.myriamobile.repository.Res50UNetRepository
import com.mubdiul.myriamobile.utility.ClassificationState
import com.mubdiul.myriamobile.utility.ProcessingState
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.support.image.TensorImage
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

class DashViewModel(
    private val repositoryFile: FileHandlingRepository

) : ViewModel(){
    private val TAG = "DashViewModel"
/*    private val _cameraUriLiveData = MutableLiveData<Uri?>()
    val cameraUriLiveData: LiveData<Uri?> get() = _cameraUriLiveData*/

    private val _originalImageLiveData = MutableLiveData<ImageData?>()
    val originalImageLiveData: LiveData<ImageData?> get() = _originalImageLiveData

    private val _processedImageLiveData = MutableLiveData<Bitmap?>()
    val processedImageLiveData: LiveData<Bitmap?> get() = _processedImageLiveData

    private val _processingState = MutableLiveData<ProcessingState>()
    val processingState: LiveData<ProcessingState> get() = _processingState

    private val _classificationState = MutableStateFlow<ClassificationState>(ClassificationState.NotDetected)
    val classificationState: StateFlow<ClassificationState> = _classificationState

    private val _showProgressEvent = Channel<Runnable>(Channel.BUFFERED)
    val showProgressEvent: LiveData<Runnable> = _showProgressEvent.receiveAsFlow().asLiveData()

    private val _pathsReady = MutableLiveData<Boolean?>(null)
    val pathsReady: MutableLiveData<Boolean?> = _pathsReady

    val issuesHideEnabled = false
    val completedHideEnabled = true
    var originalImagePath: String? = null
    var overlayMaskAbsPath: String? = null

    //image settings
    private var roiIdentify      = ImageRepository.defaultImageSettings()["identify_roi"] == 1.0 //1.0 = true
    private var odDLAssists      = ImageRepository.defaultImageSettings()["od_dl_assists"] == 1.0
    private var imageResizeValue = ImageRepository.defaultImageSettings()["image_resize"] ?: 0.5//quality value
    private var isODSettingChanged = false

    private var frameCount = 0
    private val framesToSkip = 20

    //Saved and Processed Image Tracking
    //this is going to track the images that are cached in mria data folder. when app closed or new
    //images loaded, it will delete the previous cache.
    private val currentProcessedMaskPaths  = LinkedHashMap<String, String>()
    private val allProcessedMaskPathsSoFar = LinkedHashMap<String, String>()
    private var lastMaskColorSettings: LinkedHashMap<String, Int>? = null

    private lateinit var rbvMaskFolderPath: String
    private lateinit var odMaskFolderPath: String
    private lateinit var lesionMaskFolderPath: String
    private lateinit var overlayMaskSavePath: String

    private var imageProcessingJob: Job? = null
    private var imageLoadJob: Job? = null

    private val heavyTaskMutex = Mutex() // for stopping load and process coroutine together

    val cameraState = MutableLiveData<CameraState>()

    init {
        viewModelScope.launch {
            // Processed Mask Directories:
            // might be moved to MainViewModel.
            val rbv    = repositoryFile.createSubDirectory("RBVOutputs")
            val od     = repositoryFile.createSubDirectory("ODOutputs")
            val lesion = repositoryFile.createSubDirectory("LesionOutputs")
            val overlay= repositoryFile.createSubDirectory("MaskOverlay")

            if (rbv != null && od != null && lesion != null && overlay != null) {
                rbvMaskFolderPath    = rbv
                odMaskFolderPath     = od
                lesionMaskFolderPath = lesion
                overlayMaskSavePath  = overlay

                _pathsReady.postValue(true)
            } else {
                _pathsReady.postValue(false)
            }
            //TODO() init fetch settings
        }
    }

    /*below method is called when an image is chosen either captured or from storage, it will
    1. copy the image into app storage temporarily,
    2. generate bitmap,
    3. preprocess the image (non-dl, inside python) based on the image settings,
    4. set python to process and predict for this preprocessed image.
    5. finally update UI with preprocessed bitmap or any errors.*/
    fun loadAndPreprocessChosenImage(uri: Uri){
        // most of the error handling are redundant to ensure app won't crash
        imageLoadJob = viewModelScope.launch {

            heavyTaskMutex.withLock {
                val listOfIssues = mutableListOf<String>()

                try {

                    val thisProcessCount = 5
                    val totalProcesses = thisProcessCount +
                            (if (imageResizeValue != 1.0) 1 else 0 ) +
                            (if (roiIdentify) 1 else 0)

                    var stepProcess = 1 // easier with index 1 instead of 0

                    updateProgressStatus(
                        "Loading image...",
                        "Reading chosen image.",
                        stepProcess,
                        totalProcesses
                    )

                    val path = repositoryFile.copyFileToInternalStorage(
                        uri,
                        "ChosenImageTemp",
                        "original_image.png" //TODO() use a variable for consistency
                    )

                    if (path==null) {
                        throw IllegalStateException("Invalid image path. $path")
                    }

                    val classificationResult = classifySingleFundusImage(path)

                    Log.i(TAG, "loadAndPreprocessChosenImage: isFundus: $classificationResult")

                    stepProcess++
                    updateProgressStatus(
                        "",
                        "Initializing image in Android-Python Handler.",
                        stepProcess,
                        totalProcesses
                    )
                    // Sets the actual self.fundus_image inside APH to whatever valid
                    // image path is provided. we will use this self.fundus_image for processing.
                    val isSetSuccess = PythonRepository.setFundus(path)

                    if (!isSetSuccess) {
                        throw IllegalStateException(
                            "Unable to initializing image in Android-Python Handler."
                        )
                    }

                    if (imageResizeValue != 1.0) {

                        stepProcess++
                        updateProgressStatus(
                            "",
                            "Resizing image",
                            stepProcess,
                            totalProcesses
                        )

                        val isSuccess = PythonRepository.resizeImage(imageResizeValue)

                        if (!isSuccess) {
                            listOfIssues.add("Failed to resize image.")
                        }
                    }
                    if (roiIdentify) {

                        stepProcess++
                        updateProgressStatus(
                            "",
                            "Identifying Region of Interest.",
                            stepProcess,
                            totalProcesses
                        )

                        val isROISuccess = PythonRepository.identifyROI()

                        if (!isROISuccess) {
                            listOfIssues.add("Failed to identify ROI.")
                        }
                    }

                    stepProcess++
                    updateProgressStatus(
                        "",
                        "Saving pre-processed image.",
                        stepProcess,
                        totalProcesses
                    )
                    val isSaveSuccess = PythonRepository.saveCurrentAPHImage(path)

                    if (!isSaveSuccess) {
                        throw IllegalStateException("Unable to save in Android-Python Handler.")
                    }
                    stepProcess++
                    updateProgressStatus(
                        "",
                        "Loading pre-processed image.",
                        stepProcess,
                        totalProcesses
                    )

                    val originalBitmap = repositoryFile.loadImageFromStorage(
                        path
                    )
                    if (originalBitmap==null) {
                        throw IllegalStateException("Failed to load image from app storage")
                    }
                    val imageName = repositoryFile.getFileName(uri) ?: "Image"
                    _processingState.value = ProcessingState.CompletedProgress(
                        "Done loading."
                    )

                    _originalImageLiveData.postValue(
                        ImageData(
                            originalBitmap,
                            imageName
                        )
                    )

                    originalImagePath = path

                    allProcessedMaskPathsSoFar.clear()
                    currentProcessedMaskPaths.clear()

                    resetSettingsTracker()

                    _processingState.value = ProcessingState.Issues(
                        listOfIssues
                    )
                }
                catch (e: Exception){
                    Log.e(TAG, "loadAndPreprocessChosenImage: ", e)
                    listOfIssues.add(e.message ?: "Unknown error")
                    _processingState.value = ProcessingState.Issues(
                        listOfIssues
                    )
                    originalImagePath = null
                }
            }
        }
    }
    fun processedButtonPressed(
        isRBVChecked : Boolean,
        isODChecked: Boolean,
        isLesionChecked: Boolean
    ){
        imageProcessingJob = viewModelScope.launch {
            heavyTaskMutex.withLock {
                val listOfIssues        = mutableListOf<String>()

                // we keep a copy of current overlay image. since we will update the next changes in
                // currentProcessedMaskPaths. so we can compare between what was added, and or if unchanged
                val previousProcessedMasks = currentProcessedMaskPaths.keys.toSet()

                //currentProcessedMaskPaths.clear()

                try {

                    val rbvProcessNumber        = if (isRBVChecked) 2 else 0
                    val odProcessNumber         = if (isODChecked) 1 else 0
                    val lesionProcessNumber     = if (isLesionChecked) 4 else 0
                    val otherProcessNumber      = 4

                    val totalProcesses = rbvProcessNumber +
                            odProcessNumber +
                            lesionProcessNumber +
                            otherProcessNumber

                    var stepProcess = 1

                    updateProgressStatus(
                        "Validating...",
                        "Checking if an image exists.",
                        stepProcess,
                        totalProcesses
                    )
                    if (originalImagePath.isNullOrBlank())
                        throw IllegalStateException("No image is exists!")

                    val rbvKey = "bloodVesselMask"

                    if (isRBVChecked) {
                        // If not processed yet, run segmentation ONCE.
                        if (allProcessedMaskPathsSoFar[rbvKey].isNullOrEmpty()) {
                            val issueRBV = rbvSegmentation(stepProcess, totalProcesses)
                            if (issueRBV != null) listOfIssues.add(issueRBV)
                        }

                        // Ensure it's present in the current overlay if we have a processed path.
                        allProcessedMaskPathsSoFar[rbvKey]?.let { processedPath ->
                            if (currentProcessedMaskPaths[rbvKey].isNullOrEmpty()) {
                                currentProcessedMaskPaths[rbvKey] = processedPath
                            }
                        }
                    } else {
                        // Not selected now: remove only from current overlay
                        currentProcessedMaskPaths.remove(rbvKey)
                    }

                    /*
                    TODO() if we changed the rbv settings. idk how settings can affect yet
                    if (isRBVSettingsChanged) {
                        allProcessedMaskPathsSoFar.remove("bloodVesselMask")
                    }*/

                    // checks if previously od exists.if they don't, we process. also if OD Settings
                    // are changed, it will also remove regardless they're processed before or not cause
                    // that mask needs to be updated.

                    val odKeys = listOf("opticCircleMask", "opticCenterMask")

                    if (isODChecked) {
                        // Check if all OD keys were processed previously
                        val allODProcessedPreviously = odKeys.all { !allProcessedMaskPathsSoFar[it].isNullOrEmpty() }

                        if (allODProcessedPreviously) {
                            // Add OD masks to current overlay if they’re missing
                            odKeys.forEach { key ->
                                if (currentProcessedMaskPaths[key].isNullOrEmpty()) {
                                    currentProcessedMaskPaths[key] = allProcessedMaskPathsSoFar[key]!!
                                }
                            }
                        } else {
                            // Must process OD since not all keys exist in allProcessedMaskPathsSoFar
                            val issueOD = odLocalization(stepProcess, totalProcesses)
                            if (issueOD != null) {
                                listOfIssues.add(issueOD)
                            }
                        }
                    } else {
                        // OD not selected → remove from current overlay (but not from allProcessedMaskPathsSoFar)
                        odKeys.forEach { key ->
                            currentProcessedMaskPaths.remove(key)
                        }
                    }


                    val lesionKeys = (0..4).map { "lesion_output_$it" }

                    if (isLesionChecked) {

                        val lesionsNotProcessedForCurrentImage = lesionKeys.any { key ->
                            allProcessedMaskPathsSoFar[key].isNullOrEmpty()
                        }

                        if (lesionsNotProcessedForCurrentImage) {

                            val issue = lesionDetection(stepProcess, totalProcesses)
                            if (issue != null) listOfIssues.add(issue)
                        }

                        lesionKeys.forEach { key ->
                            val path = allProcessedMaskPathsSoFar[key]
                            if (!path.isNullOrEmpty() && currentProcessedMaskPaths[key].isNullOrEmpty()) {
                                currentProcessedMaskPaths[key] = path
                            }
                        }
                    } else {
                        // Not selected this time: remove from current overlay (keep history in allProcessedMaskPathsSoFar)
                        lesionKeys.forEach { key ->
                            currentProcessedMaskPaths.remove(key)
                        }
                    }

                    allProcessedMaskPathsSoFar.putAll(currentProcessedMaskPaths)

                    Log.i(TAG, "processedButtonPressed: allProcessedMaskPathsSoFar $allProcessedMaskPathsSoFar")
                    Log.i(TAG, "processedButtonPressed: currentProcessedMaskPaths $currentProcessedMaskPaths")

                    val currentFeatures = currentProcessedMaskPaths.keys.toSet()

                    //val addedFeatures = currentFeatures - previousProcessedMasks
                    //val removedKeys = previousProcessedMasks - currentFeatures

                    val isUnchanged = previousProcessedMasks == currentFeatures

                    if (isUnchanged) {
                        _processingState.value = ProcessingState.CompletedProgress(
                            "No changed made!"
                        )
                        resetSettingsTracker()
                        _processingState.value = ProcessingState.Issues(listOfIssues)
                        return@launch
                    }

                    stepProcess++
                    updateProgressStatus(
                        "Generating Masks...",
                        "Almost done.",
                        stepProcess,
                        totalProcesses
                    )

                    val overlayAbsPath = overLayMasks()
                    if (overlayAbsPath.isNullOrEmpty()){
                        throw IllegalStateException("Overlay generation failed.")
                    }

                    stepProcess++
                    updateProgressStatus(
                        "",
                        "",
                        stepProcess,
                        totalProcesses
                    )

                    val overlayBitmap = repositoryFile.loadImageFromStorage(
                        overlayAbsPath
                    )
                    if (overlayBitmap==null) {
                        throw IllegalStateException("Failed to load overlay image from storage")
                    }
                    _processedImageLiveData.value = overlayBitmap

                    _processingState.value = ProcessingState.CompletedProgress(
                        "Processing Completed!"
                    )

                    Log.i(TAG, "processedButtonPressed: listOfIssues $listOfIssues")
                    _processingState.value = ProcessingState.Issues(listOfIssues)
                }

                catch (e: Exception) {

                    Log.e(TAG, "loadAndPreprocessChosenImage: ", e)
                    listOfIssues.add(e.message ?: "Unknown error")
                    _processingState.value = ProcessingState.Issues(listOfIssues)

                }
            }
        }
    }
    private suspend fun rbvSegmentation(stepProcess: Int, totalProcesses: Int) : String? {
        try {
            var stepProcessRBV = stepProcess

            stepProcessRBV++
            updateProgressStatus(
                "Identifying RBVs...",
                "Pre-processing.",
                stepProcessRBV,
                totalProcesses
            )

            val rbvAbsPath = PythonRepository.applyRBV(rbvMaskFolderPath)

            if (rbvAbsPath.isNullOrEmpty()) {
                throw IllegalStateException("RBV unsuccessful")
            }
            currentProcessedMaskPaths.put("bloodVesselMask", rbvAbsPath)
            stepProcessRBV++
            updateProgressStatus(
                "RBV segmentation completed...",
                "",
                stepProcessRBV,
                totalProcesses
            )
        }
        catch (e: Exception) {
            return e.message ?: "Unknown Error"
        }
        return null
    }
    private suspend fun odLocalization(stepProcess: Int, totalProcesses: Int) : String? {

        try {

            var stepProcessLesion = stepProcess

            stepProcessLesion++
            updateProgressStatus(
                "Identifying OD localization...",
                "Pre-processing",
                stepProcessLesion,
                totalProcesses
            )
            val odSavedPaths = PythonRepository.applyODLoc(
                odMaskFolderPath
            )

            if (odSavedPaths.isNullOrEmpty()){
                throw IllegalStateException("OD: Failed to process OD masks.")
            }

            currentProcessedMaskPaths.putAll(odSavedPaths)

            stepProcessLesion++
            updateProgressStatus(
                "OD localization completed...",
                "Completed. Took _seconds seconds",
                stepProcessLesion,
                totalProcesses
            )
        }
        catch (e: Exception) {
            return e.message ?: "Unknown Error"
        }
        return null
    }
    private suspend fun lesionDetection(stepProcess : Int, totalProcesses : Int): String? {

        try {

            var stepProcessLesion = stepProcess

            stepProcessLesion++
            updateProgressStatus(
                "Identifying DR Lesions...",
                "Pre-processing",
                stepProcessLesion,
                totalProcesses
            )

            val startTime = System.nanoTime()
            val preprocessedInput = PythonRepository.preProcessForPrediction()

            if (preprocessedInput==null) {
                throw IllegalStateException("Lesion: Failed to preprocess.")
            }

            stepProcessLesion++
            updateProgressStatus(
                "",
                "Predicting",
                stepProcessLesion,
                totalProcesses
            )

            val output = Res50UNetRepository.inference(preprocessedInput)

            if (output==null) {
                throw IllegalStateException("Lesion: DL Prediction failed.")
            }
            stepProcessLesion++
            updateProgressStatus(
                "",
                "Post-processing",
                stepProcessLesion,
                totalProcesses
            )

            val lesionSavedPaths = PythonRepository.postProcessPrediction(
                output,
                lesionMaskFolderPath
            )

            if (lesionSavedPaths.isNullOrEmpty()){
                throw IllegalStateException("Lesion: Failed to save lesion masks.")
            }
            val seconds =
                TimeUnit.MILLISECONDS.toSeconds(
                    (System.nanoTime() - startTime) / 1000000
                )

            currentProcessedMaskPaths.putAll(lesionSavedPaths)

            stepProcessLesion++
            updateProgressStatus(
                "DR detection completed...",
                "Completed. Took $seconds seconds",
                stepProcessLesion,
                totalProcesses
            )
        }
        catch (e: Exception) {
            return e.message ?: "Unknown Error"
        }
        return null
    }
    private suspend fun overLayMasks() : String? {

        return try {
            PythonRepository.generateOverlayForDash(
                currentProcessedMaskPaths.values.toTypedArray(),
                overlayMaskSavePath
            )
        } catch (_ : Exception) {
            null
        }
    }
    private fun updateProgressStatus(
        mainProcessText: String,
        subProcessText: String,
        currentProcess: Int,
        totalProcess: Int,
        //hideEnabled: Boolean
    ){
        val percentage = (currentProcess.toFloat()/totalProcess)*100

        Log.i(TAG, "updateProgressStatus: $percentage, $currentProcess, $totalProcess")

        _processingState.value  = ProcessingState.CurrentProgress(
            mainProcessText,
            subProcessText,
            percentage,
            false
            )
    }
    override fun onCleared() {
        super.onCleared()
        //PythonRepository.closeDispatcher()// Free thread TODO()
    }

    private fun resetSettingsTracker() {
        isODSettingChanged = false
        //isLesionSettingsChanged = false
    }
    fun resetProgressAndStartTask(task: Runnable) {
        viewModelScope.launch {
            _showProgressEvent.send(task)
        }
    }
    fun resetFrameCounter() {
        frameCount = 0
    }
    //Camera View
    fun classifyCameraFundusImage(
        bitmap : Bitmap,
    ) {
        val imageSize = 256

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

    suspend fun classifySingleFundusImage(path: String) : ClassificationState
            = withContext(FundusClassificationRepository.fundusClassificationExecutorDispatcher) {
        val imageSize = 256.0
        try {
            //OPENCV PROCESSING STARTS... TODO() self note. This should go to separate image processing class

            val loadedMat = Imgcodecs.imread(path)
            if (loadedMat.empty()) {
                Log.e(TAG, "Failed to load image with OpenCV from path: $path")
                throw IllegalStateException("Failed to load image with OpenCV.")
            }
            Log.i(TAG, "classifySingleFundusImage: Opencv have an image")
            val rgbMat = Mat()
            Imgproc.cvtColor(loadedMat, rgbMat, Imgproc.COLOR_BGR2RGB)

            val resizedMat = Mat()
            val dSize = Size(imageSize, imageSize)
            Imgproc.resize(rgbMat, resizedMat, dSize, 0.0, 0.0, Imgproc.INTER_AREA)

            val pixelBytes = ByteArray(resizedMat.total().toInt() * resizedMat.elemSize().toInt())
            resizedMat.get(0, 0, pixelBytes)
            //OPENCV PROCESSING ENDS


            val inputBuffer = ByteBuffer.allocateDirect(pixelBytes.size)
            inputBuffer.put(pixelBytes)
            inputBuffer.rewind()

            // Run the prediction
            val classificationResult  = FundusClassificationRepository.getFundusClassPrediction(inputBuffer)

            // Release all Mat objects
            loadedMat.release()
            rgbMat.release()
            resizedMat.release()

            return@withContext classificationResult
        } catch (e: Exception) {
            Log.i(TAG, "classifySingleFundusImage: ${e.message ?: "Unknown Error"}")
            return@withContext ClassificationState.NotDetected
        }
    }

    fun fetchSettings(){

        viewModelScope.launch {
            // Loading Image Settings: this error should not occur unless a permission is changed.
            // TODO() may need to make UI loading.
            try {
                val imageSettings: LinkedHashMap<String, Double>? =
                    repositoryFile.getImageSettings()

                if (imageSettings.isNullOrEmpty()) {
                    throw IllegalStateException("Couldn't fetch image settings update.")
                }

                val odAssistSettings = (imageSettings["od_dl_assists"]) == 1.0

                //TODO() this two may need to ask user to update the current image. if so add that
                // function
                imageResizeValue = (imageSettings["image_resize"]) ?: imageResizeValue
                roiIdentify      = (imageSettings["identify_roi"]) == 1.0

                isODSettingChanged = odAssistSettings != odDLAssists
                odDLAssists = odAssistSettings

            }
            catch (e: Exception) {
                Log.i(TAG, "fetchSettings: $e")

                _processingState.value  = ProcessingState.Issues(
                    listOf(e.message ?: "Unknown Error")
                )
            }
            try {

                val maskSettings: LinkedHashMap<String, Int>? = repositoryFile.getMaskColor()

                if (maskSettings.isNullOrEmpty())
                {
                    throw IllegalStateException("Couldn't fetch mask update.")
                }
                if (lastMaskColorSettings == maskSettings) {
                    return@launch
                }

                val isMaskSettingsUpdate = PythonRepository.updateMaskColorsInHandler(
                    maskSettings
                )
                if (!isMaskSettingsUpdate) {
                    throw IllegalStateException("Couldn't save mask for overlay.")
                }

                lastMaskColorSettings = maskSettings

                //update the current overlay with new colors.
                val overlayAbsPath = overLayMasks()

                if (overlayAbsPath.isNullOrEmpty()){
                    throw IllegalStateException("Unable to change mask color.")
                }

                val overlayBitmap = repositoryFile.loadImageFromStorage(
                    overlayAbsPath
                )
                if (overlayBitmap==null) {
                    throw IllegalStateException("Failed to load overlay image from storage")
                }
                _processedImageLiveData.value = overlayBitmap

                _processingState.value = ProcessingState.CompletedProgress(
                    "Mask color updated!"
                )
            } catch (e: Exception) {
                Log.i(TAG, "fetchSettings: $e")

                _processingState.value  = ProcessingState.Issues(
                    listOf(e.message ?: "Unknown Error")
                )
            }
        }
    }

    //TODO() don't need to generate URI every time. it will always be in captured file. same image file.
    // so call the repo when init. once camera button pressed just send the generated URI
/*    fun getCameraUri() { // this will generate an URI to the app storage. runs separately from Main.
        viewModelScope.launch(Dispatchers.IO) {
            val uri = repositoryFile.createCaptureFileUri()
            _cameraUriLiveData.postValue(uri)
        }
    }*/

}
data class ImageData(
    val imageBitmap: Bitmap,
    val fileName: String?
)
enum class CameraState { START, STOP }

class DashViewModelFactory(
    private val repositoryFile: FileHandlingRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DashViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return DashViewModel(repositoryFile) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}