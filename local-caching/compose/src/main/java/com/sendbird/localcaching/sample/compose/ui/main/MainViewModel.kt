package com.sendbird.localcaching.sample.compose.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.localcaching.sample.compose.data.AppPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(private val preferences: AppPreferences) : ViewModel() {

    /** False until the saved settings are read, so the request never starts before that. */
    val shouldRequestNotificationPermission: StateFlow<Boolean> = preferences.settings
        .map { !it.notificationPermissionRequested }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = false)

    fun onNotificationPermissionRequested() {
        viewModelScope.launch { preferences.setNotificationPermissionRequested() }
    }
}
