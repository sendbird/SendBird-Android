package com.sendbird.localcaching.sample.compose.ui.chat

import android.content.ClipData
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.components.ActionListDialog
import com.sendbird.localcaching.sample.compose.ui.components.DialogAction
import kotlinx.coroutines.launch

/** Show it only for an item with [MessageItem.hasActions]. */
@Composable
fun MessageActionsDialog(
    item: MessageItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val actions = buildList {
        if (item.canEdit) add(DialogAction(stringResource(R.string.edit), onEdit))
        if (item.canDelete) add(DialogAction(stringResource(R.string.delete), onDelete))
        if (item.canCopy) add(DialogAction(stringResource(R.string.copy), onCopy))
    }
    ActionListDialog(title = null, actions = actions, onDismiss = onDismiss)
}

@Composable
fun FailedMessageDialog(item: MessageItem, onResend: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val delete = DialogAction(stringResource(R.string.delete), onDelete)
    if (item.isResendable) {
        ActionListDialog(
            title = stringResource(R.string.failed_message_title),
            actions = listOf(DialogAction(stringResource(R.string.resend), onResend), delete),
            onDismiss = onDismiss,
        )
    } else {
        ActionListDialog(
            title = stringResource(R.string.failed_message_not_resendable),
            actions = listOf(delete),
            onDismiss = onDismiss,
        )
    }
}

/**
 * Copies text to the clipboard in the caller's scope. Call it from the screen, not from a dialog,
 * because the dialog leaves the composition, and cancels its scope, as soon as an action is chosen.
 */
@Composable
fun rememberTextCopier(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    return remember(clipboard, scope) {
        { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("message", text))) } }
    }
}

class AttachmentPickers(val pickMedia: () -> Unit, val pickFile: () -> Unit)

@Composable
fun rememberAttachmentPickers(onPicked: (Uri) -> Unit): AttachmentPickers {
    val media = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(onPicked)
    }
    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onPicked)
    }
    return remember(media, document) {
        AttachmentPickers(
            pickMedia = { media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
            pickFile = { document.launch(arrayOf("*/*")) },
        )
    }
}

@Composable
fun rememberFileOpener(
    onOpenPhoto: (url: String, title: String) -> Unit,
    onOpenVideo: (url: String, title: String) -> Unit,
): (FileInfo) -> Unit {
    val uriHandler = LocalUriHandler.current
    val currentOnOpenPhoto by rememberUpdatedState(onOpenPhoto)
    val currentOnOpenVideo by rememberUpdatedState(onOpenVideo)
    return remember(uriHandler) {
        { file ->
            when {
                file.url.isBlank() -> Unit
                file.isImage -> currentOnOpenPhoto(file.url, file.name)
                file.isVideo -> currentOnOpenVideo(file.url, file.name)
                else -> runCatching { uriHandler.openUri(file.url) }
            }
        }
    }
}
