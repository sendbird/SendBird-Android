package com.sendbird.localcaching.sample.utils

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView

/**
 * Pulses the dots of a typing indicator. The animation repeats forever, so it must be stopped
 * when the indicator is hidden or its view is recycled.
 */
class TypingIndicator(private val dots: List<ImageView>, private val animDuration: Long) {

    private var animSet: AnimatorSet? = null

    fun start() {
        if (animSet != null) return

        // The dots start one after another, spread over one pulse.
        val stagger = if (dots.size > 1) animDuration / (dots.size - 1) else 0L
        var startDelay = 0L
        val set = AnimatorSet()
        for (dot in dots) {
            val fadeIn = createRepeatingAnimator(ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.5f))
            val scaleX = createRepeatingAnimator(ObjectAnimator.ofFloat(dot, View.SCALE_X, 1f, 0.7f))
            val scaleY = createRepeatingAnimator(ObjectAnimator.ofFloat(dot, View.SCALE_Y, 1f, 0.7f))

            set.play(fadeIn).after(startDelay)
            set.play(scaleX).with(fadeIn)
            set.play(scaleY).with(fadeIn)

            startDelay += stagger
        }
        set.startDelay = 500
        set.start()
        animSet = set
    }

    fun stop() {
        val set = animSet ?: return
        set.cancel()
        animSet = null
        for (dot in dots) {
            dot.alpha = 1f
            dot.scaleX = 1f
            dot.scaleY = 1f
        }
    }

    private fun createRepeatingAnimator(animator: ValueAnimator): ValueAnimator = animator.apply {
        duration = animDuration
        interpolator = AccelerateDecelerateInterpolator()
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
    }
}
