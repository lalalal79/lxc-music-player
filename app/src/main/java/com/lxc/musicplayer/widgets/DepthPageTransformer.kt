package com.lxc.musicplayer.widgets

import android.view.View
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

class DepthPageTransformer : ViewPager2.PageTransformer {
    override fun transformPage(view: View, position: Float) {
        val pageWidth = view.width

        when {
            position < -1 -> view.alpha = 0f
            position <= 0 -> {
                view.alpha = 1 + position
                view.translationX = pageWidth * -position
                val scale = MIN_SCALE + (1 - MIN_SCALE) * (1 - abs(position))
                view.scaleX = scale
                view.scaleY = scale
            }
            position <= 1 -> {
                view.alpha = 1f
                view.translationX = 0f
                view.scaleX = 1f
                view.scaleY = 1f
            }
            else -> view.alpha = 0f
        }
    }

    companion object {
        private const val MIN_SCALE = 0.75f
    }
}
