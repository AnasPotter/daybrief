package com.anas.secretary.ui

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.anas.secretary.util.VideoDl

/** Plays a downloaded video full screen, with the phone's own play/pause and seek bar. Works offline. */
class VideoActivity : ComponentActivity() {
    private var view: VideoView? = null
    private var at = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", -1L)
        val f = VideoDl.file(this, id)
        if (f == null) {
            Toast.makeText(this, "This video isn't on the phone any more", Toast.LENGTH_SHORT).show()
            finish(); return
        }
        at = savedInstanceState?.getInt("at") ?: 0
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val v = VideoView(this)
        root.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        ViewCompat.setOnApplyWindowInsetsListener(root) { r, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            r.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(root)
        val controls = MediaController(this)
        controls.setAnchorView(v)
        v.setMediaController(controls)
        v.setVideoPath(f.absolutePath)
        v.setOnPreparedListener { mp ->
            mp.isLooping = f.length() < 60L * 1024 * 1024 // short clips loop, like in the apps they came from
            if (at > 0) v.seekTo(at)
            v.start()
            controls.show(2500)
        }
        v.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, "This video can't play here. Try Share video.", Toast.LENGTH_LONG).show()
            true
        }
        view = v
    }

    override fun onResume() {
        super.onResume()
        com.anas.secretary.edge.EdgeLight.ownAppInFront = true
        com.anas.secretary.edge.EdgeLight.refresh()
    }

    override fun onPause() {
        super.onPause()
        view?.let { at = it.currentPosition; it.pause() }
        com.anas.secretary.edge.EdgeLight.ownAppInFront = false
        com.anas.secretary.edge.EdgeLight.refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Saved in onPause: by now the player may have let go of the video and would say 0
        outState.putInt("at", at)
    }
}
