package com.sendbird.localcaching.sample.main

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.localcaching.sample.utils.AppPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class SplashViewModel : ViewModel() {

    private val _retryRequired = MutableStateFlow(false)
    val retryRequired = _retryRequired.asStateFlow()

    private val _isReady = MutableStateFlow(false)

    /** True once the saved user has logged in, whether it succeeded or not, or there is no saved user. */
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    val isMigrating: Flow<Boolean> = BaseApplication.initState.map { it == BaseApplication.InitState.MIGRATING }

    val isLoggedIn: Boolean get() = ConnectionManager.isLoggedIn

    init {
        viewModelScope.launch {
            BaseApplication.initState.first { it == BaseApplication.InitState.FINISHED }
            login()
        }
    }

    fun retry() {
        if (!_retryRequired.value) return
        _retryRequired.value = false
        login()
    }

    private fun login() {
        val userId = AppPreferences.userId
        if (!ConnectionManager.isLoggedIn || userId.isEmpty()) {
            _isReady.value = true
            return
        }

        ConnectionManager.loginSavedUser { result ->
            if (result is LoginResult.Failed) {
                // Nothing is cached for this user and the server could not be reached, or the
                // server rejected the user, in which case the SDK does not use the cached user.
                Log.e(TAG, "Login failed.", result.e)
                if (!ConnectionManager.isUserRefused(result)) {
                    _retryRequired.value = true
                    return@loginSavedUser
                }
                AppPreferences.connected = false
                AppPreferences.accessToken = null
            }
            _isReady.value = true
        }
    }

    private companion object {
        const val TAG = "SplashViewModel"
    }
}
