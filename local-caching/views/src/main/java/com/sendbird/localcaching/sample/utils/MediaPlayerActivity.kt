/*
 * Copyright (C) 2009 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.sendbird.localcaching.sample.utils

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.util.Log
import android.view.SurfaceHolder
import android.view.ViewTreeObserver
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.sendbird.localcaching.sample.databinding.ActivityMediaPlayerBinding

/**
 * Plays a video only while resumed. The player is released whenever the surface goes away, such as
 * when the activity stops, and a new one continues from the same position.
 */
class MediaPlayerActivity : AppCompatActivity(), SurfaceHolder.Callback {

    private lateinit var binding: ActivityMediaPlayerBinding

    private var mediaPlayer: MediaPlayer? = null
    private var url: String? = null

    private var videoWidth = 0
    private var videoHeight = 0

    private var isVideoReadyToBePlayed = false
    private var isVideoSizeKnown = false
    private var isContainerSizeKnown = false

    private var isResumed = false

    /** Whether the current player has started, and so has moved to [resumePosition] if needed. */
    private var isPlaybackStarted = false

    /** Where the next player starts, after a previous one was released. */
    private var resumePosition = 0

    private val playbackPosition: Int
        get() = mediaPlayer?.takeIf { isPlaybackStarted }?.currentPosition ?: resumePosition

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMediaPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()

        binding.surface.holder.addCallback(this)
        url = intent.getStringExtra(EXTRA_URL)
        resumePosition = savedInstanceState?.getInt(STATE_POSITION) ?: 0
        binding.progressBar.isVisible = true
        waitForContainerLayout(screenRotated = false)
    }

    private fun waitForContainerLayout(screenRotated: Boolean) {
        val observer = binding.layoutMediaPlayer.viewTreeObserver
        observer.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                binding.layoutMediaPlayer.viewTreeObserver.removeOnGlobalLayoutListener(this)
                isContainerSizeKnown = true
                if (screenRotated) setVideoSize() else tryToStartVideoPlayback()
            }
        })
    }

    private fun playVideo() {
        binding.progressBar.isVisible = true
        releaseMediaPlayer()
        val player = MediaPlayer()
        mediaPlayer = player
        try {
            with(player) {
                // Audio attributes take effect only when set before prepare.
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                setDataSource(url)
                setDisplay(binding.surface.holder)
                setOnCompletionListener { finish() }
                setOnPreparedListener {
                    isVideoReadyToBePlayed = true
                    tryToStartVideoPlayback()
                }
                setOnVideoSizeChangedListener { _, width, height -> onVideoSizeChanged(width, height) }
                prepareAsync()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Playing the video failed.", e)
            releaseMediaPlayer()
            binding.progressBar.isVisible = false
        }
    }

    private fun onVideoSizeChanged(width: Int, height: Int) {
        if (width == 0 || height == 0) return
        videoWidth = width
        videoHeight = height
        isVideoSizeKnown = true
        tryToStartVideoPlayback()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        playVideo()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        releaseMediaPlayer()
    }

    override fun onStart() {
        super.onStart()
        // onStop() released the player. A surface kept across stop and start is not created again.
        if (mediaPlayer == null && binding.surface.holder.surface.isValid) playVideo()
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        tryToStartVideoPlayback()
    }

    override fun onPause() {
        super.onPause()
        isResumed = false
        mediaPlayer?.takeIf { it.isPlaying }?.pause()
    }

    override fun onStop() {
        super.onStop()
        releaseMediaPlayer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_POSITION, playbackPosition)
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseMediaPlayer()
    }

    private fun releaseMediaPlayer() {
        val player = mediaPlayer ?: return
        resumePosition = playbackPosition
        player.release()
        mediaPlayer = null
        videoWidth = 0
        videoHeight = 0
        isVideoReadyToBePlayed = false
        isVideoSizeKnown = false
        isPlaybackStarted = false
    }

    private fun tryToStartVideoPlayback() {
        if (isResumed && isVideoReadyToBePlayed && isVideoSizeKnown && isContainerSizeKnown) startVideoPlayback()
    }

    private fun startVideoPlayback() {
        val player = mediaPlayer ?: return
        binding.progressBar.isInvisible = true
        if (player.isPlaying) return

        binding.surface.holder.setFixedSize(videoWidth, videoHeight)
        setVideoSize()
        if (resumePosition > 0) {
            player.seekTo(resumePosition)
            resumePosition = 0
        }
        player.start()
        isPlaybackStarted = true
    }

    private fun setVideoSize() {
        val player = mediaPlayer ?: return
        val containerWidth = binding.layoutMediaPlayer.width
        val containerHeight = binding.layoutMediaPlayer.height
        if (player.videoWidth == 0 || player.videoHeight == 0 || containerHeight == 0) return

        val videoProportion = player.videoWidth.toFloat() / player.videoHeight.toFloat()
        val containerProportion = containerWidth.toFloat() / containerHeight.toFloat()
        binding.surface.updateLayoutParams {
            if (videoProportion > containerProportion) {
                width = containerWidth
                height = (containerWidth / videoProportion).toInt()
            } else {
                width = (videoProportion * containerHeight).toInt()
                height = containerHeight
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        waitForContainerLayout(screenRotated = true)
    }

    companion object {
        private const val TAG = "MediaPlayerActivity"
        private const val EXTRA_URL = "url"
        private const val STATE_POSITION = "position"

        fun newIntent(context: Context, url: String): Intent =
            Intent(context, MediaPlayerActivity::class.java).putExtra(EXTRA_URL, url)
    }
}
