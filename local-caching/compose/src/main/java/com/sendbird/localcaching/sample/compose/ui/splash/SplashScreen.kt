package com.sendbird.localcaching.sample.compose.ui.splash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.data.SessionState
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme
import com.sendbird.localcaching.sample.compose.ui.toUserMessage

/**
 * Shown while the saved user connects, or after that failed with an error that can pass. The
 * navigation host leaves it when the session is ready.
 */
@Composable
fun SplashScreen(
    session: SessionState,
    isMigrating: Boolean,
    onRetry: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(24.dp))
            if (session is SessionState.ConnectFailed) {
                Text(
                    stringResource(R.string.splash_connect_failed, session.error.toUserMessage()),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDisconnect) { Text(stringResource(R.string.disconnect)) }
                    Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                }
            } else {
                CircularProgressIndicator()
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(if (isMigrating) R.string.splash_migrating else R.string.splash_connecting),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SplashScreenConnectingPreview() {
    SampleTheme { SplashScreen(SessionState.Connecting, isMigrating = true, onRetry = {}, onDisconnect = {}) }
}

@PreviewLightDark
@Composable
private fun SplashScreenFailedPreview() {
    SampleTheme {
        SplashScreen(
            SessionState.ConnectFailed(Exception("Unable to resolve host")),
            isMigrating = false,
            onRetry = {},
            onDisconnect = {},
        )
    }
}
