package com.sendbird.localcaching.sample.compose.ui.media

import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.components.BackTopAppBar

@Composable
fun VideoPlayerRoute(viewModel: VideoPlayerViewModel, title: String, onBack: () -> Unit) {
    val activity = LocalActivity.current
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose {
            // The activity also stops while rotating, and playback should go on then.
            if (activity?.isChangingConfigurations != true) viewModel.onStop()
        }
    }
    val player by viewModel.player.collectAsStateWithLifecycle()
    VideoPlayerScreen(player = player, title = title, onBack = onBack)
}

/**
 * Not previewed: it needs a real [Player].
 *
 * @param player null while the screen is in the background.
 */
@Composable
fun VideoPlayerScreen(player: Player?, title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(modifier = modifier, topBar = { BackTopAppBar(title, onBack) }) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .background(Color.Black),
        ) {
            if (player != null) PlayerContent(player)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun BoxScope.PlayerContent(player: Player) {
    val playPause = rememberPlayPauseButtonState(player)
    val videoDescription = stringResource(R.string.video_player)
    ContentFrame(
        player = player,
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = videoDescription },
    )
    FilledIconButton(
        onClick = playPause::onClick,
        enabled = playPause.isEnabled,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(24.dp)
            .size(56.dp),
    ) {
        if (playPause.showPlay) {
            Icon(painterResource(R.drawable.ic_play_arrow), contentDescription = stringResource(R.string.play))
        } else {
            Icon(painterResource(R.drawable.ic_pause), contentDescription = stringResource(R.string.pause))
        }
    }
}
