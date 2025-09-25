package com.mubdiul.myriamobile.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.mubdiul.myriamobile.R
import com.mubdiul.myriamobile.models.CanonicalImage
import com.mubdiul.myriamobile.models.CanonicalMasks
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
import com.mubdiul.myriamobile.utility.ProcessingTask
import com.mubdiul.myriamobile.view_models.ImageData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val CHANNEL_ID = "com.mubdiul.mria.image_processing_channel"
private const val CHANNEL_NAME = "Image Processing Notifications"
private const val CHANNEL_DESCRIPTION = "Shows notifications for ongoing image processing tasks."
class ImageProcessingService() : Service() {

    private lateinit var repositoryFile: FileHandlingRepository
    private lateinit var repositoryPython: PythonRepository
    private lateinit var res50UNetRepository: Res50UNetRepository
    private lateinit var fundusClassificationRepository: FundusClassificationRepository
    private lateinit var imageProcessUtil: FundusProcessingAndroid

    private val TAG = "ImageProcessingService"

    // ------------------- threading managers-------------------
    private val heavyTaskMutex = Mutex() // for stopping load and process coroutine together
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Default + serviceJob)
    private var serviceScopeJob: Job? = null

/*    // Expose stateFlow
    private val _stateFlow = MutableStateFlow<ImageProcessingState?>(null)
    val stateFlow: StateFlow<ImageProcessingState?> get() = _stateFlow*/

    // ------------------- Shared UIs-------------------

    private val _processingState = MutableLiveData<ProcessingState>()
    val processingState: LiveData<ProcessingState> get() = _processingState

    // ------------------- MainActivity UIs-------------------

    private val _darkMode = MutableLiveData<Int>()
    val darkMode: LiveData<Int> = _darkMode

    // ------------------- DashActivity UIs-------------------

    private val _originalImageLiveData = MutableLiveData<ImageData?>()
    val originalImageLiveData: LiveData<ImageData?> get() = _originalImageLiveData

    private val _processedImageLiveData = MutableLiveData<Bitmap?>()
    val processedImageLiveData: LiveData<Bitmap?> get() = _processedImageLiveData

    private val _isServiceBusy = MutableLiveData(false)
    val isServiceBusy: LiveData<Boolean> = _isServiceBusy

    // ------------------- current Image and mask trace -------------------
    var canonicalImage : CanonicalImage? = null
    var canonicalMasks = CanonicalMasks()

    // ------------------- Module & state tracking -------------------
    private var currentState: ImageProcessingState? = null

   // ------------------- User Settings -------------------

    private var currentMaskColors : LinkedHashMap<String, Int> =
        LinkedHashMap(UserSettings.maskColorSettings)
    //private var uiSettings = UserSettings.uiSettings.copy()

    inner class LocalBinder : Binder() {
        fun getService(): ImageProcessingService = this@ImageProcessingService
    }
    private val binder = LocalBinder()

    override fun onBind(intent: Intent): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Service created")
        // Optional: show notification if in background

        repositoryFile = FileHandlingRepository.getInstance(applicationContext)
        repositoryPython = PythonRepository
        res50UNetRepository = Res50UNetRepository
        fundusClassificationRepository = FundusClassificationRepository
        imageProcessUtil = FundusProcessingAndroid

        createNotificationChannel()
        startForegroundServiceNotification("Service ready")

        serviceScope.launch {
            initializeModules()
        }
    }

    private suspend fun initializeModules() {
        Log.i(TAG, "Initializing Python and ML models")
        try {
            repositoryPython.initPython(applicationContext)
            res50UNetRepository.initModelInstance(applicationContext, true)
            fundusClassificationRepository.initModelInstance(applicationContext)
            Log.i(TAG, "Modules initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing modules", e)
        }
    }

    fun requestTask(task: ProcessingTask) {
        Log.i(TAG, "requestTask: $task")
        serviceScopeJob = serviceScope.launch {
            if (_isServiceBusy.value == true) return@launch //TODO()
            heavyTaskMutex.withLock {
                try {
                    when (task) {
                        is ProcessingTask.LoadModules -> {
                            _isServiceBusy.postValue(true)
                            loadProcessingModules()
                        }

                        is ProcessingTask.LoadImage -> {
                            _isServiceBusy.postValue(true)
                            loadPreprocessOriginal(task.uri)
                        }
                        is ProcessingTask.RunProcess -> {
                            _isServiceBusy.postValue(true)
                            runProcess(
                                task.isRBVChecked,
                                task.isODChecked,
                                task.isDRChecked
                            )
                        }
                        is ProcessingTask.StopService -> serviceScopeJob?.cancel()
                    }
                }
                catch (e: Exception) {
                    _processingState.postValue(
                        ProcessingState.Issues(
                            listOf(
                                e.message ?: "Unknown Error"
                            )
                        )
                    )
                }
                finally {
                    _isServiceBusy.postValue(false)
                }
            }
        }
    }

    private suspend fun loadProcessingModules() {
        val totalProcesses = 3
        var stepProcess = 1

        updateProgressStatus(
            "Loading image processing modules...",
            "",
            stepProcess,
            totalProcesses
        )

        if (!initSettings()) {
            throw IllegalStateException("Failed to init settings, missing permissions?")
        }

        val isPythonSuccess = repositoryPython.initAndroidPythonHandler()
        if (!isPythonSuccess) throw IllegalStateException("Failed to init Python")

        stepProcess++
        updateProgressStatus(
            "Loading DR detection model...",
            "", stepProcess,
            totalProcesses
        )

        val isResUNetSuccess = res50UNetRepository.loadModel()
        if (!isResUNetSuccess) throw IllegalStateException("Res50UNet failed to load")

        stepProcess++
        updateProgressStatus(
            "Loading Fundus image detection model",
            "",
            stepProcess,
            totalProcesses
        )

        val isFundusClassSuccess = fundusClassificationRepository.loadModel()
        if (!isFundusClassSuccess) throw IllegalStateException("Fundus Classifier failed to load")

        _processingState.postValue(
            ProcessingState.CompletedProgress("Loading complete...")
        )

        Log.i(TAG, "All modules initialized successfully")
    }
    private suspend fun initSettings() : Boolean {
        try {
            val result = repositoryFile.loadSettings()
            _darkMode.postValue(UserSettings.uiSettings.darkModeConfig)

            val captured = repositoryFile.createSubDirectory("MyRiaCaptured")
                ?: throw IllegalStateException("captured folder failed to create")
            val chosenImageTemp = repositoryFile.createSubDirectory("ChosenImageTemp")
                ?: throw IllegalStateException("chosenImageTemp folder failed to create")
            val maskFolder = repositoryFile.createSubDirectory("ProcessedMasks")
                ?: throw IllegalStateException("rbv folder failed to create")
            val overlay = repositoryFile.createSubDirectory("MaskOverlay")
                ?: throw IllegalStateException("overlay folder failed to create")
            val settings = repositoryFile.createSubDirectory("Settings")
                ?: throw IllegalStateException("settings folder failed to create")

            UserSettings.initImageDirs(
                captured,
                "$chosenImageTemp/${UserSettings.ORIGINAL_IMAGE_FILE_NAME}",
                maskFolder,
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

    // ------------------- State-driven update -------------------

    //when a fresh image loads
    private suspend fun loadPreprocessOriginal(uri: Uri) {
        // Build state and run updates (this will trigger all processing)
        val newState = buildFreshState(uri)

        currentState = newState
        canonicalImage?.release()
        canonicalImage = null

        canonicalMasks.releaseAllMasks()
        canonicalMasks = CanonicalMasks()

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

    // when loaded image needs to be processed
    private suspend fun runProcess(
        isRBVChecked : Boolean,
        isODChecked : Boolean,
        isDRChecked: Boolean,

    ) {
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
                overlayableMask = previousState.overLayState.overlayableMask,
                maskColorVersion = if (currentMaskColors != UserSettings.maskColorSettings) {
                    previousState.overLayState.maskColorVersion + 1
                } else previousState.overLayState.maskColorVersion
            )
        )
        updateState(newState)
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

            // ------------------ Processing Modules ---------------------------
            // ---------------------- RBV Process ---------------------------

            processReturns = rbvSegmentationProcess(processReturns)

            // ---------------------- OD Process ---------------------------

            processReturns = odLocalizationProcess(processReturns)

            // ---------------------- Lesion Process ---------------------------

            processReturns = lesionDetectionProcess(processReturns)

            // --------------- Updating what was processed so far ---------------

            val processedMaskFolder = UserSettings.imageDirs?.processedMaskFolderPath
                ?: throw IllegalStateException("No mask destination provided for OD masks.")

            canonicalMasks.allProcessedMasksPath.putAll(
                imageProcessUtil.saveMasksToCache(
                    canonicalMasks.allProcessedMasksMat,
                    canonicalMasks.allProcessedMasksPath,
                    processedMaskFolder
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
                Log.e(TAG, "updateState: $issues")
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

        val canonicalMat = imageProcessUtil.bitmapToMat(originalImage)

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
        processReturns : ProcessReturns
    ): ProcessReturns {
        val rbvKeyList = listOf("bloodVesselMask")
        try {

            val stateEnabled = (processReturns.updatingState.retinalBloodVessel.selected &&
                    (processReturns.updatingState.retinalBloodVessel.settingsVersion !=
                            processReturns.previousState.retinalBloodVessel.settingsVersion))

            if (!stateEnabled) {

                if (!processReturns.updatingState.retinalBloodVessel.selected) {
                    rbvKeyList.forEach { key ->
                        processReturns.updatingState.overLayState.overlayableMask[key] = false
                    }
                }
                return processReturns
            }

            processReturns.stepProcess++
            updateProgressStatus(
                "Extracting Retinal Blood Vessels...",
                "RBV",
                processReturns.stepProcess,
                processReturns.totalProcesses
            )

            val allRBVProcessedPreviously = rbvKeyList.all { key ->
                val isProcessed = canonicalMasks.allProcessedMasksMat.containsKey(key)
                processReturns.updatingState.overLayState.overlayableMask[key] = isProcessed
                isProcessed
            }

            if (!allRBVProcessedPreviously) {
                canonicalImage?.let { fundusImage->
                    val rbvMaskByteArrays = repositoryPython.applyRBV(
                        rbvKeyList,
                        fundusImage.matToByteArray(),
                        fundusImage.getMat().rows(),
                        fundusImage.getMat().cols()
                    ) ?: throw IllegalStateException("Failed to process OD")

                    canonicalMasks.addByteArrayMasks(
                        rbvMaskByteArrays,
                        fundusImage.getMat().rows(),
                        fundusImage.getMat().cols()
                    )

                    for (key in rbvMaskByteArrays.keys) {
                        if (processReturns.updatingState.overLayState.overlayableMask.containsKey(key)) {
                            processReturns.updatingState.overLayState.overlayableMask[key] = true
                        }
                    }
                } ?: throw IllegalStateException("Image is not loaded")
            }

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
        return processReturns
    }

    private suspend fun odLocalizationProcess(
        processReturns : ProcessReturns,
    ) : ProcessReturns {

        val odKeys = listOf("opticCircleMask", "opticCenterMask")

        try {
            val stateEnabled = (processReturns.updatingState.opticDisc.selected &&
                    (processReturns.updatingState.opticDisc.settingsVersion !=
                            processReturns.previousState.opticDisc.settingsVersion))

            if (!stateEnabled) {
                if (!processReturns.updatingState.opticDisc.selected) {
                    odKeys.forEach { key ->
                        processReturns.updatingState.overLayState.overlayableMask[key] = false
                    }
                }
                return processReturns
            }

            processReturns.stepProcess++
            updateProgressStatus(
                "Extracting Optic Disc Circle and Center...",
                "",
                processReturns.stepProcess,
                processReturns.totalProcesses
            )

            val allODProcessedPreviously = odKeys.all { key ->
                val isProcessed = canonicalMasks.allProcessedMasksMat.containsKey(key)
                processReturns.updatingState.overLayState.overlayableMask[key] = isProcessed
                isProcessed
            }

            if (!allODProcessedPreviously) {
                canonicalImage?.let { fundusImage->
                    val odMaskByteArrays = repositoryPython.applyODLoc(
                        odKeys,
                        fundusImage.matToByteArray(),
                        fundusImage.getMat().rows(),
                        fundusImage.getMat().cols()
                    ) ?: throw IllegalStateException("Failed to process OD")

                    canonicalMasks.addByteArrayMasks(
                        odMaskByteArrays,
                        fundusImage.getMat().rows(),
                        fundusImage.getMat().cols()
                    )

                    for (key in odMaskByteArrays.keys) {
                        if (processReturns.updatingState.overLayState.overlayableMask.containsKey(key)) {
                            processReturns.updatingState.overLayState.overlayableMask[key] = true
                        }
                    }
                } ?: throw IllegalStateException("Image is not loaded")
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
        return processReturns
    }

    private suspend fun lesionDetectionProcess(
        processReturns : ProcessReturns
    ): ProcessReturns {

        val lesionKeys = (0..4).map { "lesion_output_$it" }

        try {
            val stateEnabled = (processReturns.updatingState.diabeticRetinopathy.selected &&
                    (processReturns.updatingState.diabeticRetinopathy.settingsVersion !=
                            processReturns.previousState.diabeticRetinopathy.settingsVersion))

            if (!stateEnabled) {
                if (!processReturns.updatingState.diabeticRetinopathy.selected) {
                    lesionKeys.forEach { key ->
                        processReturns.updatingState.overLayState.overlayableMask[key] = false
                    }
                }
                return processReturns
            }

            val allLesionProcessedPreviously = lesionKeys.all { key ->
                val isProcessed = canonicalMasks.allProcessedMasksMat.containsKey(key)
                Log.i(TAG, "Checking key='$key', contains=${isProcessed}, allProcessedKeys=${canonicalMasks.allProcessedMasksMat.keys}")
                processReturns.updatingState.overLayState.overlayableMask[key] = isProcessed
                isProcessed
            }

            if (!allLesionProcessedPreviously) {

                processReturns.stepProcess++
                updateProgressStatus(
                    "Extracting Diabetic Retinopathy Lesions...",
                    "Pre-processing",
                    processReturns.stepProcess,
                    processReturns.totalProcesses
                )
                val originalWidth = canonicalImage?.getWidth()
                    ?: throw IllegalStateException("Width not found, Image not loaded")
                val originalHeight = canonicalImage?.getHeight()
                    ?: throw IllegalStateException("Height not found, Image not loaded")

                val isPPSuccess = canonicalImage?.getMat()?.let { originalMat ->
                    res50UNetRepository.preprocess(
                        originalMat
                    )
                } ?: throw IllegalStateException("Image not loaded")

                if (!isPPSuccess) throw IllegalStateException("Preprocessing failed")

                processReturns.stepProcess++
                updateProgressStatus(
                    "",
                    "Model running",
                    processReturns.stepProcess,
                    processReturns.totalProcesses
                )
                val isInferenceSuccess = res50UNetRepository.inference()
                if (!isInferenceSuccess) throw IllegalStateException("Inference failed")

                processReturns.stepProcess++
                updateProgressStatus(
                    "",
                    "Post-processing",
                    processReturns.stepProcess,
                    processReturns.totalProcesses
                )

                val mapOfLesionMats =
                    res50UNetRepository.postProcess(
                        lesionKeys,
                        originalWidth,
                        originalHeight
                    ) ?: throw IllegalStateException("Post Processing Failed")

                canonicalMasks.addByMatMasks(mapOfLesionMats)

                for (key in mapOfLesionMats.keys) {
                    if (processReturns.updatingState.overLayState.overlayableMask.containsKey(key)) {
                        processReturns.updatingState.overLayState.overlayableMask[key] = true
                    }
                }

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
        return processReturns
    }

    private suspend fun overLayMaskProcess(
        processReturns : ProcessReturns
    ): MutableList<String> {

        val isNotEmpty = processReturns.updatingState.overLayState.overlayableMask.values.any { it }

        Log.i(TAG, "overLayMaskProcess: isNotEmpty $isNotEmpty")

        val overlayChanged = processReturns.previousState.overLayState.overlayableMask.entries
            .zip(processReturns.updatingState.overLayState.overlayableMask.entries)
            .any { (prev, updated) -> prev.value != updated.value }

        Log.i(TAG, "overLayMaskProcess: ${processReturns.previousState.overLayState.overlayableMask}")

        Log.i(TAG, "overLayMaskProcess: isNotEmpty $overlayChanged")
        val stateEnabled = (
                isNotEmpty || overlayChanged ||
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

            val overlayImage = canonicalImage?.getMat()?.let { originalImage ->
                imageProcessUtil.overlayMasks(
                    canonicalMasks.allProcessedMasksMat,
                    processReturns.updatingState.overLayState.overlayableMask,
                    UserSettings.maskColorSettings,
                    originalImage.width(),
                    originalImage.height()
                )
            } ?: throw IllegalStateException("Overlay Failed")

            withContext(Dispatchers.Main) {
                _processedImageLiveData.value = overlayImage
            }

        } catch (e: Exception) {
            processReturns.issues.add(e.message?:"Unknown Error")
        }
        return processReturns.issues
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

    /** Notification stuff **/
    private fun createNotificationChannel() {
        val serviceChannel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = CHANNEL_DESCRIPTION
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(serviceChannel)
    }

    fun startForegroundServiceNotification(content: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_myria_mobile) // Use a valid icon resource
            .setContentTitle("Image Processing")
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        startForeground(1, notification)
    }

    // ------------------- Build fresh state -------------------
    private fun buildFreshState(uri: Uri): ImageProcessingState {

        return ImageProcessingState(
            imageContentURI = uri, //tracks loadable image's actual path/uri

            fundusClassification    = LoadingState(selected = UserSettings.imageSettings.doFundusClassification),
            regionOfInterest        = LoadingState(selected = UserSettings.imageSettings.identifyROI),
            imageResizeState        = LoadingState(selected = UserSettings.imageSettings.resizeFactor != 1.0),

            retinalBloodVessel      = ModuleState(selected = false),
            opticDisc               = ModuleState(selected = false),
            diabeticRetinopathy     = ModuleState(selected = false),

            overLayState            = OverLayState()
        )
    }
    private data class ProcessReturns(
        var stepProcess : Int,
        val totalProcesses : Int,
        val previousState : ImageProcessingState,
        var updatingState : ImageProcessingState,
        val issues : MutableList<String>
    )


    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
        repositoryPython.closeDispatcher()
        res50UNetRepository.closeDispatcher()
        fundusClassificationRepository.closeDispatchers()
    }
}
