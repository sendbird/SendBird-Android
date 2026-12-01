package com.sendbird.localcaching.sample.compose.data

import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.BaseChannel
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.collection.CollectionEventSource
import com.sendbird.android.collection.GroupChannelCollection
import com.sendbird.android.collection.GroupChannelContext
import com.sendbird.android.collection.MessageCollection
import com.sendbird.android.collection.MessageContext
import com.sendbird.android.handler.ConnectionHandler
import com.sendbird.android.handler.GroupChannelCollectionHandler
import com.sendbird.android.handler.GroupChannelHandler
import com.sendbird.android.handler.MessageCollectionHandler
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.SendingStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

// sendbird-chat-ktx has no Flow version of the collection, channel or connection handlers, so these
// small adapters wrap the core callback interfaces with callbackFlow.
// The handler is removed when the collector is cancelled.

/** Emits once for every change in this collection. Read `channelList` for the new state. */
fun GroupChannelCollection.changes(): Flow<Unit> = callbackFlow {
    groupChannelCollectionHandler = object : GroupChannelCollectionHandler {
        override fun onChannelsAdded(context: GroupChannelContext, channels: List<GroupChannel>) {
            trySend(Unit)
        }

        override fun onChannelsUpdated(context: GroupChannelContext, channels: List<GroupChannel>) {
            trySend(Unit)
        }

        override fun onChannelsDeleted(context: GroupChannelContext, deletedChannelUrls: List<String>) {
            trySend(Unit)
        }
    }
    awaitClose { groupChannelCollectionHandler = null }
}

sealed interface MessageCollectionEvent {
    data class MessagesChanged(
        val change: Change,
        val source: CollectionEventSource,
        /** All messages of one event have the same sending status. */
        val status: SendingStatus,
        val messages: List<BaseMessage>,
    ) : MessageCollectionEvent

    data class ChannelUpdated(val source: CollectionEventSource) : MessageCollectionEvent
    data object ChannelDeleted : MessageCollectionEvent
    data object HugeGapDetected : MessageCollectionEvent

    enum class Change { Added, Updated, Deleted }
}

/** Every event of this collection. Read the collection's message lists for the new state. */
fun MessageCollection.events(): Flow<MessageCollectionEvent> = callbackFlow {
    fun changed(change: MessageCollectionEvent.Change, context: MessageContext, messages: List<BaseMessage>) {
        trySend(
            MessageCollectionEvent.MessagesChanged(
                change,
                context.collectionEventSource,
                context.messagesSendingStatus,
                messages,
            ),
        )
    }

    messageCollectionHandler = object : MessageCollectionHandler {
        override fun onMessagesAdded(context: MessageContext, channel: GroupChannel, messages: List<BaseMessage>) {
            changed(MessageCollectionEvent.Change.Added, context, messages)
        }

        override fun onMessagesUpdated(context: MessageContext, channel: GroupChannel, messages: List<BaseMessage>) {
            changed(MessageCollectionEvent.Change.Updated, context, messages)
        }

        override fun onMessagesDeleted(context: MessageContext, channel: GroupChannel, messages: List<BaseMessage>) {
            changed(MessageCollectionEvent.Change.Deleted, context, messages)
        }

        override fun onChannelUpdated(context: GroupChannelContext, channel: GroupChannel) {
            trySend(MessageCollectionEvent.ChannelUpdated(context.collectionEventSource))
        }

        override fun onChannelDeleted(context: GroupChannelContext, channelUrl: String) {
            trySend(MessageCollectionEvent.ChannelDeleted)
        }

        override fun onHugeGapDetected() {
            trySend(MessageCollectionEvent.HugeGapDetected)
        }
    }
    awaitClose { messageCollectionHandler = null }
}

/** The messages received in real time in one group channel, also those a collection does not add. */
fun receivedMessages(channelUrl: String): Flow<BaseMessage> = callbackFlow {
    val handlerId = "received-${UUID.randomUUID()}"
    SendbirdChat.addChannelHandler(handlerId, object : GroupChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) {
            if (channel.url == channelUrl) trySend(message)
        }
    })
    awaitClose { SendbirdChat.removeChannelHandler(handlerId) }
}

/** Emits each time the SDK connects again after it was disconnected, also after an offline start. */
fun reconnections(): Flow<Unit> = callbackFlow {
    val handlerId = "reconnect-${UUID.randomUUID()}"
    SendbirdChat.addConnectionHandler(handlerId, object : ConnectionHandler {
        override fun onConnected(userId: String) = Unit
        override fun onDisconnected(userId: String) = Unit
        override fun onReconnectStarted() = Unit
        override fun onReconnectFailed() = Unit
        override fun onReconnectSucceeded() {
            trySend(Unit)
        }
    })
    awaitClose { SendbirdChat.removeConnectionHandler(handlerId) }
}
