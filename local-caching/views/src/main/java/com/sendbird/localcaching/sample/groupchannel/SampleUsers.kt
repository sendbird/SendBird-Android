package com.sendbird.localcaching.sample.groupchannel

import com.sendbird.android.SendbirdChat
import com.sendbird.localcaching.sample.BuildConfig

/**
 * The test users that the user pickers show, from SENDBIRD_SAMPLE_USER_IDS in gradle.properties.
 *
 * The sample doesn't ask Sendbird for the users of the application: retrieving the user list from the
 * SDK is off by default, and it should stay off, because while it is on, anyone who has the
 * application ID can list your users. In production, get the users that a user can chat with, such
 * as friends or support agents, from your own server.
 */
object SampleUsers {
    private val userIds: List<String> = BuildConfig.SENDBIRD_SAMPLE_USER_IDS
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    /** The test users without the signed-in user. */
    fun others(): List<SelectableUser> {
        val myUserId = SendbirdChat.currentUser?.userId
        return userIds.filter { it != myUserId }.map { SelectableUser(userId = it, nickname = it, profileUrl = "") }
    }
}
