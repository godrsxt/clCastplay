package com.example.castratio

import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// Lets the phone (remote control) UI reach the live player showing on the
// external display. No screen capture involved anywhere in this app.
object PresentationBridge {
    var current: CastPresentation? = null
}

class MainActivity : ComponentActivity() {
    private var currentPresentation: CastPresentation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                MainScreen(
                    onOpenCastSettings = {
                        startActivity(Intent(Settings.ACTION_CAST_SETTINGS))
                    }
                )
            }
        }
        setupSecondaryDisplayScanner()
    }

    private fun setupSecondaryDisplayScanner() {
        val displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) { updateTVDisplay() }
            override fun onDisplayRemoved(displayId: Int) { updateTVDisplay() }
            override fun onDisplayChanged(displayId: Int) { updateTVDisplay() }
        }
        displayManager.registerDisplayListener(displayListener, null)
        updateTVDisplay()
    }

    private fun updateTVDisplay() {
        val displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val displays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)

        if (displays.isEmpty()) {
            currentPresentation?.dismiss()
            currentPresentation = null
            PresentationBridge.current = null
        } else {
            val display = displays[0]
            if (currentPresentation?.display?.displayId != display.displayId) {
                currentPresentation?.dismiss()
                currentPresentation = CastPresentation(this, display)
                currentPresentation?.show()
                PresentationBridge.current = currentPresentation
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        currentPresentation?.dismiss()
        currentPresentation = null
        PresentationBridge.current = null
    }
}

@Composable
fun MainScreen(onOpenCastSettings: () -> Unit) {
    var url by remember {
        mutableStateOf("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4")
    }
    var statusText by remember { mutableStateOf("Not connected") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Anycast Media Remote", style = MaterialTheme.typography.headlineSmall)

        Spacer(Modifier.height(24.dp))

        Button(onClick = onOpenCastSettings, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("1. Connect to Anycast")
        }

        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Video URL") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                val presentation = PresentationBridge.current
                if (presentation == null) {
                    statusText = "Connect to the dongle first (step 1)"
                } else {
                    presentation.loadAndPlay(url)
                    statusText = "Playing"
                }
            }) { Text("Load & Play") }

            Button(onClick = {
                PresentationBridge.current?.pause()
                statusText = "Paused"
            }) { Text("Pause") }

            Button(onClick = {
                PresentationBridge.current?.resume()
                statusText = "Playing"
            }) { Text("Resume") }
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                PresentationBridge.current?.stop()
                statusText = "Stopped"
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Stop")
        }

        Spacer(Modifier.height(24.dp))
        Text(statusText, style = MaterialTheme.typography.bodyMedium)
    }
}

// -------------------------------------------------------------------------
// TV DISPLAY: a real MediaPlayer (via VideoView) locked into a 16:9 box.
// The phone above only sends play/pause/stop/url commands to it -- no
// screen capture, no MediaProjection, so none of the device/dongle capture
// limitations that caused the gray screen apply here.
// -------------------------------------------------------------------------
class CastPresentation(context: Context, display: Display) : Presentation(context, display) {

    private lateinit var videoView: VideoView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rootLayout = FrameLayout(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
        }

        val aspectContainer = FrameLayout(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
        }

        videoView = VideoView(context)
        aspectContainer.addView(
            videoView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        rootLayout.addView(
            aspectContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        setContentView(rootLayout)

        // Lock the box to exactly 16:9 -- same resize math you already
        // confirmed works correctly on your hardware, just fixed at one ratio.
        val displayMetrics = android.util.DisplayMetrics()
        display.getMetrics(displayMetrics)
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val screenRatio = screenWidth.toFloat() / screenHeight.toFloat()
        val targetRatio = 16f / 9f

        val params = aspectContainer.layoutParams as FrameLayout.LayoutParams
        if (screenRatio > targetRatio) {
            params.height = screenHeight
            params.width = (screenHeight * targetRatio).toInt()
        } else {
            params.width = screenWidth
            params.height = (screenWidth / targetRatio).toInt()
        }
        aspectContainer.layoutParams = params
    }

    fun loadAndPlay(url: String) {
        videoView.setVideoURI(Uri.parse(url))
        videoView.setOnPreparedListener { it.isLooping = true }
        videoView.start()
    }

    fun pause() {
        if (videoView.isPlaying) videoView.pause()
    }

    fun resume() {
        videoView.start()
    }

    fun stop() {
        videoView.stopPlayback()
    }

    override fun onStop() {
        super.onStop()
        videoView.stopPlayback()
    }
}
