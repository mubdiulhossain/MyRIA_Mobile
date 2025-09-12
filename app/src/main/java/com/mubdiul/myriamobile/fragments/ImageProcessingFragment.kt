package com.mubdiul.myriamobile.fragments

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.mubdiul.myriamobile.databinding.FragmentImageProcessingBinding
import com.mubdiul.myriamobile.utility.AnimationHelpers
import com.mubdiul.myriamobile.view_models.DashViewModelV2
import com.mubdiul.myriamobile.view_models.ImageData
import kotlinx.coroutines.launch
import java.net.URI

class ImageProcessingFragment : Fragment() {

    private var _binding: FragmentImageProcessingBinding? = null
    private val binding get() = _binding!!
    private val TAG = "ImageProcessingFragment"
    private val viewModel : DashViewModelV2 by activityViewModels()
    private var isAnyTaskRunning: Boolean = false
    private var isImageLoaded: Boolean = false
    private var viewImageLastClickTime = 0L

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        // Inflate the layout using the generated binding class
        _binding = FragmentImageProcessingBinding.inflate(
            inflater, container, false
        )

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        updateIfImageLoaded(false)

        // You can now access all views safely using the 'binding' property
        // this button will start process the retinal image
        binding.processImageButton.setOnClickListener { v ->
            processButtonPressed()
        }

        buttonListeners()
        setupObservers()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // It's crucial to set the binding variable to null to avoid memory leaks
        _binding = null
    }
    private fun buttonListeners() {
        binding.checkboxSeg.setOnCheckedChangeListener { _, isChecked ->
            viewModel.updateRBVChecked(isChecked)
        }
        binding.checkboxOD.setOnCheckedChangeListener { _, isChecked ->
            viewModel.updateODChecked(isChecked)
        }
        binding.checkboxLesion.setOnCheckedChangeListener { _, isChecked ->
            viewModel.updateLesionChecked(isChecked)
        }
    }
    private fun setupObservers() {

        val openImageClickListener = View.OnClickListener { _: View? ->
            if (SystemClock.elapsedRealtime() - viewImageLastClickTime < 1000) {
                return@OnClickListener
            }
            viewImageLastClickTime = SystemClock.elapsedRealtime()
        }

        viewLifecycleOwner.lifecycleScope.launch {

            viewModel.originalImageLiveData.observe(viewLifecycleOwner, Observer { imageData: ImageData? ->

                AnimationHelpers.clearGlideImage(binding.imageViewOverlay)
                if (imageData == null) { // status will be updated from view model
                    AnimationHelpers.clearGlideImage(binding.imageViewOriginal)
                    binding.imageViewOriginal.setOnClickListener(null)
                    updateIfImageLoaded(false)
                    return@Observer
                }
                loadImage(
                    binding.imageViewOriginal,
                    imageData.imageBitmap,
                    false
                ) { binding.imageViewOriginal.setOnClickListener(openImageClickListener) }
            })

            viewModel.processedImageLiveData.observe(
                viewLifecycleOwner, Observer { overlayBitmap: Bitmap? ->

                if (overlayBitmap == null) { // status will be updated from view model
                    AnimationHelpers.fadeOutImage(binding.imageViewOverlay)
                    return@Observer
                }
                loadImage(
                    binding.imageViewOverlay,
                    overlayBitmap,
                    true,
                    null
                )
            })
            viewModel.isLoadRunning.observe(viewLifecycleOwner, Observer { isRunning->
                binding.processImageButton.isEnabled = isImageLoaded && !isRunning
            })
            viewModel.isProcessRunning.observe(viewLifecycleOwner, Observer { isRunning->
                binding.processImageButton.isEnabled = isImageLoaded && !isRunning
            })
        }
    }

    fun loadImageBeforePreprocessing(uri: URI) {
        Glide.with(this)
            .load(uri)
            .transition(DrawableTransitionOptions.withCrossFade())
            .into(binding.imageViewOriginal)
    }

    private fun loadImage(
        imageView: ImageView,
        bitmap: Bitmap?,
        animate: Boolean,
        onComplete: Runnable?
    ) {
        imageView.visibility = View.VISIBLE

        var builder =
            Glide.with(this)
                .load(bitmap)
                .listener(object : RequestListener<Drawable?> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable?>,
                        isFirstResource: Boolean
                    ): Boolean {
                        /*progressStatusUpdateText( (TODO() THIS GOES IN ACTIVITY
                            "Image Error.",
                            if (e != null) e.message else "Unknown error",
                            -1f,
                            false
                        )*/
                        AnimationHelpers.clearGlideImage(imageView)
                        updateIfImageLoaded(false)
                        return true // let Glide handle the error. -I handle it.
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable?>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean
                    ): Boolean {
                        onComplete?.run()
                        updateIfImageLoaded(true)
                        return false // let Glide set the image
                    }
                })

        builder = if (animate) {
            builder.transition(DrawableTransitionOptions.withCrossFade())
        } else {
            builder.dontAnimate()
        }
        builder.into(imageView)
    }
    private fun updateIfImageLoaded(isLoaded: Boolean) {
        isImageLoaded = isLoaded
        binding.processImageButton.isEnabled = isLoaded
    }
    private fun deactivateImageLayout() {
        if (binding.processImageLayout.isEnabled) {
            //TODO() utility.deleteSavedImage(imagesSavedToBeDeletedFromStorage);
            //TODO() imagesSavedToBeDeletedFromStorage = new LinkedHashMap<>();
            binding.imageViewOriginal.setOnClickListener(null)

            binding.processImageLayout.visibility = View.GONE
            binding.processImageButton.visibility = View.GONE

            binding.processImageLayout.isEnabled = false
            binding.processImageButton.isEnabled = false

            binding.fileNameText.text = null

            binding.checkboxSeg.isChecked = false
            binding.checkboxOD.isChecked = false
            binding.checkboxLesion.isChecked = false

            binding.checkboxSeg.isEnabled = false
            binding.checkboxOD.isEnabled = false
            binding.checkboxLesion.isEnabled = false
        }
    }

    private fun activateImageLayout() {
        if (!binding.processImageLayout.isEnabled) {
            binding.processImageLayout.isEnabled = true
            binding.processImageButton.isEnabled = true

            binding.processImageLayout.visibility = View.VISIBLE
            binding.processImageButton.visibility = View.VISIBLE

            binding.fileNameText.visibility = View.VISIBLE

            binding.checkboxSeg.visibility = View.VISIBLE
            binding.checkboxOD.visibility = View.VISIBLE
            binding.checkboxLesion.visibility = View.VISIBLE

            binding.checkboxSeg.isEnabled = true
            binding.checkboxOD.isEnabled = true
            binding.checkboxLesion.isEnabled = true
        }
    }
    private fun processButtonPressed() {
        if (isAnyTaskRunning || !isImageLoaded) {
            return
        }
        //We need to wait for the status to reset. so we ask it to reset from here
        //then once it is done it will execute this fragment's task
        viewModel.resetProgressAndStartTask {
            Log.i(TAG, "Fade-in finished, now starting next operation...")
            viewModel.runProcess()
        }
    }
}