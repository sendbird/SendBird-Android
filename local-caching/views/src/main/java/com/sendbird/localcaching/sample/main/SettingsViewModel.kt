package com.sendbird.localcaching.sample.main

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.params.UserUpdateParams
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.utils.AppPreferences
import com.sendbird.localcaching.sample.utils.DoNotDisturbRange
import com.sendbird.localcaching.sample.utils.UploadCopies
import com.sendbird.localcaching.sample.utils.createTempImageFile
import com.sendbird.localcaching.sample.utils.fileProviderAuthority
import com.sendbird.localcaching.sample.utils.getDailyDoNotDisturb
import com.sendbird.localcaching.sample.utils.getPushNotificationsEnabled
import com.sendbird.localcaching.sample.utils.getString
import com.sendbird.localcaching.sample.utils.setDailyDoNotDisturb
import com.sendbird.localcaching.sample.utils.setPushNotificationsEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * The switches show what the user just picked, while the rows below them follow the saved value,
 * which changes only after the server accepted the change.
 */
data class SettingsUiState(
    val profileUrl: String,
    val nickname: String,
    val isEditingNickname: Boolean = false,
    val isSavingNickname: Boolean = false,
    val notifications: Boolean,
    val isNotificationsChecked: Boolean = notifications,
    /** Off until the server value has arrived, and while a change is being saved. */
    val isNotificationsSwitchEnabled: Boolean = false,
    val notificationsShowPreviews: Boolean,
    val doNotDisturb: Boolean,
    val isDoNotDisturbChecked: Boolean = doNotDisturb,
    val isDoNotDisturbSwitchEnabled: Boolean = true,
    val doNotDisturbRange: DoNotDisturbRange,
    val groupChannelDistinct: Boolean,
)

sealed interface SettingsEvent {
    data class ShowToast(val text: String) : SettingsEvent
    data class ShowSnackbar(val text: String) : SettingsEvent

    /** Asks the camera app to write a photo to [photoUri]. */
    data class TakePhoto(val photoUri: Uri) : SettingsEvent
}

class SettingsViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(
        SettingsUiState(
            profileUrl = SendbirdChat.currentUser?.profileUrl.orEmpty(),
            nickname = SendbirdChat.currentUser?.nickname.orEmpty(),
            notifications = AppPreferences.notifications,
            notificationsShowPreviews = AppPreferences.notificationsShowPreviews,
            doNotDisturb = AppPreferences.notificationsDoNotDisturb,
            doNotDisturbRange = AppPreferences.notificationsDoNotDisturbRange,
            groupChannelDistinct = AppPreferences.groupChannelDistinct,
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    init {
        loadNotifications()
        loadDoNotDisturb()
    }

    /**
     * Shows the user's push trigger option from the server. It is shared by all of the user's
     * devices, so the saved preference is only used until the server value arrives.
     */
    private fun loadNotifications() {
        getPushNotificationsEnabled { enabled, e ->
            if (e != null) {
                Log.e(TAG, "getPushTriggerOption() failed.", e)
                _state.update { it.copy(isNotificationsSwitchEnabled = true) }
                return@getPushNotificationsEnabled
            }
            AppPreferences.notifications = enabled
            _state.update {
                it.copy(notifications = enabled, isNotificationsChecked = enabled, isNotificationsSwitchEnabled = true)
            }
        }
    }

    /** The server is the source of truth for Do Not Disturb. */
    private fun loadDoNotDisturb() {
        getDailyDoNotDisturb { enabled, range, e ->
            if (e != null) {
                Log.e(TAG, "Loading Do Not Disturb failed.", e)
                return@getDailyDoNotDisturb
            }
            if (range != null) AppPreferences.notificationsDoNotDisturbRange = range
            AppPreferences.notificationsDoNotDisturb = enabled
            showSavedDoNotDisturb()
        }
    }

    /**
     * Turns push notifications on or off for the current user with the user-level push trigger option.
     * The push token stays registered, so turning notifications back on needs no token registration.
     */
    fun setNotifications(enable: Boolean) {
        _state.update { it.copy(isNotificationsChecked = enable, isNotificationsSwitchEnabled = false) }
        setPushNotificationsEnabled(enable) { e ->
            if (e != null) showToast(e)
            val enabled = if (e == null) enable else !enable
            AppPreferences.notifications = enabled
            _state.update {
                it.copy(notifications = enabled, isNotificationsChecked = enabled, isNotificationsSwitchEnabled = true)
            }
        }
    }

    fun setNotificationsShowPreviews(show: Boolean) {
        AppPreferences.notificationsShowPreviews = show
        _state.update { it.copy(notificationsShowPreviews = show) }
    }

    fun setDoNotDisturb(enabled: Boolean) {
        _state.update { it.copy(isDoNotDisturbChecked = enabled) }
        saveDoNotDisturb(enabled, AppPreferences.notificationsDoNotDisturbRange)
    }

    fun setDoNotDisturbTime(from: Boolean, minutes: Int) {
        val saved = AppPreferences.notificationsDoNotDisturbRange
        val range = if (from) saved.copy(fromMinutes = minutes) else saved.copy(toMinutes = minutes)
        if (range != saved) saveDoNotDisturb(true, range)
    }

    /**
     * Applies the same range to every day of the week.
     * The preferences change only after the server accepted the change.
     */
    private fun saveDoNotDisturb(enabled: Boolean, range: DoNotDisturbRange) {
        _state.update { it.copy(isDoNotDisturbSwitchEnabled = false) }
        setDailyDoNotDisturb(enabled, range) { e ->
            if (e != null) {
                showToast(e)
            } else {
                AppPreferences.notificationsDoNotDisturb = enabled
                AppPreferences.notificationsDoNotDisturbRange = range
            }
            showSavedDoNotDisturb()
        }
    }

    private fun showSavedDoNotDisturb() {
        val enabled = AppPreferences.notificationsDoNotDisturb
        _state.update {
            it.copy(
                doNotDisturb = enabled,
                isDoNotDisturbChecked = enabled,
                isDoNotDisturbSwitchEnabled = true,
                doNotDisturbRange = AppPreferences.notificationsDoNotDisturbRange,
            )
        }
    }

    fun setGroupChannelDistinct(distinct: Boolean) {
        AppPreferences.groupChannelDistinct = distinct
        _state.update { it.copy(groupChannelDistinct = distinct) }
    }

    fun startEditingNickname() {
        _state.update { it.copy(isEditingNickname = true) }
    }

    fun saveNickname(input: String) {
        val savedNickname = SendbirdChat.currentUser?.nickname.orEmpty()
        val nickname = input.trim()
        if (nickname.isEmpty() || nickname == savedNickname) {
            _state.update { it.copy(isEditingNickname = false, nickname = savedNickname) }
            return
        }

        _state.update { it.copy(isEditingNickname = false, nickname = nickname, isSavingNickname = true) }
        val params = UserUpdateParams().apply { this.nickname = nickname }
        SendbirdChat.updateCurrentUserInfo(params) { e ->
            if (e != null) {
                _state.update { it.copy(nickname = savedNickname, isSavingNickname = false) }
                showUpdateError(e)
                return@updateCurrentUserInfo
            }
            AppPreferences.nickname = nickname
            _state.update { it.copy(isSavingNickname = false) }
        }
    }

    fun onProfileImagePicked(uri: Uri) {
        viewModelScope.launch {
            // Copies the picked image into an app directory so it can be uploaded as a file.
            val picked = UploadCopies.create(getApplication(), uri)
            if (picked == null) {
                _events.trySend(SettingsEvent.ShowToast(getString(R.string.extracting_file_information_failed)))
                return@launch
            }
            updateProfileImage(picked.file)
        }
    }

    /**
     * Creates the file the camera app writes the photo into, then sends [SettingsEvent.TakePhoto].
     * The path is kept in case this screen is recreated while the camera app is open.
     */
    fun takePhoto() {
        val context = getApplication<Application>()
        viewModelScope.launch {
            val file = try {
                withContext(Dispatchers.IO) { createTempImageFile(context) }
            } catch (e: IOException) {
                Log.e(TAG, "Creating a temp image file failed.", e)
                _events.trySend(SettingsEvent.ShowSnackbar(getString(R.string.creating_temp_image_file_failed)))
                return@launch
            }
            savedStateHandle[KEY_PHOTO_PATH] = file.absolutePath
            _events.trySend(SettingsEvent.TakePhoto(FileProvider.getUriForFile(context, context.fileProviderAuthority, file)))
        }
    }

    fun onPhotoTaken(success: Boolean) {
        val file = savedStateHandle.get<String>(KEY_PHOTO_PATH)?.let(::File) ?: return
        if (success && file.exists()) updateProfileImage(file)
    }

    private fun updateProfileImage(profileImage: File) {
        val params = UserUpdateParams().apply { profileImageFile = profileImage }
        SendbirdChat.updateCurrentUserInfo(params) { e ->
            // The app keeps picked files out of the cache directory for unsent messages, so this
            // copy is deleted here instead of being left for the system to clear.
            UploadCopies.delete(getApplication(), profileImage)
            if (e != null) {
                showUpdateError(e)
                return@updateCurrentUserInfo
            }
            _state.update { it.copy(profileUrl = SendbirdChat.currentUser?.profileUrl.orEmpty()) }
        }
    }

    private fun showUpdateError(e: SendbirdException) {
        showToast(e)
        _events.trySend(SettingsEvent.ShowSnackbar(getString(R.string.update_user_info_failed)))
    }

    private fun showToast(e: SendbirdException) {
        _events.trySend(SettingsEvent.ShowToast(getString(R.string.error_code_and_message_compact, e.code, e.message)))
    }

    private companion object {
        const val TAG = "SettingsViewModel"
        const val KEY_PHOTO_PATH = "photoPath"
    }
}
