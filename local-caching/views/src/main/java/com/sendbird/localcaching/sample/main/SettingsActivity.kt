package com.sendbird.localcaching.sample.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.CompoundButton
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.google.android.material.snackbar.Snackbar
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.databinding.ActivitySettingsBinding
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.formatMinutesOfDay
import com.sendbird.localcaching.sample.utils.hideKeyboard
import com.sendbird.localcaching.sample.utils.loadRoundImage
import com.sendbird.localcaching.sample.utils.setCheckedSilently
import com.sendbird.localcaching.sample.utils.setUpActionBar
import com.sendbird.localcaching.sample.utils.setUpEdgeToEdge
import com.sendbird.localcaching.sample.utils.showKeyboard
import com.sendbird.localcaching.sample.utils.showToast
import com.sendbird.localcaching.sample.widget.AlertDialogFragment
import com.sendbird.localcaching.sample.widget.TimePickerDialogFragment
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class SettingsActivity : AppCompatActivity() {

    private val viewModel: SettingsViewModel by viewModels()

    private lateinit var binding: ActivitySettingsBinding

    private val notificationsListener = CompoundButton.OnCheckedChangeListener { _, checked -> viewModel.setNotifications(checked) }
    private val showPreviewsListener = CompoundButton.OnCheckedChangeListener { _, checked -> viewModel.setNotificationsShowPreviews(checked) }
    private val doNotDisturbListener = CompoundButton.OnCheckedChangeListener { _, checked -> viewModel.setDoNotDisturb(checked) }
    private val distinctListener = CompoundButton.OnCheckedChangeListener { _, checked -> viewModel.setGroupChannelDistinct(checked) }

    // The system photo picker does not need any storage permission.
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        ConnectionManager.keepConnectedInBackground(false)
        if (uri != null) viewModel.onProfileImagePicked(uri)
    }

    // The camera app writes into a file shared through FileProvider, so no permission is needed either.
    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        ConnectionManager.keepConnectedInBackground(false)
        viewModel.onPhotoTaken(success)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarSettings, R.drawable.ic_window_close_white_24_dp, R.string.close)

        binding.linearLayoutBlockedMembersList.setOnClickListener {
            startActivity(Intent(this, BlockedMembersListActivity::class.java))
        }
        binding.imageViewProfile.setOnClickListener { showSetProfileOptionsDialog() }

        binding.editTextNickname.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            saveNickname()
            true
        }
        binding.buttonSaveNickname.setOnClickListener {
            if (binding.editTextNickname.isEnabled) saveNickname() else startEditingNickname()
        }

        binding.linearLayoutNotificationsDoNotDisturbFrom.setOnClickListener { pickDoNotDisturbTime(REQUEST_DO_NOT_DISTURB_FROM) }
        binding.linearLayoutNotificationsDoNotDisturbTo.setOnClickListener { pickDoNotDisturbTime(REQUEST_DO_NOT_DISTURB_TO) }

        supportFragmentManager.setFragmentResultListener(REQUEST_PROFILE_OPTIONS, this) { _, result ->
            when (result.getInt(AlertDialogFragment.RESULT_WHICH)) {
                OPTION_UPLOAD_PHOTO -> requestMedia()
                OPTION_TAKE_PHOTO -> viewModel.takePhoto()
            }
        }
        for (requestKey in listOf(REQUEST_DO_NOT_DISTURB_FROM, REQUEST_DO_NOT_DISTURB_TO)) {
            supportFragmentManager.setFragmentResultListener(requestKey, this) { _, result ->
                val minutes = result.getInt(TimePickerDialogFragment.RESULT_MINUTES)
                viewModel.setDoNotDisturbTime(from = requestKey == REQUEST_DO_NOT_DISTURB_FROM, minutes)
            }
        }

        collectWhileStarted(viewModel.state, ::render)
        collectWhileStarted(viewModel.state.map { it.profileUrl }.distinctUntilChanged()) { profileUrl ->
            if (profileUrl.isNotEmpty()) binding.imageViewProfile.loadRoundImage(profileUrl)
        }
        collectWhileStarted(viewModel.events) { event ->
            when (event) {
                is SettingsEvent.ShowToast -> showToast(event.text)
                is SettingsEvent.ShowSnackbar -> showSnackbar(event.text)
                is SettingsEvent.TakePhoto -> takePhoto(event.photoUri)
            }
        }
    }

    private fun render(state: SettingsUiState) = with(binding) {
        setNicknameEditable(state.isEditingNickname)
        buttonSaveNickname.setText(if (state.isEditingNickname) R.string.save else R.string.edit)
        buttonSaveNickname.isEnabled = !state.isSavingNickname
        if (!state.isEditingNickname && editTextNickname.text.toString() != state.nickname) {
            editTextNickname.setText(state.nickname)
        }

        switchNotifications.setCheckedSilently(state.isNotificationsChecked, notificationsListener)
        switchNotifications.isEnabled = state.isNotificationsSwitchEnabled
        linearLayoutNotifications.isVisible = state.notifications
        switchNotificationsShowPreviews.setCheckedSilently(state.notificationsShowPreviews, showPreviewsListener)

        switchNotificationsDoNotDisturb.setCheckedSilently(state.isDoNotDisturbChecked, doNotDisturbListener)
        switchNotificationsDoNotDisturb.isEnabled = state.isDoNotDisturbSwitchEnabled
        linearLayoutDoNotDisturb.isVisible = state.doNotDisturb
        textViewNotificationsDoNotDisturbFrom.text = formatMinutesOfDay(this@SettingsActivity, state.doNotDisturbRange.fromMinutes)
        textViewNotificationsDoNotDisturbTo.text = formatMinutesOfDay(this@SettingsActivity, state.doNotDisturbRange.toMinutes)

        checkboxMakeGroupChannelDistinct.setCheckedSilently(state.groupChannelDistinct, distinctListener)
    }

    private fun pickDoNotDisturbTime(requestKey: String) {
        val range = viewModel.state.value.doNotDisturbRange
        val minutes = if (requestKey == REQUEST_DO_NOT_DISTURB_FROM) range.fromMinutes else range.toMinutes
        TimePickerDialogFragment.show(supportFragmentManager, requestKey, minutes)
    }

    private fun showSetProfileOptionsDialog() {
        AlertDialogFragment.show(
            supportFragmentManager,
            REQUEST_PROFILE_OPTIONS,
            title = getString(R.string.set_profile_image),
            items = arrayOf(getString(R.string.upload_photo), getString(R.string.take_photo)),
        )
    }

    private fun requestMedia() {
        ConnectionManager.keepConnectedInBackground(true)
        pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun takePhoto(photoUri: Uri) {
        ConnectionManager.keepConnectedInBackground(true)
        try {
            takePictureLauncher.launch(photoUri)
        } catch (e: ActivityNotFoundException) {
            ConnectionManager.keepConnectedInBackground(false)
            showSnackbar(getString(R.string.no_camera_app))
        }
    }

    private fun startEditingNickname() {
        viewModel.startEditingNickname()
        setNicknameEditable(true)
        val text = binding.editTextNickname.text
        if (!text.isNullOrEmpty()) binding.editTextNickname.setSelection(0, text.length)
        showKeyboard(binding.editTextNickname)
    }

    private fun saveNickname() {
        hideKeyboard(binding.editTextNickname)
        viewModel.saveNickname(binding.editTextNickname.text.toString())
    }

    private fun setNicknameEditable(editable: Boolean) = with(binding.editTextNickname) {
        isEnabled = editable
        isFocusable = editable
        isFocusableInTouchMode = editable
    }

    private fun showSnackbar(text: String) {
        Snackbar.make(binding.layoutSettings, text, Snackbar.LENGTH_SHORT).show()
    }

    private companion object {
        const val REQUEST_PROFILE_OPTIONS = "profileOptions"
        const val REQUEST_DO_NOT_DISTURB_FROM = "doNotDisturbFrom"
        const val REQUEST_DO_NOT_DISTURB_TO = "doNotDisturbTo"

        // Positions of the items in showSetProfileOptionsDialog().
        const val OPTION_UPLOAD_PHOTO = 0
        const val OPTION_TAKE_PHOTO = 1
    }
}
