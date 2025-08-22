package com.mubdiul.myriamobile.fragments

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.mubdiul.myriamobile.databinding.FragmentCameraBinding
import com.mubdiul.myriamobile.view_models.ClassificationState
import com.mubdiul.myriamobile.view_models.DashViewModel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraFragment : Fragment() {

    // View Binding for safe view access
    private var _binding: FragmentCameraBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DashViewModel by activityViewModels()

    // ... rest of your fragment code
    private lateinit var cameraExecutor: ExecutorService
    private var camera: Camera? = null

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


    override fun onDestroyView() {
        super.onDestroyView()
        cameraExecutor.shutdown()
        _binding = null
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())

        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            // Preview Use Case
            val preview = Preview.Builder()
                .build()
                .also {
                    it.surfaceProvider = binding.cameraPreviewView.surfaceProvider
                }

            // Image Analysis Use Case
            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        val bitmap = binding.cameraPreviewView.bitmap
                        if (bitmap != null) {
                            // Pass the bitmap to the ViewModel for processing
                            viewModel.processCameraFrame(bitmap)
                        }
                        imageProxy.close()
                    }
                }

            // Select back camera
            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                camera = cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageAnalysis
                )
            } catch(exc: Exception) {
                Log.e(TAG, "Use case binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }


    private fun setupObservers() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.classificationState.collect { state ->
                when (state) {
                    is ClassificationState.Detecting -> {
                        binding.tvDetectionResult.text = "Fundus Image: Detecting..."
                    }
                    is ClassificationState.Result -> {
                        val resultText = if (state.isFundus) "Fundus Image: Detected" else "Fundus Image: Not Detected"
                        binding.tvDetectionResult.text = resultText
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
            // Your image capture logic here.
            // Note: This is separate from the live analysis feed.
            // You can use the ImageCapture use case for this.
        }
    }

    companion object {
        private const val TAG = "CameraFragment"
    }
}