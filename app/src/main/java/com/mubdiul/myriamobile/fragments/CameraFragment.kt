package com.mubdiul.myriamobile.fragments

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.mubdiul.myriamobile.R
import com.mubdiul.myriamobile.databinding.FragmentCameraBinding
import com.mubdiul.myriamobile.utility.ClassificationState
import com.mubdiul.myriamobile.utility.FundusProcessingAndroid
import com.mubdiul.myriamobile.view_models.CameraState
import com.mubdiul.myriamobile.view_models.CameraViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraFragment : Fragment() {

    // View Binding for safe view access
    private var _binding: FragmentCameraBinding? = null
    private val binding get() = _binding!!
    private val viewModel: CameraViewModel by activityViewModels()
    private lateinit var preview: Preview
    private lateinit var imageAnalysis: ImageAnalysis

    // ... rest of your fragment code
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var imageCapture: ImageCapture
    private var defaultColor: Int = 0
    private var camera: Camera? = null
    private var isCameraRunning = false
    // Activity Result API for permissions
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->

        if (isGranted) {
            Log.d(TAG, "Camera permission granted.")
            startCamera()
        }
        else {
            Log.e(TAG, "Camera permission denied.")
        }

    }
    val resolutionSelector = ResolutionSelector.Builder()
        .setAspectRatioStrategy(
            AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
        )
        .build()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding = FragmentCameraBinding.inflate(inflater, container, false)
        imageCapture = ImageCapture.Builder()
            .setResolutionSelector(resolutionSelector)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY) // fast capture
            .build()
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val attributes = requireContext().theme.obtainStyledAttributes(
            intArrayOf(com.google.android.material.R.attr.colorSurfaceContainer)
        )

        try {
            defaultColor = attributes.getColor(0, Color.TRANSPARENT)
        } finally {
            attributes.recycle()
        }

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupListeners()
        setupObservers()
        /*if (!isCameraRunning){
            viewModel.cameraState.value = CameraState.START
        }*/
    }

    override fun onResume() {
        super.onResume()

        /*if (!isCameraRunning){
            viewModel.cameraState.value = CameraState.START
        }*/
        if (!isHidden){
            if (!isCameraRunning) {
                viewModel.cameraState.value = CameraState.START
            }
        }
        else {
            if (isCameraRunning) { //redundant
                viewModel.cameraState.value = CameraState.STOP
            }
        }
    }

    override fun onStop() {
        super.onStop()
        //stopCamera()
        if (isCameraRunning){
            viewModel.cameraState.value = CameraState.STOP
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        //stopCamera()
        cameraExecutor.shutdown()
        _binding = null
    }

    private fun setupObservers() {
        viewLifecycleOwner.lifecycleScope.launch {

            viewModel.cameraState.observe(viewLifecycleOwner) { state ->
                when(state) {
                    CameraState.START -> startCamera()
                    CameraState.STOP -> stopCamera()
                }
            }

            var hasColorChanged = false

            viewModel.classificationState.collect { state ->
                when (state) {
                    is ClassificationState.Fundus -> {
                        binding.tvDetectionResult.text = "Fundus Image: Detected"

                        binding.bottomOptionsLayout.setBackgroundResource(R.color.green)

                        if (viewModel.userSettings.imageSettings.autoCaptureFundusImage) {
                            captureFundusPhoto()
                        }
                        hasColorChanged = true
                    }
                    is ClassificationState.NonFundus -> {
                        if (hasColorChanged) {
                            binding.bottomOptionsLayout.setBackgroundColor(defaultColor)
                        }
                        binding.tvDetectionResult.text = "Fundus Image: Not Detected"
                        hasColorChanged = false
                    }
                    is ClassificationState.Uncertain -> {
                        binding.tvDetectionResult.text = "Fundus Image: May Be?"
                        binding.bottomOptionsLayout.setBackgroundResource(R.color.orange_700)
                        hasColorChanged = true
                    }
                    is ClassificationState.NotDetected -> {
                        Log.i(TAG, "setupObservers: ${ClassificationState.NotDetected }")
                        binding.bottomOptionsLayout.setBackgroundColor(defaultColor)
                    }
                }
            }
        }
    }
    private fun setupListeners() {
        // Flash Button
        binding.btnFlash.setOnClickListener {
            camera?.cameraControl?.enableTorch(camera?.cameraInfo?.torchState?.value == TorchState.OFF)
        }

        // Capture Button
        binding.btnCapture.setOnClickListener {
            captureFundusPhoto()
        }
    }
    fun captureFundusPhoto() {
        val file = File(requireContext().filesDir, "MyRiaCaptured/last_captured.png")
        file.parentFile?.mkdirs()

        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    val uri = output.savedUri

                    if (uri!=null) {
                        //val uri = Uri.fromFile(file)
                        Log.i(TAG, "High-res photo saved to: $uri")
                        viewModel.requestCameraFromUri(uri) // pass the URI for later use
                    }
                    else{
                        //TODO() show error
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Photo capture failed: ${exception.message}")
                }
            }
        )
    }

    @OptIn(ExperimentalGetImage::class)
    private fun startCamera() {

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }

        if (isCameraRunning) {
            return
        }

        if (!::preview.isInitialized) {
            preview = Preview.Builder()
                .setResolutionSelector(resolutionSelector)
                .build().also {
                    it.surfaceProvider = binding.cameraPreviewView.surfaceProvider
                }
        }

        if (!::imageAnalysis.isInitialized) {

            imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        if (viewModel.userSettings.imageSettings.doFundusClassification) {
                            val bitmap = FundusProcessingAndroid.yuvToRgb(imageProxy)
                            viewModel.classifyCameraFundusImage(bitmap)
                        }
                        imageProxy.close()
                    }
                }
        }

        binding.tvDetectionResult.text = "Fundus Image: Detecting"
        viewModel.resetFrameCounter()

        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({

            val cameraProvider = cameraProviderFuture.get()

            try {
                cameraProvider.unbindAll()
                camera = cameraProvider.bindToLifecycle(
                    viewLifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis,
                    imageCapture
                )
                isCameraRunning = true
            }
            catch(e: Exception) {
                Log.e(TAG, "Use case binding failed", e)
                isCameraRunning = false
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }
    private fun stopCamera() {

        if (!isCameraRunning) {
            return
        }
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            cameraProvider.unbindAll() // stops Preview + Analysis + Capture
            isCameraRunning = false
        }, ContextCompat.getMainExecutor(requireContext()))
    }
    companion object {
        private const val TAG = "CameraFragment"
    }
}