package com.webguard.parental.ui

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.MediaController
import androidx.appcompat.app.AppCompatActivity
import com.webguard.parental.R
import com.webguard.parental.databinding.ActivityVideoGuideBinding

class VideoGuideActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVideoGuideBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityVideoGuideBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val videoUri = Uri.parse("android.resource://$packageName/${R.raw.setup_walkthrough}")
        val controller = MediaController(this).apply {
            setAnchorView(binding.videoViewGuide)
        }
        binding.videoViewGuide.setMediaController(controller)
        binding.videoViewGuide.setVideoURI(videoUri)

        binding.videoViewGuide.setOnPreparedListener { mp ->
            mp.isLooping = false
            binding.btnReplayVideo.visibility = View.GONE
            binding.videoViewGuide.start()
        }

        binding.videoViewGuide.setOnCompletionListener {
            binding.btnReplayVideo.visibility = View.VISIBLE
        }

        binding.btnReplayVideo.setOnClickListener {
            binding.btnReplayVideo.visibility = View.GONE
            binding.videoViewGuide.seekTo(0)
            binding.videoViewGuide.start()
        }

        binding.btnCloseVideo.setOnClickListener { finish() }
        binding.btnBackToSetup.setOnClickListener { finish() }
    }

    override fun onPause() {
        super.onPause()
        if (binding.videoViewGuide.isPlaying) {
            binding.videoViewGuide.pause()
        }
    }
}
