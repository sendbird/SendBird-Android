package com.sendbird.localcaching.sample.utils

import android.graphics.Color
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.content.res.use
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.sendbird.localcaching.sample.R

/**
 * Apps targeting API 35+ are always drawn edge-to-edge on API 35+ devices.
 * This app's layouts were designed to sit between the system bars, so this pads
 * the content view by the system bar, display cutout and IME insets on every API level.
 * The padded area at the top and bottom shows the primary dark color, like the old status bar.
 *
 * Call it right after setContentView().
 */
fun ComponentActivity.setUpEdgeToEdge() {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )

    val content = findViewById<ViewGroup>(android.R.id.content)
    content.setBackgroundColor(ContextCompat.getColor(this, R.color.colorPrimaryDark))

    // Layouts without their own background used to show the window background.
    val root = content.getChildAt(0)
    if (root != null && root.background == null) {
        obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).use {
            root.background = it.getDrawable(0)
        }
    }

    ViewCompat.setOnApplyWindowInsetsListener(content) { view, windowInsets ->
        val bars = windowInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        )
        val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
        view.updatePadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
        WindowInsetsCompat.CONSUMED
    }
}
