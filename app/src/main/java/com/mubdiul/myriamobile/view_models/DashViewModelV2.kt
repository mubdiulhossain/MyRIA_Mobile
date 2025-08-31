package com.mubdiul.myriamobile.view_models

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.graphics.scale
import androidx.lifecycle.*
import com.mubdiul.myriamobile.models.CanonicalImage
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.repository.FileHandlingRepository
import com.mubdiul.myriamobile.repository.FundusClassificationRepository
import com.mubdiul.myriamobile.repository.PythonRepository
import com.mubdiul.myriamobile.repository.Res50UNetRepository
import com.mubdiul.myriamobile.utility.ClassificationState
import com.mubdiul.myriamobile.utility.FundusProcessingAndroid
import com.mubdiul.myriamobile.utility.ImageProcessingState
import com.mubdiul.myriamobile.utility.LoadingState
import com.mubdiul.myriamobile.utility.ModuleState
import com.mubdiul.myriamobile.utility.OverLayState
import com.mubdiul.myriamobile.utility.ProcessingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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

class DashViewModelV2(
    private val repositoryFile: FileHandlingRepository,
    private val repositoryPython: PythonRepository,
    private val res50UNetRepository: Res50UNetRepository
) : ViewModel() {

    private val TAG = "DashViewModel"

    // ------------------- UI Flows -------------------
    private val _originalImageLiveData = MutableLiveData<ImageData?>()
    val originalImageLiveData: LiveData<ImageData?> get() = _originalImageLiveData

    private val _processedImageLiveData = MutableLiveData<Bitmap?>()
    val processedImageLiveData: LiveData<Bitmap?> get() = _processedImageLiveData

    private val _processingState = MutableLiveData<ProcessingState>()
    val processingState: LiveData<ProcessingState> get() = _processingState

    private val _classificationState = MutableStateFlow<ClassificationState>(ClassificationState.NotDetected)
    val classificationState = _classificationState.asStateFlow()

    private val _showProgressEvent = Channel<Runnable>(Channel.BUFFERED)
    val showProgressEvent: LiveData<Runnable> = _showProgressEvent.receiveAsFlow().asLiveData()


    // ------------------- current Image trace -------------------
    var canonicalImage : CanonicalImage? = null
    var originalImagePath: String? = null

    // ------------------- threading managers-------------------
    private var imageLoadJob: Job? = null
    private var imageProcessingJob: Job? = null
    private val heavyTaskMutex = Mutex() // for stopping load and process coroutine together

    // ------------------- Module & state tracking -------------------
    private var currentState: ImageProcessingState? = null
    private var isRBVChecked = false
    private var isODChecked = false
    private var isDRChecked = false

    // ------------------- User Settings -------------------
    private var currentImageSettings = UserSettings.imageSettings.copy()
    private var uiSettings = UserSettings.uiSettings.copy()

    // ------------------- Camera Fragment -------------------
    val cameraState = MutableLiveData<CameraState>()
    val switchToImageProcessingFragment = MutableLiveData(false)

    //Fundus Classification
    private var frameCount = 0
    private val framesToSkip = 20

    // UI State handles

    fun requestImageProcessingSwitch() {
        switchToImageProcessingFragment.value = true
    }

    fun resetSwitchFlag() {
        switchToImageProcessingFragment.value = false
    }


    // ------------------- Load & preprocess -------------------
    fun loadPreprocessOriginal(uri: Uri) {
        imageLoadJob = viewModelScope.launch {
            heavyTaskMutex.withLock {
                // Build state and run updates (this will trigger all processing)
                val newState = buildFreshState(uri)
                if (currentState==null) {
                    //TODO() do lots of handles here.
                    currentState = newState
                    canonicalImage?.release()
                    canonicalImage = null
                }

                updateState(newState, forceFullPipeline = true)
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
    fun runProcess() {
        imageProcessingJob = viewModelScope.launch {
            heavyTaskMutex.withLock {

                try {
                    // TODO(Handle the below throw edge case)
                    val state = currentState ?: throw IllegalStateException("No Images were loaded.")

                    // Old vs new checkbox states
                    val oldSelections = listOf(
                        state.retinalBloodVessel.selected,
                        state.opticDisc.selected,
                        state.diabeticRetinopathy.selected
                    )
                    val newSelections = listOf(isRBVChecked, isODChecked, isDRChecked)

                    // Whether the overall set of selections changed
                    val selectionChanged = oldSelections != newSelections

                    val newState = state.copy(
                        retinalBloodVessel = ModuleState(
                            selected = isRBVChecked,
                            settingsVersion = if (state.retinalBloodVessel.selected != isRBVChecked ||
                                selectionChanged) {
                                state.retinalBloodVessel.settingsVersion + 1
                            } else state.retinalBloodVessel.settingsVersion
                        ),
                        opticDisc = ModuleState(
                            selected = isODChecked,
                            settingsVersion = if (state.opticDisc.selected != isODChecked ||
                                selectionChanged) {
                                state.opticDisc.settingsVersion + 1
                            } else state.opticDisc.settingsVersion
                        ),
                        diabeticRetinopathy = ModuleState(
                            selected = isDRChecked,
                            settingsVersion = if (state.diabeticRetinopathy.selected != isDRChecked||
                                selectionChanged) {
                                state.diabeticRetinopathy.settingsVersion + 1
                            } else state.diabeticRetinopathy.settingsVersion
                        ),
                        overLayState = OverLayState(
                            currentOverlayableMaskPaths = linkedMapOf()
                        )
                    )

                    updateState(newState)
                }
                catch (e: Exception) {
                    Log.e(TAG, "runProcess: ", e)
                }
            }
        }
    }

    // ------------------- State-driven update -------------------
    fun resetProgressAndStartTask(task: Runnable) {
        viewModelScope.launch {
            _showProgressEvent.send(task)
        }
    }
    private suspend fun updateState( //State Machine
        newState: ImageProcessingState,
        forceFullPipeline: Boolean = false
    ) = withContext(Dispatchers.Default){
        val issues = mutableListOf<String>()
        try {
            val previousState = currentState ?: throw IllegalStateException("No Images were loaded.")
            var updatingState = newState


            Log.i(TAG, "updateState: previousState $previousState")
            Log.i(TAG, "updateState: newState $newState")
            Log.i(TAG, "updateState: updatingState $updatingState")

            var hasImageLoadedOrChanged = false

            // ------------------- Load Image-level changes -------------------
            if (forceFullPipeline || canonicalImage == null ||
                previousState.regionOfInterest != updatingState.regionOfInterest ||
                previousState.imageResizeState != updatingState.imageResizeState) {

                updateProgressStatus(
                    "Loading image...",
                    "Reading file",
                    stepProcess,
                    totalProcesses
                )

                val fileName = repositoryFile.getFileName(updatingState.imageContentURI)

                val originalImage = repositoryFile.loadImageFromStorage(
                    updatingState.imageContentURI
                ) ?: run {
                    currentState = null
                    throw IllegalStateException("Failed to load image from storage")
                }

                _originalImageLiveData.postValue(
                    ImageData(originalImage, fileName)
                )
                val canonicalMat = FundusProcessingAndroid.bitmapToMat(originalImage)

                hasImageLoadedOrChanged = true
                // canonicalImage is just a reference. it will not be copied at any point -
                // to save memory
                canonicalImage = CanonicalImage(canonicalMat, fileName)

                updateProgressStatus(
                    "Loading image...",
                    "Reading done",
                    stepProcess,
                    totalProcesses
                )
            }

            var isFundus = false

            if (previousState.fundusClassification != updatingState.fundusClassification) {

                updateProgressStatus(
                    "Loading image...",
                    "Trying to detect if image fundus",
                    stepProcess,
                    totalProcesses
                )

                canonicalImage?.let { image ->
                    val classificationResult =
                        FundusClassificationRepository.getFundusClassPrediction(
                        image.toByteBufferUInt8(
                            UserSettings.FUNDUS_CLASSIFIER_IMAGE_SIZE,
                            UserSettings.FUNDUS_CLASSIFIER_IMAGE_SIZE
                        )
                    )
                    isFundus = classificationResult == ClassificationState.Fundus ||
                        classificationResult == ClassificationState.Uncertain

                    Log.i(TAG, "loadAndPreprocessChosenImage: isFundus: $classificationResult")
                } ?: run {
                    // Fundus classification is off, ROI should be disabled
                    if (UserSettings.imageSettings.identifyROI) {
                        UserSettings.imageSettings.setIdentifyROISafe(false)
                    }
                    isFundus = false
                }
                updateProgressStatus(
                    "Loading image...",
                    "Image is " + if (isFundus) "Fundus" else "not a Fundus",
                    stepProcess,
                    totalProcesses
                )
            }

            if  (updatingState.regionOfInterest.selected && isFundus &&
                (updatingState.regionOfInterest.settingsVersion
                != previousState.regionOfInterest.settingsVersion))  {
                updateProgressStatus(
                    "Loading image...",
                    "Fundus image detected, extracting retinal area",
                    stepProcess,
                    totalProcesses
                )

                canonicalImage?.identifyAndCropROI(
                    0.5 // default version was 1.0, androidPythonHandler v is 0.5

                ) ?: throw IllegalStateException("Failed to crop roi. Image not loaded.")
                hasImageLoadedOrChanged = true
                updateProgressStatus(
                    "Loading image...",
                    "Done ROI extraction.",
                    stepProcess,
                    totalProcesses
                )
            }

            if  (updatingState.imageResizeState.selected &&
                updatingState.imageResizeState.settingsVersion
                != previousState.imageResizeState.settingsVersion) {
                updateProgressStatus(
                    "Loading image...",
                    "Resizing",
                    stepProcess,
                    totalProcesses
                )
                canonicalImage?.resizeCanonicalMat(
                    UserSettings.MAX_ORIGINAL_IMAGE_SIZE,
                    UserSettings.imageSettings.resizeFactor
                ) ?: throw IllegalStateException("Failed to resize. Image not loaded.")

                hasImageLoadedOrChanged = true
                updateProgressStatus(
                    "Loading image...",
                    "Resized",
                    stepProcess,
                    totalProcesses
                )
            }

            if (forceFullPipeline || hasImageLoadedOrChanged) { //cache original processed

                updateProgressStatus(
                    "Loading image...",
                    "Caching",
                    stepProcess,
                    totalProcesses
                )

                val originalImagePath = UserSettings.imageDirs?.originalImagePath
                    ?: throw IllegalStateException(
                        "Failed to cache. Unable to create a sub directory in app's storage."
                    )
                val canonicalImageCurrent = canonicalImage
                    ?: throw IllegalStateException("Failed to cache. Image not loaded.")

                canonicalImageCurrent.saveToCache(
                    originalImagePath
                )

                //TODO() temporary
                val isSetSuccess = PythonRepository.setFundus(originalImagePath)

                if (!isSetSuccess) {
                    throw IllegalStateException(
                        "Unable to initializing image in Android-Python Handler."
                    )
                }

                _originalImageLiveData.postValue(
                    ImageData(
                        canonicalImageCurrent.toBitmap(),
                        canonicalImageCurrent.fileName
                    )
                )
                updateProgressStatus(
                    "Loading image...",
                    "Cached",
                    stepProcess,
                    totalProcesses
                )
            }

            val newOverlayPaths = LinkedHashMap(
                updatingState.overLayState.currentOverlayableMaskPaths
            )
            val rbvKey = "bloodVesselMask"
            if (updatingState.retinalBloodVessel.selected &&
                (updatingState.retinalBloodVessel.settingsVersion
                != previousState.retinalBloodVessel.settingsVersion)) {


                val result = updatingState.allProcessedMaskPaths[rbvKey]?.let { processedPath->
                   null to processedPath
                } ?: run {
                    rbvSegmentation(1,1)
                }

                result.first?.let { error->
                    issues.add(error)
                }
                result.second?.let { path ->
                    newOverlayPaths[rbvKey] = path
                }

            }
            else {
                newOverlayPaths.remove(rbvKey)
            }

            val odKeys = listOf("opticCircleMask", "opticCenterMask")

            if (updatingState.opticDisc.selected &&
                (updatingState.opticDisc.settingsVersion
                != previousState.opticDisc.settingsVersion)) {

                val allODProcessedPreviously = odKeys.all {
                    !updatingState.allProcessedMaskPaths[it].isNullOrEmpty()
                }

                if (allODProcessedPreviously) {
                    odKeys.forEach { key ->
                        if (newOverlayPaths[key].isNullOrEmpty()) {
                            newOverlayPaths[key] = updatingState.allProcessedMaskPaths[key]!!
                        }
                    }
                }
                else {

                    val result = odLocalization(1, 1)

                    result.first?.let { error->
                        issues.add(error)
                    }
                    result.second?.let { path ->
                        newOverlayPaths.putAll(path)
                    }
                }
            }
            else {
                odKeys.forEach { key ->
                    newOverlayPaths.remove(key)
                }
            }
            val lesionKeys = (0..4).map { "lesion_output_$it" }

            if (updatingState.diabeticRetinopathy.selected &&
                (updatingState.diabeticRetinopathy.settingsVersion
                != previousState.diabeticRetinopathy.settingsVersion)) {

                val lesionsNotProcessedForCurrentImage = lesionKeys.all {
                    !updatingState.allProcessedMaskPaths[it].isNullOrEmpty()
                }

                if (lesionsNotProcessedForCurrentImage) {
                    lesionKeys.forEach { key ->
                        if (newOverlayPaths[key].isNullOrEmpty()) {
                            newOverlayPaths[key] = updatingState.allProcessedMaskPaths[key]!!
                        }
                    }
                }
                else {
                    val result = lesionDetection(1,1)

                    result.first?.let { error->
                        issues.add(error)
                    }
                    result.second?.let { path ->
                        newOverlayPaths.putAll(path)
                    }
                }
            }
            else {

                lesionKeys.forEach { key ->
                    newOverlayPaths.remove(key)
                }
            }
            val allProcessedSoFar = LinkedHashMap(updatingState.allProcessedMaskPaths)
            allProcessedSoFar.putAll(newOverlayPaths)
            updatingState = updatingState.copy(
                allProcessedMaskPaths = allProcessedSoFar,
                overLayState = updatingState.overLayState.copy(
                    currentOverlayableMaskPaths = newOverlayPaths
                )
            )

            Log.i(TAG, "updatingState: ${updatingState.overLayState.currentOverlayableMaskPaths}")
            Log.i(TAG, "previousState: ${previousState.overLayState.currentOverlayableMaskPaths}")

            if (
                updatingState.overLayState.currentOverlayableMaskPaths.isNotEmpty() && (
                        previousState.overLayState.currentOverlayableMaskPaths !=
                                updatingState.overLayState.currentOverlayableMaskPaths ||
                                previousState.overLayState.maskColorVersion !=
                                updatingState.overLayState.maskColorVersion
                        )
                ) {

                updateProgressStatus(
                    "Overlaying features",
                    "",
                    stepProcess,
                    totalProcesses
                )

                val overlayPath = overLayMasks(
                    updatingState.overLayState.currentOverlayableMaskPaths
                )
                overlayPath?.let {

                    updateProgressStatus(
                        "Overlaying features",
                        "",
                        stepProcess,
                        totalProcesses
                    )

                    val overlayBitmap = repositoryFile.loadImageFromStorage(it)

                    overlayBitmap?.let { bitmap ->
                        withContext(Dispatchers.Main) {
                            _processedImageLiveData.value = bitmap
                            updateProgressStatus(
                                "Process completed.",
                                "",
                                stepProcess,
                                totalProcesses
                            )
                        }
                    } ?: run{
                        Log.i(TAG, "updateState: overlayBitmap not found")
                    }
                }
            }


            /*if (
                updatingState.retinalBloodVessel.wasProcessedForThisImage ||
                updatingState.opticDisc.wasProcessedForThisImage ||
                updatingState.diabeticRetinopathy.wasProcessedForThisImage
                ) {
                // Overlay again if any module ran
                //allProcessedMaskPathsSoFar.putAll(currentProcessedMaskPaths)

            }*/
            currentState = updatingState
        }
        catch (e: Exception){
            Log.e(TAG, "updateState: ", e)
        }
    }

    // ------------------- Build fresh state -------------------
    private fun buildFreshState(uri: Uri): ImageProcessingState {

        //TODO() unselect UI checkboxes or disable .
        return ImageProcessingState(
            imageContentURI = uri, //tracks loadable image's actual path/uri

            fundusClassification = LoadingState(selected = currentImageSettings.doFundusClassification),

            regionOfInterest = LoadingState(selected = currentImageSettings.identifyROI),
            imageResizeState = LoadingState(selected = currentImageSettings.resizeFactor != 1.0),

            retinalBloodVessel = ModuleState(selected = false),
            opticDisc = ModuleState(selected = false),
            diabeticRetinopathy = ModuleState(selected = false),

            overLayState = OverLayState()
        )
    }

    // ------------------- Module implementations -------------------
    private suspend fun rbvSegmentation(stepProcess: Int, totalProcesses: Int): Pair <String?, String?> {
        return try {
            stepProcess+++ //TODO()
            updateProgressStatus(
                "Extracting Retinal Blood Vessels...",
                "",
                stepProcess,
                totalProcesses
            )

            val rbvFolder = UserSettings.imageDirs?.rbvMaskFolderPath
                ?: throw IllegalStateException("No mask destination provided for RBV mask.")

            val rbvAbsPath = repositoryPython.applyRBV(
                rbvFolder
            ) ?: throw IllegalStateException("RBV failed to generate")
            stepProcess+++
            updateProgressStatus(
                "Extracting Retinal Blood Vessels...",
                "",
                stepProcess,
                totalProcesses
            )

            //currentProcessedMaskPaths["bloodVesselMask"] = rbvAbsPath
            null to rbvAbsPath
        } catch (e: Exception) {
            (e.message ?: "Unknown Error") to null
        }
    }

    private suspend fun odLocalization(
        stepProcess: Int,
        totalProcesses: Int
    ): Pair<String?, LinkedHashMap <String, String>?> {
        return try {

            stepProcess+++ //TODO()
                    updateProgressStatus(
                        "Extracting Optic Disc Circle and Center...",
                        "",
                        stepProcess,
                        totalProcesses
                    )

            val odFolder = UserSettings.imageDirs?.odMaskFolderPath
                ?: throw IllegalStateException("No mask destination provided for OD masks.")

            val odAbsPaths = repositoryPython.applyODLoc(
                odFolder
            ) ?: throw IllegalStateException("OD failed")

            //currentProcessedMaskPaths.putAll(odAbsPaths)
            stepProcess+++ //TODO()
                    updateProgressStatus(
                        "Extracting Optic Disc Circle and Center...",
                        "",
                        stepProcess,
                        totalProcesses
                    )

            null to odAbsPaths
        } catch (e: Exception) {
            (e.message ?: "Unknown Error") to null
        }
    }

    private suspend fun lesionDetection(
        helloWorld: Int,
        totalProcesses: Int
    ): Pair <String?, LinkedHashMap<String, String>?> {
        return try {

            updateProgressStatus(
                "Extracting Diabetic Retinopathy Lesions...",
                "Pre-processing",
                stepProcess,
                totalProcesses
            )

            val preprocessedInput = repositoryPython.preProcessForPrediction()
                ?: throw IllegalStateException("Lesion preprocessing failed")

            updateProgressStatus(
                "Extracting Diabetic Retinopathy Lesions...",
                "Model running",
                stepProcess,
                totalProcesses
            )

            val output = res50UNetRepository.inference(preprocessedInput)
                ?: throw IllegalStateException("Lesion inference failed")

            val lesionSavedPaths = repositoryPython.postProcessPrediction(
                output, UserSettings.imageDirs!!.lesionMaskFolderPath
            ) ?: throw IllegalStateException("Lesion save failed")

            updateProgressStatus(
                "Extracting Diabetic Retinopathy Lesions...",
                "Completed",
                stepProcess,
                totalProcesses
            )
            null to lesionSavedPaths
        } catch (e: Exception) {
            (e.message ?: "Unknown Error") to null
        }
    }

    private suspend fun overLayMasks(maskPaths : LinkedHashMap<String, String>): String? {
        return try {


            val overlayAbsPath = UserSettings.imageDirs?.overlayMaskSavePath
                ?: throw IllegalStateException("Overlay folder doesn't exists")

            repositoryPython.generateOverlayForDash(
                maskPaths.values.toTypedArray(),
                overlayAbsPath
            )

        } catch (e: Exception) {
            Log.e(TAG, "overLayMasks: ",e)
            null
        }
    }

    // ------------------- Classification -------------------
    fun resetFrameCounter() {
        frameCount = 0
    }
    suspend fun classifySingleFundusImage(path: String): ClassificationState
    = withContext(FundusClassificationRepository.fundusClassificationExecutorDispatcher) {
        try {
            val loadedMat = Imgcodecs.imread(path)
            if (loadedMat.empty()) throw IllegalStateException("OpenCV failed to load image")
            val rgbMat = Mat()
            Imgproc.cvtColor(loadedMat, rgbMat, Imgproc.COLOR_BGR2RGB)
            val resizedMat = Mat()
            Imgproc.resize(rgbMat, resizedMat, Size(256.0, 256.0))
            val pixelBytes = ByteArray(resizedMat.total().toInt() * resizedMat.elemSize().toInt())
            resizedMat.get(0, 0, pixelBytes)
            val inputBuffer = ByteBuffer.allocateDirect(pixelBytes.size)
            inputBuffer.put(pixelBytes)
            inputBuffer.rewind()
            val classificationResult = FundusClassificationRepository.getFundusClassPrediction(inputBuffer)
            loadedMat.release()
            rgbMat.release()
            resizedMat.release()
            classificationResult
        } catch (_: Exception) {
            ClassificationState.NotDetected
        }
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

    private fun updateProgressStatus(
        mainProcessText: String,
        subProcessText: String,
        currentProcess: Int,
        totalProcess: Int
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
}
data class ImageData(
    val imageBitmap: Bitmap,
    val fileName: String?
)
class DashViewModelStateFactory(
    private val repositoryFile: FileHandlingRepository,
    private val repositoryPython: PythonRepository,
    private val res50UNetRepository: Res50UNetRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DashViewModelV2::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return DashViewModelV2(
                repositoryFile,
                repositoryPython,
                res50UNetRepository
                ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}