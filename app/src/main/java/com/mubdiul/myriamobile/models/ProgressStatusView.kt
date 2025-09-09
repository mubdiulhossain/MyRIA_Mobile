package com.mubdiul.myriamobile.models

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import com.mubdiul.myriamobile.R
import com.mubdiul.myriamobile.databinding.ProgressStatusViewBinding
import com.mubdiul.myriamobile.utility.AnimationHelpers.animateTextRoll


class ProgressStatusView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val TAG = "ProgressStatusView"

    var onHiddenChangedListener: OnHiddenChangedListener? = null
    private val resetHandler = Handler(Looper.getMainLooper())
    private val resetRunnable = Runnable {
        resetProgressStatusFadeOut()

    }
    val binding: ProgressStatusViewBinding = ProgressStatusViewBinding.inflate(
        android.view.LayoutInflater.from(context),
        this,   // attachToParent
        true
    )
    interface OnHiddenChangedListener {
        fun onHiddenChanged(isHidden: Boolean)
    }

    private fun resetProgressStatusView() {
        binding.processStatusLinearLayout.clearFocus()
        binding.processStatusLinearLayout.setOnClickListener(null)

        binding.processStatus.text = null
        binding.processProgressStatus.text = null
        binding.progressPercentage.text = null

        binding.linearProgressStatus.clearAnimation()
        binding.linearProgressStatus.progress = 0
        binding.linearProgressStatus.alpha = 1f

        // hide everything in one go
        binding.processStatusLinearLayout.visibility = GONE
    }

    fun activateProgressStatus() {

        resetHandler.removeCallbacks(resetRunnable)
        binding.processStatusLinearLayout.clearFocus()
        binding.processStatusLinearLayout.setOnClickListener(null)

        binding.processStatus.text = null
        binding.processStatus.visibility = VISIBLE

        binding.processProgressStatus.text = null
        binding.processProgressStatus.visibility = VISIBLE

        binding.linearProgressStatus.progress = 0
        binding.linearProgressStatus.visibility = VISIBLE

        binding.progressPercentage.text = null
        binding.progressPercentage.visibility = VISIBLE

        binding.processStatusLinearLayout.visibility = VISIBLE
    }

    //ANIMATION
    private fun resetProgressStatusFadeOut() {

        val fadeOut = AnimationUtils.loadAnimation(
            binding.linearProgressStatus.context, R.anim.fade_out
        )

        binding.processStatusLinearLayout.startAnimation(fadeOut)

        fadeOut.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation?) {}
            override fun onAnimationRepeat(animation: Animation?) {}

            override fun onAnimationEnd(animation: Animation?) {
                resetProgressStatusView()
                onHiddenChangedListener?.onHiddenChanged(true)
            }
        })
    }

    fun progressStatusUpdateText(
        mainProcessText: String,
        subProcessText: String?,
        percentage: Float
    ) {
        if (percentage < 0f) {
            binding.progressPercentage.text = null
            binding.linearProgressStatus.progress = 0

            binding.progressPercentage.visibility = INVISIBLE
            binding.linearProgressStatus.visibility = INVISIBLE
        } else {

            binding.progressPercentage.text = resources.getString(
                R.string.progress_percentage,
                percentage
            )

            binding.linearProgressStatus.progress = percentage.toInt()

            binding.progressPercentage.visibility = VISIBLE
            binding.linearProgressStatus.visibility = VISIBLE
        }
        if (mainProcessText.isNotBlank()) {
            animateTextRoll(
                binding.processStatus,
                mainProcessText,
                50
            )
        }

        if (subProcessText.isNullOrBlank()) {
            binding.processProgressStatus.visibility = INVISIBLE
        } else {
            binding.processProgressStatus.visibility = VISIBLE
            animateTextRoll(
                binding.processProgressStatus,
                subProcessText,
                20
            )
        }
    }

    fun hideProgressStatus(enableHide: Boolean){
        if (enableHide) {
            resetHandler.postDelayed(resetRunnable, 6000)
        } else {
            resetHandler.removeCallbacks(resetRunnable)
        }
    }

    fun showProgressStatusView(onFadeInComplete: Runnable? = null) {
        onHiddenChangedListener?.onHiddenChanged(false)
        activateProgressStatus()
        //binding.processStatusLinearLayout.visibility = VISIBLE
        val fadeIn = AnimationUtils.loadAnimation(context, R.anim.fade_in)
        binding.processStatusLinearLayout.startAnimation(fadeIn)

        fadeIn.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation) {}
            override fun onAnimationRepeat(animation: Animation) {}
            override fun onAnimationEnd(animation: Animation) {
                //activateProgressStatus()
                onFadeInComplete?.run()
            }
        })
    }
}
