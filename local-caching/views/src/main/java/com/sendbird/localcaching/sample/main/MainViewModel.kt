package com.sendbird.localcaching.sample.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _isLoggingOut = MutableStateFlow(false)
    val isLoggingOut: StateFlow<Boolean> = _isLoggingOut.asStateFlow()

    private val _loggedOut = Channel<Unit>(Channel.CONFLATED)
    val loggedOut: Flow<Unit> = _loggedOut.receiveAsFlow()

    fun logout() {
        if (_isLoggingOut.value) return
        _isLoggingOut.value = true
        // isLoggingOut stays true, because the screen closes once logged out.
        ConnectionManager.logout(getApplication()) { _loggedOut.trySend(Unit) }
    }
}
