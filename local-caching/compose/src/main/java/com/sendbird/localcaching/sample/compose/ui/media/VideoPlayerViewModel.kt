package com.sendbird.localcaching.sample.compose.ui.media

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.toRoute
import com.sendbird.localcaching.sample.compose.ui.navigation.VideoPlayerDestination
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the player while the screen is started, so that playback goes on through a configuration
 * change. In the background the player is released to free the decoder, and its position is kept in
 * the saved state, which also survives a process death.
 */
class VideoPlayerViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val appContext: Context,
) : ViewModel() {
    private val url = savedStateHandle.toRoute<VideoPlayerDestination>().url

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    fun onStart() {
        if (_player.value != null) return
        _player.value = ExoPlayer.Builder(appContext).build().apply {
            setMediaItem(MediaItem.fromUri(url), savedStateHandle[POSITION_KEY] ?: 0L)
            playWhenReady = savedStateHandle[PLAY_WHEN_READY_KEY] ?: true
            prepare()
        }
    }

    fun onStop() {
        val player = _player.value ?: return
        savedStateHandle[POSITION_KEY] = player.currentPosition
        savedStateHandle[PLAY_WHEN_READY_KEY] = player.playWhenReady
        _player.value = null
        player.release()
    }

    override fun onCleared() {
        _player.value?.release()
    }

    private companion object {
        const val POSITION_KEY = "position"
        const val PLAY_WHEN_READY_KEY = "playWhenReady"
    }
}
