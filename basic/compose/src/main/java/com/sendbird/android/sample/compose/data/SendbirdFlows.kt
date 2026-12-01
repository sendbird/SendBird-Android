package com.sendbird.android.sample.compose.data

import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.BaseChannel
import com.sendbird.android.channel.ChannelType
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.handler.ConnectionHandler
import com.sendbird.android.handler.GroupChannelHandler
import com.sendbird.android.handler.OpenChannelHandler
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.user.RestrictedUser
import com.sendbird.android.user.User
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

// sendbird-chat-ktx has no Flow version of the channel and connection handlers,
// so these small adapters wrap the core callback interfaces with callbackFlow.
// The handler is removed when the collector is cancelled.

sealed interface GroupChannelEvent {
    val channelUrl: String

    data class MessageReceived(val channel: GroupChannel, val message: BaseMessage) : GroupChannelEvent {
        override val channelUrl: String get() = channel.url
    }

    data class MessageUpdated(val channel: GroupChannel, val message: BaseMessage) : GroupChannelEvent {
        override val channelUrl: String get() = channel.url
    }

    data class MessageDeleted(override val channelUrl: String, val messageId: Long) : GroupChannelEvent

    /**
     * The channel changed in a way that can add it to the current user's channel list: a new last
     * message or unread count, a property change, or the current user joined or was invited.
     */
    data class ChannelChanged(val channel: GroupChannel) : GroupChannelEvent {
        override val channelUrl: String get() = channel.url
    }

    /** Typing users, read or delivery receipts, or another member changed. */
    data class ChannelUpdated(val channel: GroupChannel) : GroupChannelEvent {
        override val channelUrl: String get() = channel.url
    }

    /** The channel was deleted, or the current user left, declined the invitation or was banned. */
    data class ChannelRemoved(override val channelUrl: String) : GroupChannelEvent

    data class ChannelHidden(val channel: GroupChannel) : GroupChannelEvent {
        override val channelUrl: String get() = channel.url
    }
}

/** Events of every group channel of the current user. */
fun groupChannelEvents(): Flow<GroupChannelEvent> = callbackFlow {
    val handlerId = "group-channel-${UUID.randomUUID()}"
    fun isCurrentUser(user: User) = user.userId == SendbirdChat.currentUser?.userId
    fun membershipEvent(channel: GroupChannel, isCurrentUserMember: Boolean) =
        if (isCurrentUserMember) GroupChannelEvent.ChannelChanged(channel) else GroupChannelEvent.ChannelUpdated(channel)

    SendbirdChat.addChannelHandler(handlerId, object : GroupChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) {
            if (channel is GroupChannel) trySend(GroupChannelEvent.MessageReceived(channel, message))
        }

        override fun onMessageUpdated(channel: BaseChannel, message: BaseMessage) {
            if (channel is GroupChannel) trySend(GroupChannelEvent.MessageUpdated(channel, message))
        }

        override fun onMessageDeleted(channel: BaseChannel, msgId: Long) {
            if (channel is GroupChannel) trySend(GroupChannelEvent.MessageDeleted(channel.url, msgId))
        }

        override fun onChannelChanged(channel: BaseChannel) {
            if (channel is GroupChannel) trySend(GroupChannelEvent.ChannelChanged(channel))
        }

        override fun onTypingStatusUpdated(channel: GroupChannel) {
            trySend(GroupChannelEvent.ChannelUpdated(channel))
        }

        override fun onUserMarkedRead(channel: GroupChannel, userIds: List<String>) {
            trySend(GroupChannelEvent.ChannelUpdated(channel))
        }

        override fun onUserMarkedUnread(channel: GroupChannel, userIds: List<String>) {
            trySend(GroupChannelEvent.ChannelUpdated(channel))
        }

        override fun onDeliveryStatusUpdated(channel: GroupChannel) {
            trySend(GroupChannelEvent.ChannelUpdated(channel))
        }

        // Invitations and joins do not call onChannelChanged().
        override fun onUserReceivedInvitation(channel: GroupChannel, inviter: User?, invitees: List<User>) {
            trySend(membershipEvent(channel, invitees.any(::isCurrentUser)))
        }

        override fun onUserJoined(channel: GroupChannel, user: User) {
            trySend(membershipEvent(channel, isCurrentUser(user)))
        }

        override fun onUserDeclinedInvitation(channel: GroupChannel, inviter: User?, invitee: User) {
            trySend(if (isCurrentUser(invitee)) GroupChannelEvent.ChannelRemoved(channel.url) else GroupChannelEvent.ChannelUpdated(channel))
        }

        override fun onUserLeft(channel: GroupChannel, user: User) {
            trySend(if (isCurrentUser(user)) GroupChannelEvent.ChannelRemoved(channel.url) else GroupChannelEvent.ChannelUpdated(channel))
        }

        override fun onUserBanned(channel: BaseChannel, restrictedUser: RestrictedUser) {
            if (channel !is GroupChannel) return
            trySend(if (isCurrentUser(restrictedUser)) GroupChannelEvent.ChannelRemoved(channel.url) else GroupChannelEvent.ChannelUpdated(channel))
        }

        override fun onChannelHidden(channel: GroupChannel) {
            trySend(GroupChannelEvent.ChannelHidden(channel))
        }

        override fun onChannelDeleted(channelUrl: String, channelType: ChannelType) {
            if (channelType == ChannelType.GROUP) trySend(GroupChannelEvent.ChannelRemoved(channelUrl))
        }
    })
    awaitClose { SendbirdChat.removeChannelHandler(handlerId) }
}

