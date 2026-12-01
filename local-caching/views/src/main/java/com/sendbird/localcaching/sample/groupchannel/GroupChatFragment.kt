package com.sendbird.localcaching.sample.groupchannel

import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.databinding.FragmentGroupChatBinding
import com.sendbird.localcaching.sample.main.ConnectionManager
import com.sendbird.localcaching.sample.utils.FileMessageOpener
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.doOnNextHeightChange
import com.sendbird.localcaching.sample.utils.isKeyboardVisible
import com.sendbird.localcaching.sample.utils.setActionBarTitle
import com.sendbird.localcaching.sample.utils.showKeyboard
import com.sendbird.localcaching.sample.utils.showToast
import com.sendbird.localcaching.sample.widget.AlertDialogFragment
import com.sendbird.localcaching.sample.widget.UrlPreviewViews

class GroupChatFragment : Fragment() {

    private val viewModel: GroupChatViewModel by viewModels()

    private var binding: FragmentGroupChatBinding? = null

    private val fileMessageOpener = FileMessageOpener(this)

    // Removes the scroll that startEditing() waits to run once the keyboard has resized the list.
    private var removeScrollOnResize: (() -> Unit)? = null

    // Leaves the edit state on back instead of leaving the chat.
    private val editBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            stopEditing()
        }
    }

    // Storage Access Framework picker. No storage permission is needed to read the picked file.
    private val openDocumentLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        ConnectionManager.keepConnectedInBackground(false)
        if (uri != null) viewModel.sendFile(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(this, editBackCallback)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentGroupChatBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = checkNotNull(binding)

        binding.edittextGroupChatMessage.doAfterTextChanged { text ->
            binding.buttonGroupChatSend.isEnabled = !text.isNullOrEmpty()
            viewModel.onInputChanged(!text.isNullOrEmpty())
        }
        binding.buttonGroupChatSend.isEnabled = !binding.edittextGroupChatMessage.text.isNullOrEmpty()
        binding.buttonGroupChatSend.setOnClickListener {
            val userInput = binding.edittextGroupChatMessage.text.toString()
            if (viewModel.state.value.isEditing) {
                viewModel.saveEditedMessage(userInput)
                binding.edittextGroupChatMessage.setText("")
            } else if (userInput.isNotEmpty()) {
                viewModel.sendUserMessage(userInput)
                binding.edittextGroupChatMessage.setText("")
            }
        }
        binding.buttonGroupChatUpload.setOnClickListener {
            ConnectionManager.keepConnectedInBackground(true)
            openDocumentLauncher.launch(arrayOf("*/*"))
        }
        binding.textGroupChatNewMessage.setOnClickListener { viewModel.onNewMessageNoticeClicked() }

        val adapter = GroupChatAdapter(onItemClick = ::onMessageClick, onItemLongClick = ::onMessageLongClick)
        val layoutManager = LinearLayoutManager(requireContext()).apply { reverseLayout = true }
        binding.recyclerGroupChat.layoutManager = layoutManager
        binding.recyclerGroupChat.adapter = adapter
        // onScrolled() is also called after a layout, so this loads more messages when the loaded
        // ones do not fill the screen.
        binding.recyclerGroupChat.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                viewModel.onListScrolled(
                    firstVisiblePosition = layoutManager.findFirstVisibleItemPosition(),
                    isLastItemVisible = layoutManager.findLastVisibleItemPosition() >= adapter.itemCount - 1,
                )
            }
        })

        requireActivity().addMenuProvider(ChatMenuProvider(), viewLifecycleOwner, Lifecycle.State.RESUMED)

        childFragmentManager.setFragmentResultListener(REQUEST_MESSAGE_OPTIONS, viewLifecycleOwner) { _, result ->
            val key = result.messageKey ?: return@setFragmentResultListener
            when (result.getInt(AlertDialogFragment.RESULT_WHICH)) {
                OPTION_EDIT -> startEditing(key)
                OPTION_DELETE -> viewModel.deleteMessage(key)
            }
        }
        childFragmentManager.setFragmentResultListener(REQUEST_RETRY, viewLifecycleOwner) { _, result ->
            val key = result.messageKey ?: return@setFragmentResultListener
            when (result.getInt(AlertDialogFragment.RESULT_WHICH)) {
                DialogInterface.BUTTON_POSITIVE -> viewModel.resendMessage(key)
                DialogInterface.BUTTON_NEGATIVE -> viewModel.removeFailedMessage(key)
            }
        }

        var handledScrollRequestId = -1L
        viewLifecycleOwner.collectWhileStarted(viewModel.state) { state ->
            state.title?.let(::setActionBarTitle)
            // Scrolls once the rows of these items are in the list.
            adapter.submitList(state.items) {
                val request = state.scrollRequest ?: return@submitList
                if (request.id <= handledScrollRequestId) return@submitList
                handledScrollRequestId = request.id
                val position = adapter.currentList.indexOfFirst { it.key == request.key }
                if (request.key != null && position >= 0) {
                    layoutManager.scrollToPositionWithOffset(position, binding.recyclerGroupChat.height / 2)
                } else {
                    layoutManager.scrollToPosition(0)
                }
                viewModel.onScrollRequestHandled(request)
            }
            showTypingUsers(state.typingUsers)

            binding.textGroupChatNewMessage.isVisible = state.newMessageFrom != null
            state.newMessageFrom?.let { binding.textGroupChatNewMessage.text = getString(R.string.new_message_from, it) }

            editBackCallback.isEnabled = state.isEditing
            if (!state.isEditing) cancelScrollOnResize()
            binding.buttonGroupChatUpload.isVisible = !state.isEditing
            binding.buttonGroupChatSend.setText(if (state.isEditing) R.string.save else R.string.send)
        }
        viewLifecycleOwner.collectWhileStarted(viewModel.toasts) { toast ->
            requireContext().showToast(toast.text, if (toast.isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT)
        }
        viewLifecycleOwner.collectWhileStarted(viewModel.closed) { reason ->
            val text = when (reason) {
                GroupChatCloseReason.LoadFailed -> R.string.loading_channel_failed
                GroupChatCloseReason.ChannelUnavailable -> R.string.channel_deleted
            }
            requireContext().showToast(getString(text))
            parentFragmentManager.popBackStack()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onScreenResumed()
    }

    override fun onPause() {
        viewModel.onScreenPaused()
        super.onPause()
    }

    override fun onDestroyView() {
        cancelScrollOnResize()
        binding = null
        super.onDestroyView()
    }

    private fun showTypingUsers(typingUsers: List<String>) {
        val binding = binding ?: return
        binding.layoutGroupChatCurrentEvent.isVisible = typingUsers.isNotEmpty()
        binding.textGroupChatCurrentEvent.text = when (typingUsers.size) {
            0 -> return
            1 -> getString(R.string.user_typing, typingUsers[0])
            2 -> getString(R.string.two_users_typing, typingUsers[0], typingUsers[1])
            else -> getString(R.string.users_typing)
        }
    }

    private fun onMessageClick(item: GroupChatItem) {
        when {
            item.isFailed -> showRetryDialog(item)
            item.isUnsent -> Unit
            item.type == GroupChatItem.Type.USER_ME || item.type == GroupChatItem.Type.USER_OTHER ->
                UrlPreviewViews.open(requireActivity(), item.urlPreview)
            else -> fileMessageOpener.open(item.fileUrl, item.fileName, item.fileType)
        }
    }

    private fun onMessageLongClick(item: GroupChatItem) {
        if (!item.isMine || item.isUnsent) return
        AlertDialogFragment.show(
            childFragmentManager,
            REQUEST_MESSAGE_OPTIONS,
            items = arrayOf(getString(R.string.edit_message), getString(R.string.delete_message_option)),
            extras = Bundle().apply { putString(EXTRA_MESSAGE_KEY, item.key) },
        )
    }

    private fun showRetryDialog(item: GroupChatItem) {
        AlertDialogFragment.show(
            childFragmentManager,
            REQUEST_RETRY,
            message = getString(if (item.isResendable) R.string.retry_message else R.string.message_cannot_be_resent),
            positiveButton = if (item.isResendable) getString(R.string.resend_message) else null,
            negativeButton = getString(R.string.delete_message),
            extras = Bundle().apply { putString(EXTRA_MESSAGE_KEY, item.key) },
        )
    }

    private fun startEditing(key: String) {
        val binding = binding ?: return
        val item = viewModel.state.value.items.firstOrNull { it.key == key } ?: return
        // Before the text changes, so that the change does not start a typing event.
        viewModel.startEditing(key)

        val input = binding.edittextGroupChatMessage
        input.setText(item.text)
        if (item.text.isNotEmpty()) input.setSelection(0, item.text.length)
        // The keyboard shrinks the list, which can move the message out of sight.
        cancelScrollOnResize()
        if (input.isKeyboardVisible) {
            scrollToMessage(key)
        } else {
            removeScrollOnResize = binding.recyclerGroupChat.doOnNextHeightChange { scrollToMessage(key) }
        }
        requireActivity().showKeyboard(input)
    }

    private fun cancelScrollOnResize() {
        removeScrollOnResize?.invoke()
        removeScrollOnResize = null
    }

    /** Looks the row up when scrolling, because rows may have been added since the message was picked. */
    private fun scrollToMessage(key: String) {
        val position = viewModel.state.value.items.indexOfFirst { it.key == key }
        if (position >= 0) binding?.recyclerGroupChat?.scrollToPosition(position)
    }

    private fun stopEditing() {
        viewModel.stopEditing()
        binding?.edittextGroupChatMessage?.setText("")
    }

    private inner class ChatMenuProvider : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menuInflater.inflate(R.menu.menu_group_chat, menu)
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
            R.id.action_group_channel_invite -> {
                startActivity(InviteMemberActivity.newIntent(requireContext(), viewModel.channelUrl))
                true
            }
            R.id.action_group_channel_view_members -> {
                startActivity(MemberListActivity.newIntent(requireContext(), viewModel.channelUrl))
                true
            }
            else -> false
        }
    }

    companion object {
        private const val REQUEST_MESSAGE_OPTIONS = "messageOptions"
        private const val REQUEST_RETRY = "retry"
        private const val EXTRA_MESSAGE_KEY = "messageKey"

        // Positions of the items in onMessageLongClick().
        private const val OPTION_EDIT = 0
        private const val OPTION_DELETE = 1

        private val Bundle.messageKey: String?
            get() = getBundle(AlertDialogFragment.RESULT_EXTRAS)?.getString(EXTRA_MESSAGE_KEY)

        fun newInstance(channelUrl: String): GroupChatFragment = GroupChatFragment().apply {
            arguments = Bundle().apply { putString(GroupChatViewModel.KEY_CHANNEL_URL, channelUrl) }
        }
    }
}
