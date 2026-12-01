package com.sendbird.android.sample.openchannel

import android.content.DialogInterface
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.sendbird.android.sample.R
import com.sendbird.android.sample.databinding.FragmentOpenChatBinding
import com.sendbird.android.sample.main.ConnectionManager
import com.sendbird.android.sample.utils.FileMessageOpener
import com.sendbird.android.sample.utils.collectWhileStarted
import com.sendbird.android.sample.utils.doOnNextHeightChange
import com.sendbird.android.sample.utils.doOnScrolledToEnd
import com.sendbird.android.sample.utils.isKeyboardVisible
import com.sendbird.android.sample.utils.setActionBarTitle
import com.sendbird.android.sample.utils.showKeyboard
import com.sendbird.android.sample.utils.showToast
import com.sendbird.android.sample.utils.stayAtStartOnInsert
import com.sendbird.android.sample.widget.AlertDialogFragment
import com.sendbird.android.sample.widget.UrlPreviewViews

class OpenChatFragment : Fragment() {

    private val viewModel: OpenChatViewModel by viewModels()

    private var binding: FragmentOpenChatBinding? = null

    private val fileMessageOpener = FileMessageOpener(this)

    // Removes the scroll that startEditing() waits to run once the keyboard has resized the list.
    private var removeScrollOnResize: (() -> Unit)? = null

