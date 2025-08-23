package com.mubdiul.myriamobile.fragments

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.mubdiul.myriamobile.R
import com.mubdiul.myriamobile.databinding.FragmentCameraBinding
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.utility.ClassificationState
import com.mubdiul.myriamobile.utility.YuvToRgbConverter
import com.mubdiul.myriamobile.view_models.CameraState
import com.mubdiul.myriamobile.view_models.DashViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraFragment : Fragment() {

    // View Binding for safe view access
    private var _binding: FragmentCameraBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DashViewModel by activityViewModels()
    private lateinit var preview: Preview
    private lateinit var imageAnalysis: ImageAnalysis

    // ... rest of your fragment code
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var imageCapture: ImageCapture
    private var camera: Camera? = null
    private var isCameraRunning = false
    // Activity Result API for permissions
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Log.d(TAG, "Camera permission granted.")
            startCamera()
        } else {
            Log.e(TAG, "Camera permission denied.")
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCameraBinding.inflate(inflater, container, false)
        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY) // fast capture
            .build()
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        // Check and request camera permission
        if (ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setupListeners()
        setupObservers()
    }

/*    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }*/

    override fun onStop() {
        super.onStop()
        stopCamera()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        //stopCamera()
        cameraExecutor.shutdown()
        _binding = null
    }

    @OptIn(ExperimentalGetImage::class)
    private fun startCamera() {

        if (isCameraRunning) {
            return
        }

        if (!::preview.isInitialized) {
            preview = Preview.Builder().build().also {
                it.surfaceProvider = binding.cameraPreviewView.surfaceProvider
            }
        }

        if (!::imageAnalysis.isInitialized) {
            imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        val bitmap = YuvToRgbConverter().yuvToRgb(imageProxy)
                        viewModel.classifyCameraFundusImage(bitmap)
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
            catch(exc: Exception) {
                Log.e(TAG, "Use case binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }


    private fun setupObservers() {
        viewLifecycleOwner.lifecycleScope.launch {

            viewModel.cameraState.observe(viewLifecycleOwner) { state ->
                when(state) {
                    CameraState.START -> startCamera()
                    CameraState.STOP -> stopCamera()
                }
            }

            viewModel.classificationState.collect { state ->
                when (state) {
                    is ClassificationState.Fundus -> {
                        binding.tvDetectionResult.text = "Fundus Image: Detected"
                        //viewModel.getCameraUri() // generates URI and posts it to LiveData
                        if (UserSettings.imageSettings.forceFundusClassification) {
                            captureFundusPhoto()
                        }
                    }
                    is ClassificationState.NonFundus -> {
                        binding.tvDetectionResult.text = "Fundus Image: Not Detected"
                    }
                    is ClassificationState.Uncertain -> {
                        binding.tvDetectionResult.text = "Fundus Image: May Be?"
                    }
                    is ClassificationState.NotDetected -> {
                        Log.i(TAG, "setupObservers: ${ClassificationState.NotDetected }")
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

                    val uri = Uri.fromFile(file)

                    Log.i(TAG, "High-res photo saved to: $uri")

                    viewModel.loadAndPreprocessChosenImage(uri) // pass the URI for later use

                    // Switch fragment
                    val fm = parentFragmentManager
                    val transaction = fm.beginTransaction()

                    // Hide camera fragment
                    transaction.hide(this@CameraFragment)

                    // Show existing ImageProcessingFragment or create if missing
                    val processingFragment = fm.findFragmentByTag(UserSettings.IMAGE_PROCESSING)
                        ?: ImageProcessingFragment()

                    if (processingFragment.isAdded.not()) {
                        transaction.add(R.id.fragmentContainer, processingFragment, UserSettings.IMAGE_PROCESSING)
                    }
                    else {
                        transaction.show(processingFragment)
                    }
                    transaction.addToBackStack(null)
                    transaction.commit()

                    parentFragmentManager.beginTransaction()
                        .hide(this@CameraFragment) // hide current Fragment
                        .add(R.id.fragmentContainer, ImageProcessingFragment())
                        .addToBackStack(null) // optional, so back button restores previous Fragment
                        .commit()

                    viewModel.cameraState.value = CameraState.STOP

                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Photo capture failed: ${exception.message}")
                }
            }
        )
    }
    private fun stopCamera() {

        if (!isCameraRunning) {
            return
        }
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            cameraProvider.unbindAll() // stops Preview + Analysis + Capture
        }, ContextCompat.getMainExecutor(requireContext()))

        isCameraRunning = false
    }



    companion object {
        private const val TAG = "CameraFragment"
    }
}