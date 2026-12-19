package com.kienhoang.dualsubreplay.ui

import android.app.PictureInPictureParams
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextAlign
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Android's movable window works without permission to draw over other apps. */
private val floating = MutableStateFlow(false)

class FloatingCaptionsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DualSubTheme {
                val text by ExploreCapture.display.collectAsState()
                val request by ExploreCapture.captions.request.collectAsState()
                LaunchedEffect(request) { if (request == null) finish() }
                Surface { Text(text, textAlign = TextAlign.Center, maxLines = 5) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (entered) {
            finish()
            return
        }
        entered = true
        val options = PictureInPictureParams.Builder().setAspectRatio(Rational(2, 1)).build()
        floating.value = runCatching { enterPictureInPictureMode(options) }.getOrDefault(false)
        if (!floating.value) finish()
    }

    override fun onDestroy() {
        floating.value = false
        super.onDestroy()
    }

    private var entered = false
}

/** A non-interactive caption strip. Apps can hide overlays, so PiP remains available. */
internal class CaptionOverlay {
    private var view: TextView? = null

    fun show(
        context: Context,
        scope: CoroutineScope,
    ) {
        val label =
            TextView(context).apply {
                setTextColor(Color.WHITE)
                setBackgroundColor(0xB0000000.toInt())
                gravity = Gravity.CENTER
                maxLines = 4
                textSize = 18f
                setPadding(20, 10, 20, 10)
            }
        val layout =
            WindowManager
                .LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.BOTTOM
                    y = (context.resources.displayMetrics.density * 72).toInt()
                    alpha = 0.8f
                }
        try {
            context.getSystemService(WindowManager::class.java).addView(label, layout)
            view = label
            scope.launch {
                combine(ExploreCapture.display, floating) { text, inPip -> if (inPip) "" else text }.collect {
                    label.visibility = if (it.isEmpty()) View.GONE else View.VISIBLE
                    label.text = it
                }
            }
        } catch (_: WindowManager.BadTokenException) {
            // Permission can be revoked between the check and adding the window.
        } catch (_: SecurityException) {
            // The floating activity remains usable.
        }
    }

    fun hide() {
        view?.let { it.context.getSystemService(WindowManager::class.java).removeView(it) }
        view = null
    }
}