    // Leaves the edit state on back instead of leaving the chat.
    private val editBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            stopEditing()
        }
    }

    // The system photo picker does not need any storage permission.
    private val pickMediaLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        ConnectionManager.keepConnectedInBackground(false)
        if (uri != null) showUploadConfirmDialog(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(this, editBackCallback)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentOpenChatBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = checkNotNull(binding)

        val adapter = OpenChatAdapter(onItemClick = ::onMessageClick, onItemLongClick = ::onMessageLongClick)
        binding.recyclerOpenChannelChat.layoutManager = LinearLayoutManager(requireContext()).apply { reverseLayout = true }
        binding.recyclerOpenChannelChat.adapter = adapter
        binding.recyclerOpenChannelChat.doOnScrolledToEnd(viewModel::loadPreviousMessages)
        binding.recyclerOpenChannelChat.stayAtStartOnInsert()

        binding.edittextChatMessage.doAfterTextChanged { binding.buttonOpenChannelChatSend.isEnabled = !it.isNullOrEmpty() }
        binding.buttonOpenChannelChatSend.isEnabled = !binding.edittextChatMessage.text.isNullOrEmpty()
        binding.buttonOpenChannelChatSend.setOnClickListener {
            val userInput = binding.edittextChatMessage.text.toString()
            if (viewModel.state.value.isEditing) {
                viewModel.saveEditedMessage(userInput)
                binding.edittextChatMessage.setText("")
            } else if (userInput.isNotEmpty()) {
                viewModel.sendUserMessage(userInput)
                binding.edittextChatMessage.setText("")
            }
        }
        binding.buttonOpenChannelChatUpload.setOnClickListener {
            ConnectionManager.keepConnectedInBackground(true)
            pickMediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }

        requireActivity().addMenuProvider(ChatMenuProvider(), viewLifecycleOwner, Lifecycle.State.RESUMED)

        childFragmentManager.setFragmentResultListener(REQUEST_MESSAGE_OPTIONS, viewLifecycleOwner) { _, result ->
            val messageId = result.dialogExtras?.getLong(EXTRA_MESSAGE_ID) ?: return@setFragmentResultListener
            when (result.getInt(AlertDialogFragment.RESULT_WHICH)) {
                OPTION_EDIT -> startEditing(messageId)
                OPTION_DELETE -> viewModel.deleteMessage(messageId)
            }
        }
        childFragmentManager.setFragmentResultListener(REQUEST_UPLOAD, viewLifecycleOwner) { _, result ->
            val uri = result.dialogExtras?.getString(EXTRA_URI) ?: return@setFragmentResultListener
            if (result.getInt(AlertDialogFragment.RESULT_WHICH) == DialogInterface.BUTTON_POSITIVE) viewModel.sendFile(uri.toUri())
        }

        viewLifecycleOwner.collectWhileStarted(viewModel.state) { state ->
            state.title?.let(::setActionBarTitle)
            adapter.submitList(state.items)

            editBackCallback.isEnabled = state.isEditing
            if (!state.isEditing) cancelScrollOnResize()
            binding.buttonOpenChannelChatUpload.isVisible = !state.isEditing
            binding.buttonOpenChannelChatSend.setText(if (state.isEditing) R.string.save else R.string.send)
        }
        viewLifecycleOwner.collectWhileStarted(viewModel.toasts) { toast ->
            requireContext().showToast(toast.text, if (toast.isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT)
        }
    }

    override fun onDestroyView() {
        cancelScrollOnResize()
        binding = null
        super.onDestroyView()
    }

    private fun onMessageClick(item: OpenChatItem) {
        when (item.type) {
            OpenChatItem.Type.USER -> UrlPreviewViews.open(requireActivity(), item.urlPreview)
            OpenChatItem.Type.FILE -> item.file?.let { fileMessageOpener.open(it.url, it.name, it.type) }
            OpenChatItem.Type.ADMIN -> Unit
        }
    }

    private fun onMessageLongClick(item: OpenChatItem) {
        if (!item.isMine) return
        AlertDialogFragment.show(
            childFragmentManager,
            REQUEST_MESSAGE_OPTIONS,
            items = arrayOf(getString(R.string.edit_message), getString(R.string.delete_message_option)),
            extras = Bundle().apply { putLong(EXTRA_MESSAGE_ID, item.messageId) },
        )
    }

    private fun showUploadConfirmDialog(uri: Uri) {
        AlertDialogFragment.show(
            childFragmentManager,
            REQUEST_UPLOAD,
            message = getString(R.string.upload_file_confirm),
            positiveButton = getString(R.string.upload),
            negativeButton = getString(R.string.cancel),
            extras = Bundle().apply { putString(EXTRA_URI, uri.toString()) },
        )
    }

    private fun startEditing(messageId: Long) {
        val binding = binding ?: return
        val item = viewModel.state.value.items.firstOrNull { it.messageId == messageId } ?: return
        viewModel.startEditing(messageId)

        val input = binding.edittextChatMessage
        input.setText(item.text)
        if (item.text.isNotEmpty()) input.setSelection(0, item.text.length)
        // The keyboard shrinks the list, which can move the message out of sight.
        cancelScrollOnResize()
        if (input.isKeyboardVisible) {
            scrollToMessage(messageId)
        } else {
            removeScrollOnResize = binding.recyclerOpenChannelChat.doOnNextHeightChange { scrollToMessage(messageId) }
        }
        requireActivity().showKeyboard(input)
    }

    private fun cancelScrollOnResize() {
        removeScrollOnResize?.invoke()
        removeScrollOnResize = null
    }

    /** Looks the row up when scrolling, because rows may have been added since the message was picked. */
    private fun scrollToMessage(messageId: Long) {
        val position = viewModel.state.value.items.indexOfFirst { it.messageId == messageId }
        if (position >= 0) binding?.recyclerOpenChannelChat?.scrollToPosition(position)
    }

    private fun stopEditing() {
        viewModel.stopEditing()
        binding?.edittextChatMessage?.setText("")
    }

    private inner class ChatMenuProvider : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menuInflater.inflate(R.menu.menu_open_chat, menu)
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
            if (menuItem.itemId != R.id.action_open_chat_view_participants) return false
            startActivity(ParticipantListActivity.newIntent(requireContext(), viewModel.channelUrl))
            return true
        }
    }

    companion object {
        private const val REQUEST_MESSAGE_OPTIONS = "messageOptions"
        private const val REQUEST_UPLOAD = "upload"
        private const val EXTRA_MESSAGE_ID = "messageId"
        private const val EXTRA_URI = "uri"

        // Positions of the items in onMessageLongClick().
        private const val OPTION_EDIT = 0
        private const val OPTION_DELETE = 1

        private val Bundle.dialogExtras: Bundle?
            get() = getBundle(AlertDialogFragment.RESULT_EXTRAS)

        fun newInstance(channelUrl: String): OpenChatFragment = OpenChatFragment().apply {
            arguments = Bundle().apply { putString(OpenChatViewModel.KEY_CHANNEL_URL, channelUrl) }
        }
    }
}
