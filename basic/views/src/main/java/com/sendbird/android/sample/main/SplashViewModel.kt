package com.sendbird.android.sample.main

import androidx.lifecycle.ViewModel
import com.sendbird.android.sample.utils.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SplashViewModel : ViewModel() {

    private val _isReady = MutableStateFlow(false)

    /** True once the saved user has been connected, whether it succeeded or not, or there is no saved user. */
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    val isLoggedIn: Boolean get() = ConnectionManager.isLoggedIn

    init {
        if (ConnectionManager.isLoggedIn && AppPreferences.userId.isNotEmpty()) {
            ConnectionManager.connectSavedUser { _isReady.value = true }
        } else {
            _isReady.value = true
        }
    }
}
