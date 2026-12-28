# Sendbird Chat SDK local caching sample for Android

![Platform](https://img.shields.io/badge/platform-Android-orange.svg)
![Languages](https://img.shields.io/badge/language-Kotlin-orange.svg)

A group chat app built with [Sendbird Chat SDK for Android](https://sendbird.com/docs/chat/sdk/v4/android/overview) v4 with **local caching** turned on. The SDK keeps channels and messages in a database on the device, so the app opens with the cached data right away, keeps working while offline, and sends the messages written offline once it connects again while the app is still running.

The project contains the same app built two ways. Start with `compose`.

| Module | UI | Language | How it calls the SDK |
|---|---|---|---|
| [`compose`](compose) | Jetpack Compose, Material 3 | Kotlin | Coroutines and Flows from `sendbird-chat-ktx` |
| [`views`](views) | Android Views and XML layouts, ViewBinding | Kotlin | Completion handlers and collection handlers, called from ViewModels that expose `StateFlow` |

## How the apps use local caching

Both apps initialize the SDK with `useCaching = true` and show their lists through collections instead of queries:

- **`GroupChannelCollection`** for the channel list. It loads pages from the cache and the server, applies real-time channel events, and catches up on the changes missed while disconnected by itself.
- **`MessageCollection`** for a chat. It is initialized with `CACHE_AND_REPLACE_BY_API`: the cached messages show first, then the messages from the server replace them. Afterwards the collection reports every change: new, edited and deleted messages, the pending and failed messages of the current user, read and delivery receipts, and the messages missed while disconnected.

The screens never add or remove messages by themselves after sending, editing or deleting. They wait for the collection event. Some details the apps take care of:

- A chat opens at the first unread message, from the channel's `myLastRead`, and loads newer messages with `loadNext()` while `hasNext` is true. Before sending, the app moves to the latest messages, because a collection that does not have them drops the sent message.
- Messages written offline stay pending, and the SDK resends them once connected while the app is still running. When the app starts again, the SDK turns the messages that are still pending into failed messages. Failed messages stay in the cache across app restarts and can be resent or removed with `removeFailedMessages()`.
- After a huge gap, the app replaces the collection with a new one at the newest message on the screen. When the channel is deleted or the user leaves it, the chat closes.
- A user who has signed in on the device before can start the app offline from the cached user. Screens that only query the server, such as the blocked users, need a connection.
- Logging out deletes the cache of the user.

The difference between the apps is how they call the SDK:

- `compose` uses the coroutine and Flow APIs of `sendbird-chat-ktx`, such as `initializeFlow()`, `awaitLoadMore()` and `sendUserMessageFlow()`. The collection handlers are turned into Flows with `callbackFlow`, and view models expose immutable `StateFlow` state.
- `views` uses the completion handlers and the collection handler interfaces of the core SDK directly, from ViewModels that expose immutable `StateFlow` state.

For an app without local caching that loads its data with queries and channel event handlers, see the [basic sample](https://github.com/sendbird/SendBird-Android/tree/master/basic).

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

Both apps share the application ID `com.sendbird.localcaching.sample`, so installing one replaces the other on the same device.

## Use your own Sendbird application

If you're using the default sample App ID, you can skip this section.

1. Create an application in the [Sendbird Dashboard](https://dashboard.sendbird.com).
2. Replace the app ID:
   - `compose`: `APP_ID` in [`ChatSession.kt`](compose/src/main/java/com/sendbird/localcaching/sample/compose/data/ChatSession.kt)
   - `views`: `APP_ID` in [`BaseApplication.kt`](views/src/main/java/com/sendbird/localcaching/sample/main/BaseApplication.kt)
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

The snippets come from the `compose` app, which calls the SDK with the coroutine and Flow APIs of `sendbird-chat-ktx`.

### Initialize with local caching and connect

From [`ChatSession.kt`](compose/src/main/java/com/sendbird/localcaching/sample/compose/data/ChatSession.kt):

```kotlin
val params = InitParams(appId = APP_ID, context = context, useCaching = true)
SendbirdChat.initFlow(params)
    .collect { result -> if (result is InitResult.Success) initialized.complete(Unit) }

val authUser = SendbirdChat.awaitConnect(userId, accessToken)
```

### List group channels with GroupChannelCollection

From [`GroupChannelListViewModel.kt`](compose/src/main/java/com/sendbird/localcaching/sample/compose/ui/grouplist/GroupChannelListViewModel.kt):

```kotlin
val collection = SendbirdChat.createGroupChannelCollection(
    GroupChannelCollectionCreateParams(
        GroupChannel.createMyGroupChannelListQuery(
            GroupChannelListQueryParams(
                order = GroupChannelListQueryOrder.LATEST_LAST_MESSAGE,
                includeEmpty = true,
                limit = 20,
            ),
        ),
    ),
)
launch { collection.changes().collect { publish() } }
if (collection.hasMore) collection.awaitLoadMore()
```

`publish()` reads `collection.channelList`. `changes()` wraps `GroupChannelCollectionHandler` with `callbackFlow`, because `sendbird-chat-ktx` has no Flow for collection handlers. See [`SendbirdFlows.kt`](compose/src/main/java/com/sendbird/localcaching/sample/compose/data/SendbirdFlows.kt):

```kotlin
fun GroupChannelCollection.changes(): Flow<Unit> = callbackFlow {
    groupChannelCollectionHandler = object : GroupChannelCollectionHandler {
        override fun onChannelsAdded(context: GroupChannelContext, channels: List<GroupChannel>) {
            trySend(Unit)
        }
        // onChannelsUpdated() and onChannelsDeleted() send Unit as well.
    }
    awaitClose { groupChannelCollectionHandler = null }
}
```

### Show messages with MessageCollection

From [`GroupChatViewModel.kt`](compose/src/main/java/com/sendbird/localcaching/sample/compose/ui/groupchat/GroupChatViewModel.kt):

```kotlin
val messageListParams = MessageListParams().apply {
    previousResultSize = 40
    nextResultSize = 40
}
// Opens at the first unread message.
val startingPoint = if (groupChannel.unreadMessageCount > 0) groupChannel.myLastRead else Long.MAX_VALUE
val collection = SendbirdChat.createMessageCollection(
    MessageCollectionCreateParams(groupChannel, messageListParams, startingPoint),
)

// Subscribe before initializing so no event is missed.
launch { collection.events().collect { onCollectionEvent(collection, it) } }
// Emits the cached messages first, then the server's, which replace them.
collection.initializeFlow(MessageCollectionInitPolicy.CACHE_AND_REPLACE_BY_API)
    .collect { requestRebuild() }
```

The screen builds its list from `collection.succeededMessages`, `pendingMessages` and `failedMessages`. `events()` wraps `MessageCollectionHandler` the same way as `changes()`.

### Send a message

```kotlin
groupChannel.sendUserMessageFlow(UserMessageCreateParams(text))
    .catch { showError(it) }
    .collect {}
```

The screen doesn't add the message itself. The collection reports it as pending, then as sent or failed.

## Features

Both apps implement the features below. `views` also lets you take the profile image with the camera. `compose` also copies text messages and shows the upload progress of files.

- Sign in with a user ID, an access token and a nickname. The sample restores the saved session on the next launch and can display cached messages offline
- Group channel list with the last message, unread count and typing indicator, updated in real time, and pull to refresh
- Create a 1:1 or group channel, invite members, leave a channel
- Turn push notifications on or off for each channel
- Send, edit and delete text messages
- Resend or delete messages that failed to send
- Send images, videos and files
- Delivery and read receipts, typing indicator, Open Graph link previews
- A notice for new messages that are not on the screen
- Member list and member info, block and unblock
- **Settings**: profile image, nickname, push notifications, notification previews, Do Not Disturb, distinct channels, blocked users
- **Push notifications** with Firebase Cloud Messaging. Tapping a notification opens the channel.

## 🔒 Security tip

Before launching, review **Settings > Application > Security** in the dashboard:

- Set **Access token permission** to **Deny login** so that users without an access or session token can't sign in. With **Read & Write**, anyone can sign in as any user ID that has no token. Your server issues the tokens that users sign in with.
- In **Access control list**, review **Allow creating group channels** and **Allow retrieving user list**. Most apps should turn them off.

The code that relies on the access control list is marked with `SECURITY TIPS` comments.

## Learn more

- [Local caching in Chat SDK for Android](https://sendbird.com/docs/chat/sdk/v4/android/local-caching/overview-local-caching)
- [Chat SDK for Android documentation](https://sendbird.com/docs/chat/sdk/v4/android/overview)
- [Chat SDK for Android on GitHub](https://github.com/sendbird/sendbird-chat-sdk-android)
- [Feature-specific samples](https://github.com/sendbird/sendbird-chat-sample-android)
