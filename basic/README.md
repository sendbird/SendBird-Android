# Sendbird Chat SDK sample for Android

![Platform](https://img.shields.io/badge/platform-Android-orange.svg)
![Languages](https://img.shields.io/badge/language-Kotlin-orange.svg)

A fully working chat app built with [Sendbird Chat SDK for Android](https://sendbird.com/docs/chat/sdk/v4/android/overview) v4. Users can chat in **open channels**, which anyone can enter, and in **group channels**, which are 1:1 or group chats among invited members.

The project contains the same app built two ways. Start with `compose`.

| Module | UI | Language | How it calls the SDK |
|---|---|---|---|
| [`compose`](compose) | Jetpack Compose, Material 3 | Kotlin | Coroutines from `sendbird-chat-ktx`, queries and channel event handlers |
| [`views`](views) | Android Views and XML layouts, ViewBinding | Kotlin | Completion handlers, queries and channel event handlers, called from ViewModels that expose `StateFlow` |

Neither app uses local caching. Screens load their data from the server with queries, such as `GroupChannelListQuery` and `PreviousMessageListQuery`, and keep it current with channel event handlers. Events are not delivered while the app is disconnected, so the screens catch up after a reconnect:

- `compose`: the group channel list applies the group channel changelogs. Chat screens load the messages sent while disconnected and apply the message changelogs.
- `views`: the channel lists and the open chat load again. The group chat loads the messages sent while disconnected and applies the message changelogs.

For an app that caches channels and messages on the device with `GroupChannelCollection` and `MessageCollection`, see the [local caching sample](https://github.com/sendbird/SendBird-Android/tree/master/local-caching).

## Requirements

- Android Studio with Android Gradle Plugin 9.5 support
- JDK 17 or higher (the JDK bundled with Android Studio works)
- Android 7.0 (API level 24) or higher

## Build with Claude Code or Codex

> **Already added the Sendbird marketplace?** If it points to `sendbird/sendbird-plugins`, skip the marketplace add command below. If it points to an older source, remove that source with `claude plugin marketplace remove sendbird` or `codex plugin marketplace remove sendbird` before adding the current one. See the [plugin installation guide](https://tools.docs.sendbird.com/plugins/client).

If you only want to create test users for this sample, install the plugins and run the CLI setup below. Skip the Client Plugin’s `setup --product chat` step and use the [test user prompt](#use-your-own-sendbird-application) instead.

The [Sendbird Client Plugin](https://tools.docs.sendbird.com/plugins/client) is Sendbird's official plugin for Claude Code and Codex. It adds Sendbird Chat, UIKit, and Calls (1-to-1 voice and video calls) to iOS, Android, React, and React Native apps, writing code from Sendbird documentation and the Sendbird SDK installed in your project. Its source is at [sendbird/sendbird-client-plugin](https://github.com/sendbird/sendbird-client-plugin).

The [Sendbird CLI plugin](https://tools.docs.sendbird.com/plugins/cli) signs you in to Sendbird and manages your apps, users, and channels, and the Client Plugin can take the App ID from the app you choose there. The CLI plugin needs Node.js, and its setup installs the Sendbird CLI with npm if it is missing. See the [CLI plugin guide](https://tools.docs.sendbird.com/plugins/cli) for the supported Node.js versions.

In Claude Code:

```bash
claude plugin marketplace add sendbird/sendbird-plugins
claude plugin install sendbird-client@sendbird
claude plugin install sendbird-cli@sendbird
```

Start a new session, run `/sendbird-cli:sendbird-setup` to sign in and choose your app, and then run `/sendbird-client:setup --product chat` in your project.

In Codex:

```bash
codex plugin marketplace add sendbird/sendbird-plugins
codex plugin add sendbird-client@sendbird
codex plugin add sendbird-cli@sendbird
```

Start a new session. When Codex shows **Hooks need review**, choose **Review hooks**, check what each hook runs, and press `t` to trust them. Then call `$sendbird-cli:sendbird-setup` to sign in and choose your app, and then call `$sendbird-client:setup --product chat` in your project.

The Client Plugin runs local shell scripts as hooks. Review [What runs on your machine](https://github.com/sendbird/sendbird-client-plugin#what-runs-on-your-machine) before installing.

## Run the sample

1. Clone this repository and open the folder that contains this README in Android Studio.
2. Pick the run configuration: `compose` or `views`.
3. Run the app. To try messaging with the shared sample app, sign in as `sample-alice` on one device and `sample-bob` on another. Enter a nickname and leave **Access token** empty. When creating a group channel, you can only select other users listed in `SENDBIRD_SAMPLE_USER_IDS`. Use test data only. Other people can access these accounts and messages. For your own app, follow [Use your own Sendbird application](#use-your-own-sendbird-application).

Both apps share the application ID `com.sendbird.android.sample`, so installing one replaces the other on the same device.

## Use your own Sendbird application

If you're using the default sample App ID, you can skip this section.

1. Create an application in the [Sendbird Dashboard](https://dashboard.sendbird.com).
2. Replace the app ID:
   - `compose`: `APP_ID` in [`ChatSession.kt`](compose/src/main/java/com/sendbird/android/sample/compose/data/ChatSession.kt)
   - `views`: `APP_ID` in [`BaseApplication.kt`](views/src/main/java/com/sendbird/android/sample/main/BaseApplication.kt)
3. **Keep sign-in without a token off.** This is the default (**Settings > Application > Security > Access token permission > Deny login**). The sample signs in with a user ID and an access token. Create two test users, `sample-alice` and `sample-bob`, with an access token in a test application:

   - **With the dashboard**: open your test application in the [Sendbird Dashboard](https://dashboard.sendbird.com), go to **Users**, create the two users, and issue an access token for each user.
   - **With the [Sendbird Client Plugin](https://tools.docs.sendbird.com/plugins/client)** for Claude Code or Codex, [install the plugins and sign in](#build-with-claude-code-or-codex). Replace `YOUR_APP_ID` with your test app ID, then ask the plugin in an interactive session:

     > In test app `YOUR_APP_ID`, create `sample-alice` and `sample-bob`. For existing users, ask before issuing new tokens. Save each access token to a separate private file under `.sendbird-client/sample-users/` and tell me the paths. Keep tokens out of chat and Git. Leave the code and app settings unchanged.

     Confirm the target app before approving. Copy the `access_token` field from each file to the matching device and delete the files after testing.
   - **With the [Sendbird CLI](https://tools.docs.sendbird.com/readme/quickstart)** 0.7.0 or later: sign in, and then find the ID of your organization and of your test application. The email address of your Sendbird account must be verified. The CLI requires Node.js 22.23.4+ (22.x) or 24.22.1+ (24.x).

   ```bash
   npm install -g @sendbird/cli@latest

   sendbird login
   sendbird org list
   sendbird app list
   ```

   If you chose the CLI, create only missing users. If a user already exists, use their saved token or issue a new one in the dashboard. Each output path must be new. Replace `YOUR_ORG_ID` and `YOUR_APP_ID` in the next commands. Use a test app. Each command saves the new user’s `access_token` in a private file. Delete the files after testing.

   ```bash
   sendbird chat user create --org-id YOUR_ORG_ID --app-id YOUR_APP_ID --user-id sample-alice --nickname sample-alice --issue-access-token true --secret-output ~/sample-alice.json --yes
   sendbird chat user create --org-id YOUR_ORG_ID --app-id YOUR_APP_ID --user-id sample-bob --nickname sample-bob --issue-access-token true --secret-output ~/sample-bob.json --yes
   ```

   Enter one user’s ID, access token, and nickname on the sign-in screen. To chat between the two, sign in as the other user on a second device or emulator. The sample saves the token on the device and signs in automatically after the app restarts. Signing out deletes it.

   The sample stores the access token in app-private preferences for convenience. **In production, obtain user tokens from your server**, which issues them through the Platform API. Follow your app’s secure storage policy and renew expired tokens through your server. Never embed a Platform API token in the app.
4. **Keep retrieving the user list from the SDK off.** This is also the default (**Settings > Application > Security > Access control list > Allow retrieving user list**). When you create a channel or invite users, the sample shows only the test users in `SENDBIRD_SAMPLE_USER_IDS` in [`gradle.properties`](gradle.properties), not all users of the application. The default is `sample-alice,sample-bob`. To use other test users, list their user IDs, separated by commas, and build the app again. The users must exist in your application. Never put an access token in this file.

   In production, get the users that a user can chat with from your own server.

Before you launch your app, follow the [security tip](#-security-tip).

All users in the same Sendbird application can chat with each other across platforms. Users in different applications can't.

### Troubleshooting

- **Sign-in fails.** Check that the user belongs to the application you selected. Copy only the value of `access_token` from that user’s file, without the quotes. If the token was revoked, enter a new one.
- **The CLI cannot save the token.** Choose a new file path for `--secret-output` in a private directory outside the repository. If the user already exists, use the saved token or issue a new one in the dashboard.
- **The user list is empty.** Check the IDs in `SENDBIRD_SAMPLE_USER_IDS` in `gradle.properties` and rebuild. The picker excludes your own ID.
- **You want to invite a third user.** Create `sample-charlie` in the same test app, set `SENDBIRD_SAMPLE_USER_IDS=sample-alice,sample-bob,sample-charlie`, and rebuild. Create a channel with Alice and Bob, then invite Charlie.

## Code snippets

The snippets come from the `compose` app, which calls the SDK with the coroutine APIs of `sendbird-chat-ktx`.

### Initialize and connect

From [`ChatSession.kt`](compose/src/main/java/com/sendbird/android/sample/compose/data/ChatSession.kt):

```kotlin
val params = InitParams(appId = APP_ID, context = context, useCaching = false)
SendbirdChat.initFlow(params)
    .collect { result -> if (result is InitResult.Success) initialized.complete(Unit) }

val authUser = SendbirdChat.awaitConnect(userId, accessToken)
```

### List group channels

From [`GroupChannelListViewModel.kt`](compose/src/main/java/com/sendbird/android/sample/compose/ui/grouplist/GroupChannelListViewModel.kt):

```kotlin
val query = GroupChannel.createMyGroupChannelListQuery(
    GroupChannelListQueryParams(
        order = GroupChannelListQueryOrder.LATEST_LAST_MESSAGE,
        includeEmpty = true,
        limit = 20,
    ),
)
// Returns the next page each time, while query.hasNext is true.
val channels: List<GroupChannel> = query.awaitNext()
```

### Load messages

From [`GroupChatViewModel.kt`](compose/src/main/java/com/sendbird/android/sample/compose/ui/groupchat/GroupChatViewModel.kt):

```kotlin
val groupChannel = GroupChannel.awaitGetChannel(channelUrl)
val query = groupChannel.createPreviousMessageListQuery(
    PreviousMessageListQueryParams(replyType = ReplyType.ALL, limit = 40),
)
// Returns the next older page each time, while query.hasNext is true.
val messages: List<BaseMessage> = query.awaitLoad()
```

### Receive events

`sendbird-chat-ktx` has no Flow for channel handlers, so the app wraps `GroupChannelHandler` with `callbackFlow`. From [`SendbirdFlows.kt`](compose/src/main/java/com/sendbird/android/sample/compose/data/SendbirdFlows.kt):

```kotlin
fun groupChannelEvents(): Flow<GroupChannelEvent> = callbackFlow {
    val handlerId = "group-channel-${UUID.randomUUID()}"
    SendbirdChat.addChannelHandler(handlerId, object : GroupChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) {
            if (channel is GroupChannel) trySend(GroupChannelEvent.MessageReceived(channel, message))
        }
        // onMessageUpdated(), onMessageDeleted(), onChannelChanged() and the other events
    })
    awaitClose { SendbirdChat.removeChannelHandler(handlerId) }
}
```

A chat screen collects the events of its channel:

```kotlin
groupChannelEvents()
    .filter { it.channelUrl == channelUrl }
    .collect { onChannelEvent(groupChannel, it) }
```

### Send a message

From [`GroupChatViewModel.kt`](compose/src/main/java/com/sendbird/android/sample/compose/ui/groupchat/GroupChatViewModel.kt):

```kotlin
groupChannel.sendUserMessageFlow(UserMessageCreateParams(text)).collect { result ->
    when (result) {
        is MessageResult.Pending -> upsert(result.message)
        is MessageResult.Success -> upsert(result.message)
        is MessageResult.Failure -> upsert(result.failedMessage)
    }
}
```

The pending message shows right away. The sent or failed message replaces it.

## Features

Both apps implement the features below.

- Sign in with a user ID, an access token and a nickname. The sample restores the saved session on the next launch
- **Group channels**
  - Channel list with the last message, unread count and typing indicator, updated in real time, and pull to refresh
  - Create a 1:1 or group channel, invite members, leave a channel
  - Turn push notifications on or off for each channel
  - Send, edit and delete text messages, and copy them in `compose`
  - Resend or delete messages that failed to send
  - Send images, videos and files
  - Delivery and read receipts, typing indicator, Open Graph link previews
  - Member list and member info, block and unblock
- **Open channels**: list, create, enter, chat and see participants
- **Settings**: profile image, nickname, push notifications, notification previews, Do Not Disturb, distinct channels, blocked users
- **Push notifications** with Firebase Cloud Messaging. Tapping a notification opens the channel.

## 🔒 Security tip

Before launching, review **Settings > Application > Security** in the dashboard:

- Set **Access token permission** to **Deny login** so that users without an access or session token can't sign in. With **Read & Write**, anyone can sign in as any user ID that has no token. Your server issues the tokens that users sign in with.
- In **Access control list**, review **Allow creating open channels**, **Allow creating group channels** and **Allow retrieving user list**. Most apps should turn them off.

The code that relies on the access control list is marked with `SECURITY TIPS` comments.

## Learn more

- [Chat SDK for Android documentation](https://sendbird.com/docs/chat/sdk/v4/android/overview)
- [Chat SDK for Android on GitHub](https://github.com/sendbird/sendbird-chat-sdk-android)
- [Feature-specific samples](https://github.com/sendbird/sendbird-chat-sample-android)
