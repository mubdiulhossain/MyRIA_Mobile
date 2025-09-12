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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class DashViewModelV2(
    private val repositoryFile: FileHandlingRepository,
    private val repositoryPython: PythonRepository,
    private val res50UNetRepository: Res50UNetRepository
) : ViewModel() {

    private val TAG = "DashViewModel"

    private val _originalImageLiveData = MutableLiveData<ImageData?>()
    val originalImageLiveData: LiveData<ImageData?> get() = _originalImageLiveData

    private val _processedImageLiveData = MutableLiveData<Bitmap?>()
    val processedImageLiveData: LiveData<Bitmap?> get() = _processedImageLiveData

    private val _processingState = MutableLiveData<ProcessingState>()
    val processingState: LiveData<ProcessingState> get() = _processingState

    private val _showProgressEvent = Channel<Runnable>(Channel.BUFFERED)
    val showProgressEvent: LiveData<Runnable> = _showProgressEvent.receiveAsFlow().asLiveData()


    // ------------------- current Image trace -------------------
    var canonicalImage : CanonicalImage? = null
    var originalImagePath: String? = null

    // ------------------- threading managers-------------------
    private var imageLoadJob: Job? = null
    private var imageProcessingJob: Job? = null
    private val heavyTaskMutex = Mutex() // for stopping load and process coroutine together

    private val _isLoadRunning = MutableLiveData(false)
    val isLoadRunning: LiveData<Boolean> = _isLoadRunning

    private val _isProcessRunning = MutableLiveData(false)
    val isProcessRunning: LiveData<Boolean> = _isProcessRunning


    // ------------------- Module & state tracking -------------------
    private var currentState: ImageProcessingState? = null
    private var isRBVChecked = false
    private var isODChecked = false
    private var isDRChecked = false

    // ------------------- User Settings -------------------
    private var currentImageSettings = UserSettings.imageSettings.copy()
    private var uiSettings = UserSettings.uiSettings.copy()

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
    // ------------------- State-driven update -------------------

    //when a fresh image loads
    fun loadPreprocessOriginal(uri: Uri) {

        if (_isLoadRunning.value == true || isProcessRunning.value == true) return

        imageLoadJob = viewModelScope.launch {
            heavyTaskMutex.withLock {
                _isLoadRunning.postValue(true)
                try {
                    // Build state and run updates (this will trigger all processing)
                    val newState = buildFreshState(uri)

                    currentState = newState
                    canonicalImage?.release()
                    canonicalImage = null

                    val forceFullPipeline = true

                    val freshStateWithVersions = if (forceFullPipeline) {
                        newState.copy(
                            fundusClassification = newState.fundusClassification.copy(
                                settingsVersion = newState.fundusClassification.settingsVersion + 1
                            ),
                            regionOfInterest = newState.regionOfInterest.copy(
                                settingsVersion = newState.regionOfInterest.settingsVersion + 1
                            ),
                            imageResizeState = newState.imageResizeState.copy(
                                settingsVersion = newState.imageResizeState.settingsVersion + 1
                            )
                        )
                    } else newState

                    updateState(freshStateWithVersions)
                }
                finally {
                    _isLoadRunning.postValue(false)
                }
            }
        }
    }

    // when loaded image needs to be processed
    fun runProcess() {
        if (_isLoadRunning.value == true || isProcessRunning.value == true) return
        imageProcessingJob = viewModelScope.launch {
            heavyTaskMutex.withLock {
                try {
                    _isProcessRunning.postValue(true)

                    val previousState = currentState ?: throw IllegalStateException("No Images were loaded.")

                    // Old vs new checkbox states
                    val oldSelections = listOf(
                        previousState.retinalBloodVessel.selected,
                        previousState.opticDisc.selected,
                        previousState.diabeticRetinopathy.selected
                    )
                    val newSelections = listOf(isRBVChecked, isODChecked, isDRChecked)

                    // Whether the overall set of selections changed
                    val selectionChanged = oldSelections != newSelections

                    val newState = previousState.copy(
                        retinalBloodVessel = ModuleState(
                            selected = isRBVChecked,
                            settingsVersion = if (previousState.retinalBloodVessel.selected != isRBVChecked ||
                                selectionChanged) {
                                previousState.retinalBloodVessel.settingsVersion + 1
                            } else previousState.retinalBloodVessel.settingsVersion
                        ),
                        opticDisc = ModuleState(
                            selected = isODChecked,
                            settingsVersion = if (previousState.opticDisc.selected != isODChecked ||
                                selectionChanged) {
                                previousState.opticDisc.settingsVersion + 1
                            } else previousState.opticDisc.settingsVersion
                        ),
                        diabeticRetinopathy = ModuleState(
                            selected = isDRChecked,
                            settingsVersion = if (previousState.diabeticRetinopathy.selected != isDRChecked||
                                selectionChanged) {
                                previousState.diabeticRetinopathy.settingsVersion + 1
                            } else previousState.diabeticRetinopathy.settingsVersion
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
                finally {
                    _isProcessRunning.postValue(false)
                }
            }
        }
    }

    private suspend fun updateState( //State Machine
        newState: ImageProcessingState
    ) = withContext(Dispatchers.Default){

        val issues = mutableListOf<String>()

        try {
            val previousState = currentState ?:
            throw IllegalStateException("No Images were loaded.")

            val willLoadImage = canonicalImage == null ||
                    previousState.regionOfInterest != newState.regionOfInterest ||
                    previousState.imageResizeState != newState.imageResizeState

            var processReturns = ProcessReturns(
                stepProcess = 0,
                previousState = previousState,
                updatingState = newState,
                totalProcesses = newState.calculateTotalSteps(willLoadImage),
                issues = issues
            )

            Log.i(TAG, "updateState: previousState ${processReturns.previousState}")
            Log.i(TAG, "updateState: updatingState ${processReturns.updatingState}")

            var hasImageLoadedOrChanged: Boolean
            // ------------------- Load Image-level changes -------------------
            val resultLoad = loadImageSubModule(
                willLoadImage,
                processReturns
            )
            processReturns = resultLoad.first
            hasImageLoadedOrChanged = resultLoad.second
            // ------------------- Classify Fundus Submodule -------------------

            val resultClassify = classifyFundusSubModule(processReturns)

            processReturns = resultClassify.first
            val isFundus = resultClassify.second

            // ------------------- ROI Sub Module -------------------
            val resultROI = roiSubModule(
                isFundus,
                processReturns
            )
            processReturns = resultROI.first

            if (resultROI.second) {
                hasImageLoadedOrChanged = true
            }
            // ------------------- Resize Sub Module -------------------
            val resultResize = resizeSubModule(
                processReturns
            )

            processReturns = resultResize.first

            if (resultResize.second) {
                hasImageLoadedOrChanged = true
            }

            // ------------------- Cache Image Sub Module -------------------

            processReturns = cacheLoadedImageSubModule(
                hasImageLoadedOrChanged,
                processReturns
            )

            // ----------------------  Process ---------------------------

            var newOverlayPaths = LinkedHashMap(
                processReturns.updatingState.overLayState.currentOverlayableMaskPaths
            )

            // ---------------------- RBV Process ---------------------------

            val resultRBV = rbvSegmentationProcess(processReturns, newOverlayPaths)

            processReturns = resultRBV.first
            newOverlayPaths = resultRBV.second

            // ---------------------- OD Process ---------------------------

            val resultOD = odLocalizationProcess(processReturns, newOverlayPaths)

            processReturns = resultOD.first
            newOverlayPaths = resultOD.second

            // ---------------------- Lesion Process ---------------------------

            val resultLesion = lesionDetectionProcess(processReturns, newOverlayPaths)

            processReturns = resultLesion.first
            newOverlayPaths = resultLesion.second

            // --------------- Updating what was processed so far ---------------


            val allProcessedSoFar = LinkedHashMap(processReturns.updatingState.allProcessedMaskPaths)
            allProcessedSoFar.putAll(newOverlayPaths)

            processReturns.updatingState = processReturns.updatingState.copy(
                allProcessedMaskPaths = allProcessedSoFar,
                overLayState = processReturns.updatingState.overLayState.copy(
                    currentOverlayableMaskPaths = newOverlayPaths
                )
            )

            // ---------------------- Overlay ---------------------------

            val processIssues = overLayMaskProcess(processReturns)

            issues.addAll(processIssues)

            if (issues.isEmpty()) {
                withContext(Dispatchers.Main) {
                    _processingState.value = ProcessingState.CompletedProgress(
                        "Task Completed!"
                    )
                }
            }
            else {
                withContext(Dispatchers.Main) {
                    _processingState.value = ProcessingState.Issues(processReturns.issues)
                }
            }
            currentState = processReturns.updatingState
        }
        catch (e: Exception){
            issues.add(e.message ?: "Unknown Error")
            withContext(Dispatchers.Main) {
                _processingState.value = ProcessingState.Issues(issues)
            }
        }
    }

    // ------------------- Module implementations -------------------

    private suspend fun loadImageSubModule(
        willLoadImage : Boolean,
        subModuleReturns: ProcessReturns,
    ) : Pair<ProcessReturns, Boolean> {

        if (!willLoadImage) return subModuleReturns to false

        canonicalImage?.release()
        subModuleReturns.stepProcess++
        updateProgressStatus(
            "Loading image...",
            "Reading file",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )

        val fileName = repositoryFile.getFileName(
            subModuleReturns.updatingState.imageContentURI
        )

        val originalImage = repositoryFile.loadImageFromStorage(
            subModuleReturns.updatingState.imageContentURI
        ) ?: run {
            currentState = null
            throw IllegalStateException("Failed to load image from storage")
        }

        /*_originalImageLiveData.postValue(
            ImageData(originalImage, fileName)
        )*/
        val canonicalMat = FundusProcessingAndroid.bitmapToMat(originalImage)

        // canonicalImage is just a reference. it will not be copied at any point -
        // to save memory
        canonicalImage = CanonicalImage(canonicalMat, fileName)

        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Reading done",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )

        return subModuleReturns to true
    }

    private suspend fun classifyFundusSubModule(
        subModuleReturns: ProcessReturns
    ) : Pair<ProcessReturns, Boolean> {
        var isFundus = false

        val doSubModule =
            subModuleReturns.previousState.fundusClassification.selected &&
            subModuleReturns.previousState.fundusClassification.settingsVersion !=
                subModuleReturns.updatingState.fundusClassification.settingsVersion

        if (!doSubModule) return subModuleReturns to false

        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Trying to detect if image is fundus",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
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
            /*// Fundus classification is off, ROI should be disabled
            if (UserSettings.imageSettings.identifyROI) {
                UserSettings.imageSettings.setIdentifyROISafe(false)
            }*/
            isFundus = false
        }
        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Image is " + if (isFundus) "Fundus" else "not a Fundus",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )
        return subModuleReturns to isFundus
    }

    private suspend fun roiSubModule(
        isFundus : Boolean,
        subModuleReturns: ProcessReturns
    ) : Pair<ProcessReturns, Boolean>{

        val doSubModule = subModuleReturns.updatingState.regionOfInterest.selected && isFundus &&
                (subModuleReturns.updatingState.regionOfInterest.settingsVersion !=
                 subModuleReturns.previousState.regionOfInterest.settingsVersion)

        if (!doSubModule) return subModuleReturns to false

        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Fundus image detected, extracting retinal area",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )

        canonicalImage?.identifyAndCropROI(
            0.5 // default version was 1.0, androidPythonHandler v is 0.5
        ) ?: throw IllegalStateException("Failed to crop roi. Image not loaded.")

        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Done ROI extraction.",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )
        return subModuleReturns to true
    }

    private suspend fun resizeSubModule(
        subModuleReturns: ProcessReturns
    ) : Pair<ProcessReturns, Boolean> {

        val doSubModule = subModuleReturns.updatingState.imageResizeState.selected &&
                subModuleReturns.updatingState.imageResizeState.settingsVersion !=
                subModuleReturns.previousState.imageResizeState.settingsVersion

        if  (!doSubModule) return subModuleReturns to false

        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Resizing",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )
        Log.i(TAG, "resizeSubModule: ${UserSettings.imageSettings.resizeFactor}")
        canonicalImage?.resizeCanonicalMat(
            UserSettings.MAX_ORIGINAL_IMAGE_SIZE,
            UserSettings.imageSettings.resizeFactor
        ) ?: throw IllegalStateException("Failed to resize. Image not loaded.")


        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Resized",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )
        return subModuleReturns to true
    }

    private suspend fun cacheLoadedImageSubModule(
        hasImageLoadedOrChanged : Boolean,
        subModuleReturns : ProcessReturns
    ) : ProcessReturns{

        if (!hasImageLoadedOrChanged) return subModuleReturns

        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Caching",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )

        val originalImagePath = UserSettings.imageDirs?.originalImagePath
            ?: throw IllegalStateException(
                "Failed to cache. Unable to create a sub directory in app's storage."
            )

        canonicalImage?.let{

            it.saveToCache(
                originalImagePath
            )

            if (!PythonRepository.setFundus(originalImagePath)) throw IllegalStateException(
                "Unable to initializing image in Android-Python Handler."
            )

            _originalImageLiveData.postValue(
                ImageData(
                    it.toBitmap(),
                    it.fileName
                )
            )
        } ?: throw IllegalStateException("Failed to cache. Image not loaded.")

        subModuleReturns.stepProcess++
        updateProgressStatus(
            "",
            "Cached",
            subModuleReturns.stepProcess,
            subModuleReturns.totalProcesses
        )
        return subModuleReturns
    }

    private suspend fun rbvSegmentationProcess(
        processReturns : ProcessReturns,
        newOverlayPaths : LinkedHashMap<String, String>
    ): Pair <ProcessReturns,  LinkedHashMap<String, String>> {
        val rbvKey = "bloodVesselMask"
        try {

            val stateEnabled = (processReturns.updatingState.retinalBloodVessel.selected &&
                    (processReturns.updatingState.retinalBloodVessel.settingsVersion !=
                    processReturns.previousState.retinalBloodVessel.settingsVersion))

            if (!stateEnabled) {
                newOverlayPaths.remove(rbvKey)
                return processReturns to newOverlayPaths
            }

            processReturns.stepProcess++
            updateProgressStatus(
                "Extracting Retinal Blood Vessels...",
                "RBV",
                processReturns.stepProcess,
                processReturns.totalProcesses
            )
            val rbvFolder = UserSettings.imageDirs?.rbvMaskFolderPath
                ?: throw IllegalStateException("No mask destination provided for RBV mask.")
            Log.i(TAG, "rbvSegmentationProcess: worked")
            processReturns.previousState.allProcessedMaskPaths[rbvKey]?.let { prevProcessedPath ->
                newOverlayPaths[rbvKey] = prevProcessedPath
            } ?: run {
                repositoryPython.applyRBV(
                    rbvFolder
                )
            }?.let { freshProcessedPath ->
                newOverlayPaths[rbvKey] = freshProcessedPath
            }
            ?: throw IllegalStateException("RBV failed to generate")

            updateProgressStatus(
                "",
                "RBV Extracted",
                processReturns.stepProcess,
                processReturns.totalProcesses
            )
            processReturns.stepProcess += processReturns.updatingState.uiStatesCountsDefaults.retinalBloodVessel
        }
        catch (e : Exception) {
            processReturns.issues.add(e.message?:"Unknown Error")
        }
        return processReturns to newOverlayPaths
    }

    private suspend fun odLocalizationProcess(
        processReturns : ProcessReturns,
        newOverlayPaths : LinkedHashMap<String, String>
    ): Pair<ProcessReturns, LinkedHashMap <String, String>> {

        val odKeys = listOf("opticCircleMask", "opticCenterMask")

        try {

            val stateEnabled = (processReturns.updatingState.opticDisc.selected &&
                    (processReturns.updatingState.opticDisc.settingsVersion !=
                     processReturns.previousState.opticDisc.settingsVersion))

            if (!stateEnabled) {
                odKeys.forEach { key ->
                    newOverlayPaths.remove(key)
                }
                return processReturns to newOverlayPaths
            }

            processReturns.stepProcess++
            updateProgressStatus(
                "Extracting Optic Disc Circle and Center...",
                "",
                processReturns.stepProcess,
                processReturns.totalProcesses
            )

            val allODProcessedPreviously = odKeys.all { key ->
                processReturns.previousState.allProcessedMaskPaths[key]?.let { value ->
                    newOverlayPaths[key] = value
                    true
                } ?: false
            }

            if (!allODProcessedPreviously) {
                val odFolder = UserSettings.imageDirs?.odMaskFolderPath
                    ?: throw IllegalStateException("No mask destination provided for OD masks.")

                repositoryPython.applyODLoc(
                    odFolder
                )?.let { odAbsPaths->
                    newOverlayPaths.putAll(odAbsPaths)
                } ?: throw IllegalStateException("OD failed")
            }

            processReturns.stepProcess++
            updateProgressStatus(
                "Extracting Optic Disc Circle and Center...",
                "",
                processReturns.stepProcess,
                processReturns.totalProcesses
            )
            processReturns.stepProcess += processReturns.updatingState.uiStatesCountsDefaults.opticDisc
        }
        catch (e : Exception) {
            processReturns.issues.add(e.message?:"Unknown Error")
        }
        return processReturns to newOverlayPaths
    }

    private suspend fun lesionDetectionProcess(
        processReturns : ProcessReturns,
        newOverlayPaths : LinkedHashMap<String, String>
    ): Pair <ProcessReturns, LinkedHashMap<String, String>> {

        val lesionKeys = (0..4).map { "lesion_output_$it" }

        try {
            val stateEnabled = (processReturns.updatingState.diabeticRetinopathy.selected &&
                    (processReturns.updatingState.diabeticRetinopathy.settingsVersion !=
                     processReturns.previousState.diabeticRetinopathy.settingsVersion))

            if (!stateEnabled) {
                lesionKeys.forEach { key ->
                    newOverlayPaths.remove(key)
                }
                return processReturns to newOverlayPaths
            }

            val allLesionProcessedPreviously = lesionKeys.all { key ->
                processReturns.previousState.allProcessedMaskPaths[key]?.let { value ->
                    newOverlayPaths[key] = value
                    true
                } ?: false
            }

            if (!allLesionProcessedPreviously) {

                processReturns.stepProcess++
                updateProgressStatus(
                    "Extracting Diabetic Retinopathy Lesions...",
                    "Pre-processing",
                    processReturns.stepProcess,
                    processReturns.totalProcesses
                )

                val preprocessedInput = repositoryPython.preProcessForPrediction()
                    ?: throw IllegalStateException("Lesion preprocessing failed")
                processReturns.stepProcess++
                updateProgressStatus(
                    "",
                    "Model running",
                    processReturns.stepProcess,
                    processReturns.totalProcesses
                )
                res50UNetRepository.inference(preprocessedInput)?.let { output ->
                    repositoryPython.postProcessPrediction(
                        output, UserSettings.imageDirs!!.lesionMaskFolderPath
                    )?.let { lesionSavedPaths->
                        newOverlayPaths.putAll(lesionSavedPaths)
                    } ?: throw IllegalStateException("Lesion save failed")
                } ?: throw IllegalStateException("Lesion inference failed")

                processReturns.stepProcess++
                updateProgressStatus(
                    "",
                    "Completed",
                    processReturns.stepProcess,
                    processReturns.totalProcesses
                )
            }

            processReturns.stepProcess += processReturns.updatingState.uiStatesCountsDefaults.diabeticRetinopathy
        }
        catch (e:Exception) {
            processReturns.issues.add(e.message?:"Unknown Error")
        }
        return processReturns to newOverlayPaths
    }

    private suspend fun overLayMaskProcess(
        processReturns : ProcessReturns
    ): MutableList<String> {

        val stateEnabled = (
                processReturns.updatingState.overLayState.currentOverlayableMaskPaths.isNotEmpty() &&
                processReturns.previousState.overLayState.currentOverlayableMaskPaths !=
                processReturns.updatingState.overLayState.currentOverlayableMaskPaths ||
                processReturns.previousState.overLayState.maskColorVersion !=
                processReturns.updatingState.overLayState.maskColorVersion
        )
        Log.i(TAG, "overLayMaskProcess: $stateEnabled")
        if (!stateEnabled){
            return processReturns.issues
        }
        try {
            processReturns.stepProcess++
            updateProgressStatus(
                "Overlaying features...",
                "Generating",
                processReturns.stepProcess,
                processReturns.totalProcesses
            )

            val overlayAbsPath = UserSettings.imageDirs?.overlayMaskSavePath
                ?: throw IllegalStateException("Overlay folder doesn't exists")

            repositoryPython.generateOverlayForDash(
                processReturns
                    .updatingState
                    .overLayState
                    .currentOverlayableMaskPaths
                    .values
                    .toTypedArray(),
                overlayAbsPath
            )?.let {
                processReturns.stepProcess++
                updateProgressStatus(
                    "Overlaying features...",
                    "",
                    processReturns.stepProcess,
                    processReturns.totalProcesses
                )

                repositoryFile.loadImageFromStorage(it)
            }?.let { bitmap ->
                withContext(Dispatchers.Main) {
                    _processedImageLiveData.value = bitmap
                }
            } ?: run{
                throw IllegalStateException("Couldn't generate a mask.")
            }
        } catch (e: Exception) {
            processReturns.issues.add(e.message?:"Unknown Error")
        }
        return processReturns.issues
    }

    fun resetProgressAndStartTask(task: Runnable) {
        viewModelScope.launch {
            _showProgressEvent.send(task)
        }
    }

    // ------------------- Build fresh state -------------------
    private fun buildFreshState(uri: Uri): ImageProcessingState {

        //TODO() unselect UI checkboxes or disable .
        return ImageProcessingState(
            imageContentURI = uri, //tracks loadable image's actual path/uri

            fundusClassification    = LoadingState(selected = currentImageSettings.doFundusClassification),
            regionOfInterest        = LoadingState(selected = currentImageSettings.identifyROI),
            imageResizeState        = LoadingState(selected = currentImageSettings.resizeFactor != 1.0),

            retinalBloodVessel      = ModuleState(selected = false),
            opticDisc               = ModuleState(selected = false),
            diabeticRetinopathy     = ModuleState(selected = false),

            overLayState            = OverLayState()
        )
    }
    private suspend fun updateProgressStatus(
        mainProcessText: String,
        subProcessText: String,
        currentProcess: Int,
        totalProcess: Int
    ) = withContext(Dispatchers.Main) {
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

private data class ProcessReturns(
    var stepProcess : Int,
    val totalProcesses : Int,
    val previousState : ImageProcessingState,
    var updatingState : ImageProcessingState,
    val issues : MutableList<String>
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