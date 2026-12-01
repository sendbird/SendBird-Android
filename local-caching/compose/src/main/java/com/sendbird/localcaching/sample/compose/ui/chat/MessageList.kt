package com.sendbird.localcaching.sample.compose.ui.chat

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.data.UrlPreview
import com.sendbird.localcaching.sample.compose.ui.components.Avatar
import com.sendbird.localcaching.sample.compose.ui.components.ListLoadingFooter
import com.sendbird.localcaching.sample.compose.ui.components.LoadError
import com.sendbird.localcaching.sample.compose.ui.components.rememberDayText
import com.sendbird.localcaching.sample.compose.ui.components.rememberTimeText
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

/**
 * A reversed message list: index 0 is the newest message at the bottom.
 *
 * @param previousPageError why the last page of older messages failed to load, shown above them
 * with a retry button.
 * @param uploadProgress upload percentage by request ID, for file messages being sent.
 */
@Composable
fun MessageList(
    items: List<ChatItem>,
    listState: LazyListState,
    isLoadingPrevious: Boolean,
    previousPageError: String?,
    onRetryPreviousPage: () -> Unit,
    uploadProgress: Map<String, Int>,
    onMessageClick: (MessageItem) -> Unit,
    onMessageLongClick: (MessageItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        reverseLayout = true,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        // Passing only a spacing would drop reverseLayout's default Bottom alignment, so a short
        // conversation would stick to the top.
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
        modifier = modifier,
    ) {
        items(items, key = { it.key }, contentType = ::contentTypeOf) { item ->
            when (item) {
                is DateSeparatorItem -> DateSeparator(item.timestamp)
                is MessageItem -> when (item.kind) {
                    MessageItem.Kind.Admin -> AdminMessageRow(item)
                    else -> MessageRow(
                        item = item,
                        progress = uploadProgress[item.requestId],
                        onClick = if (item.isClickable) ({ onMessageClick(item) }) else null,
                        onLongClick = if (item.isLongClickable) ({ onMessageLongClick(item) }) else null,
                    )
                }
            }
        }
        // One item for both, so a failed page does not change the item count and OnNearEnd does not
        // load it again by itself.
        if (isLoadingPrevious || previousPageError != null) {
            item(key = "previous-page") {
                if (isLoadingPrevious || previousPageError == null) {
                    ListLoadingFooter()
                } else {
                    LoadError(previousPageError, onRetry = onRetryPreviousPage, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Text, file and admin messages lay out differently, so they are not reused for one another. */
private fun contentTypeOf(item: ChatItem): Any = when (item) {
    is DateSeparatorItem -> DateSeparatorItem::class
    is MessageItem -> item.kind
}

@Composable
private fun DateSeparator(timestamp: Long) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(
                rememberDayText(timestamp),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun AdminMessageRow(item: MessageItem) {
    Text(
        item.text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun MessageRow(
    item: MessageItem,
    progress: Int?,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (item.showSender) 8.dp else 0.dp)
            // A screen reader reads the sender, status and time as one item. The bubble stays a
            // separate item, because it carries the click actions.
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = if (item.isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!item.isMine) {
            if (item.showSender) {
                Avatar(item.senderProfileUrl, contentDescription = null, size = 32.dp)
            } else {
                Spacer(Modifier.width(32.dp))
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (item.isMine) Alignment.End else Alignment.Start) {
            if (!item.isMine && item.showSender) {
                Text(
                    item.senderName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                if (item.isMine) {
                    MessageMeta(item, Alignment.End)
                    Spacer(Modifier.width(6.dp))
                }
                Bubble(item, progress, onClick, onLongClick)
                if (!item.isMine) {
                    Spacer(Modifier.width(6.dp))
                    MessageMeta(item, Alignment.Start)
                }
            }
        }
    }
}

@Composable
private fun Bubble(item: MessageItem, progress: Int?, onClick: (() -> Unit)?, onLongClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val container = if (item.isMine) colors.primary else colors.surfaceContainerHighest
    val content = if (item.isMine) colors.onPrimary else colors.onSurface
    val longClickLabel = stringResource(R.string.more_options)
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = container,
        contentColor = content,
        modifier = Modifier
            .widthIn(max = 280.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(
                when {
                    onClick != null -> Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick,
                        onLongClickLabel = longClickLabel,
                    )
                    onLongClick != null -> Modifier.longClickable(longClickLabel, interactionSource, haptics) {
                        currentOnLongClick?.invoke()
                    }
                    else -> Modifier
                },
            ),
    ) {
        Column {
            when (item.kind) {
                MessageItem.Kind.File -> item.file?.let { FileContent(it) }
                else -> TextContent(item)
            }
            if (item.status == DeliveryStatus.Sending && progress != null) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    stringResource(R.string.upload_progress, progress),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                )
            }
        }
    }
}

/**
 * A long press without a click, which combinedClickable cannot leave out. Like combinedClickable,
 * it merges the bubble's content into one node that carries the action.
 *
 * @param onLongClick read when the press happens, so it should not change between presses.
 */
private fun Modifier.longClickable(
    label: String,
    interactionSource: MutableInteractionSource,
    haptics: HapticFeedback,
    onLongClick: () -> Unit,
): Modifier = this
    .indication(interactionSource, ripple())
    .pointerInput(interactionSource, haptics) {
        detectTapGestures(
            onPress = { offset ->
                val press = PressInteraction.Press(offset)
                interactionSource.emit(press)
                interactionSource.emit(if (tryAwaitRelease()) PressInteraction.Release(press) else PressInteraction.Cancel(press))
            },
            onLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongClick()
            },
        )
    }
    .semantics(mergeDescendants = true) {
        onLongClick(label) {
            onLongClick()
            true
        }
    }

@Composable
private fun TextContent(item: MessageItem) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(item.text, style = MaterialTheme.typography.bodyLarge)
        if (item.isEdited) {
            Text(stringResource(R.string.message_edited), style = MaterialTheme.typography.labelSmall)
        }
        item.urlPreview?.let { UrlPreviewCard(it) }
    }
}

@Composable
private fun UrlPreviewCard(preview: UrlPreview) {
    val uriHandler = LocalUriHandler.current
    Card(
        onClick = { runCatching { uriHandler.openUri(preview.url) } },
        enabled = preview.url.isNotBlank(),
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
    ) {
        if (preview.imageUrl.isNotBlank()) {
            AsyncImage(
                model = preview.imageUrl,
                contentDescription = stringResource(R.string.url_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(140.dp),
            )
        }
        Column(Modifier.padding(8.dp)) {
            if (preview.siteName.isNotBlank()) {
                Text(preview.siteName, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            Text(
                preview.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (preview.description.isNotBlank()) {
                Text(
                    preview.description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FileContent(file: FileInfo) {
    when {
        file.isImage -> AsyncImage(
            model = file.thumbnailUrl ?: file.url,
            contentDescription = stringResource(R.string.photo),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 220.dp, height = 180.dp),
        )
        file.isVideo -> Box(
            Modifier.size(width = 220.dp, height = 140.dp).background(MaterialTheme.colorScheme.scrim),
            contentAlignment = Alignment.Center,
        ) {
            if (file.thumbnailUrl != null) {
                AsyncImage(
                    model = file.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Icon(
                painterResource(R.drawable.ic_play_circle),
                contentDescription = stringResource(R.string.video_thumbnail),
                tint = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.size(48.dp),
            )
        }
        else -> Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_insert_drive_file), contentDescription = stringResource(R.string.file_icon))
            Spacer(Modifier.width(8.dp))
            Column {
                Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    Formatter.formatShortFileSize(LocalContext.current, file.size.toLong()),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun MessageMeta(item: MessageItem, alignment: Alignment.Horizontal) {
    Column(horizontalAlignment = alignment) {
        val status = when (item.status) {
            DeliveryStatus.Sending -> stringResource(R.string.message_sending)
            DeliveryStatus.Failed -> stringResource(R.string.message_failed)
            DeliveryStatus.Sent -> stringResource(R.string.message_sent)
            DeliveryStatus.Delivered -> stringResource(R.string.message_delivered)
            DeliveryStatus.Read -> stringResource(R.string.message_read)
            DeliveryStatus.None -> null
        }
        if (item.status == DeliveryStatus.Failed) {
            Icon(
                painterResource(R.drawable.ic_error_outline),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
            )
        }
        if (status != null) {
            Text(
                status,
                style = MaterialTheme.typography.labelSmall,
                color = if (item.status == DeliveryStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (item.status != DeliveryStatus.Sending && item.status != DeliveryStatus.Failed) {
            Text(
                rememberTimeText(item.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun MessageListPreview() {
    SampleTheme {
        Surface {
            MessageList(
                items = PreviewChatItems,
                listState = rememberLazyListState(),
                isLoadingPrevious = false,
                previousPageError = null,
                onRetryPreviousPage = {},
                uploadProgress = PreviewUploadProgress,
                onMessageClick = {},
                onMessageLongClick = {},
            )
        }
    }
}
