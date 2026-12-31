package com.arczi.osiris

import android.animation.ObjectAnimator
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.BounceInterpolator
import android.view.animation.OvershootInterpolator

object ReminderAnimationHelper {

    fun play(view: View, theme: String) {
        view.animate().cancel()
        when (theme) {
            "work", "dog" -> bounce(view)
            "coffee", "date", "doctor" -> pulse(view)
            "party", "alarm" -> shake(view)
            else -> pulse(view)
        }
    }

    private fun bounce(view: View) {
        ObjectAnimator.ofFloat(view, "translationY", 0f, -36f, 0f).apply {
            duration = 750
            interpolator = BounceInterpolator()
            repeatCount = 2
            start()
        }
    }

    private fun pulse(view: View) {
        val scaleX = ObjectAnimator.ofFloat(view, "scaleX", 1f, 1.28f, 1f)
        val scaleY = ObjectAnimator.ofFloat(view, "scaleY", 1f, 1.28f, 1f)
        scaleX.duration = 650
        scaleY.duration = 650
        scaleX.interpolator = AccelerateDecelerateInterpolator()
        scaleY.interpolator = AccelerateDecelerateInterpolator()
        scaleX.repeatCount = 2
        scaleY.repeatCount = 2
        scaleX.start()
        scaleY.start()
    }

    private fun shake(view: View) {
        ObjectAnimator.ofFloat(view, "translationX", 0f, 18f, -18f, 12f, -12f, 6f, -6f, 0f).apply {
            duration = 550
            interpolator = OvershootInterpolator(1.3f)
            repeatCount = 1
            start()
        }
    }
}