package com.mubdiul.myriamobile.utility

import android.view.View
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.google.android.material.textview.MaterialTextView
import com.mubdiul.myriamobile.R

object AnimationHelpers {

    var imageViewFadeInDuration = 100L
    var imageViewFadeOutDuration = 100L

    fun fadeOutImage(imageView: ImageView) {
        val fadeOut = AnimationUtils.loadAnimation(imageView.context, R.anim.fade_out)
        fadeOut.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation?) {}
            override fun onAnimationRepeat(animation: Animation?) {}
            override fun onAnimationEnd(animation: Animation?) {
                clearGlideImage(imageView)
            }
        })
        fadeOut.duration = imageViewFadeOutDuration
        imageView.clearAnimation()
        imageView.startAnimation(fadeOut)
    }

    fun clearGlideImage(imageView: ImageView) {
        imageView.visibility = View.GONE
        Glide.with(imageView.context).clear(imageView)
        imageView.setImageDrawable(null) // extra safety
    }

    fun fadeInImage(imageView: ImageView) {
        imageView.post(Runnable {
            val fadeIn =
                AnimationUtils.loadAnimation(imageView.getContext(), R.anim.fade_in)
            fadeIn.duration = imageViewFadeInDuration

            imageView.clearAnimation()
            imageView.startAnimation(fadeIn)
        })
    }

    fun animateTextRoll(tv: MaterialTextView, newText: String?, duration: Long) {
        val height = tv.height.toFloat()
        if (height == 0f) {
            // If view is not measured yet, delay the animation until layout pass
            tv.post(Runnable { animateTextRoll(tv, newText, duration) })
            return
        }

        // Animate current text moving up
        tv.animate()
            .translationY(-height)
            .setDuration(duration)
            .withEndAction(Runnable {
                // Reset position to below
                tv.translationY = height
                tv.text = newText

                // Animate sliding in from bottom
                tv.animate()
                    .translationY(0f)
                    .setDuration(duration)
                    .start()
            })
            .start()
    }

/*
    private fun resetProgressStatusFadeOut(view: View) {
        val fadeOut = AnimationUtils.loadAnimation(view.context, R.anim.fade_out)

        view.startAnimation(fadeOut)

        fadeOut.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation?) {}
            override fun onAnimationRepeat(animation: Animation?) {}

            override fun onAnimationEnd(animation: Animation?) {
                resetProgressStatusView()
            }
        })
    }*/
}