sealed interface OpenChannelEvent {
    data class MessageReceived(val message: BaseMessage) : OpenChannelEvent
    data class MessageUpdated(val message: BaseMessage) : OpenChannelEvent
    data class MessageDeleted(val messageId: Long) : OpenChannelEvent
    data class ChannelChanged(val channel: OpenChannel) : OpenChannelEvent
    data class ChannelDeleted(val channelUrl: String) : OpenChannelEvent
}

/**
 * Open channel events. Pass [targetChannelUrl] to receive the events of a single channel,
 * or null to receive the events of every open channel (used by the channel list).
 */
fun openChannelEvents(targetChannelUrl: String? = null): Flow<OpenChannelEvent> = callbackFlow {
    val handlerId = "open-channel-${UUID.randomUUID()}"
    fun matches(url: String) = targetChannelUrl == null || url == targetChannelUrl

    SendbirdChat.addChannelHandler(handlerId, object : OpenChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) {
            if (matches(channel.url)) trySend(OpenChannelEvent.MessageReceived(message))
        }

        override fun onMessageUpdated(channel: BaseChannel, message: BaseMessage) {
            if (matches(channel.url)) trySend(OpenChannelEvent.MessageUpdated(message))
        }

        override fun onMessageDeleted(channel: BaseChannel, msgId: Long) {
            if (matches(channel.url)) trySend(OpenChannelEvent.MessageDeleted(msgId))
        }

        override fun onChannelChanged(channel: BaseChannel) {
            if (channel is OpenChannel && matches(channel.url)) trySend(OpenChannelEvent.ChannelChanged(channel))
        }

        override fun onChannelParticipantCountChanged(openChannels: List<OpenChannel>) {
            openChannels.filter { matches(it.url) }.forEach { trySend(OpenChannelEvent.ChannelChanged(it)) }
        }

        override fun onChannelDeleted(channelUrl: String, channelType: ChannelType) {
            if (channelType == ChannelType.OPEN && matches(channelUrl)) {
                trySend(OpenChannelEvent.ChannelDeleted(channelUrl))
            }
        }
    })
    awaitClose { SendbirdChat.removeChannelHandler(handlerId) }
}

/** Emits each time the SDK reconnects by itself after the connection dropped. */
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
