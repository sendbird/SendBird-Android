# Sendbird Chat SDK samples for Android

![Platform](https://img.shields.io/badge/platform-Android-orange.svg)
![Languages](https://img.shields.io/badge/language-Kotlin-orange.svg)

[Sendbird](https://sendbird.com) provides the chat API and SDK for your app, enabling real-time communication among users. This repository holds two chat apps built with [Sendbird Chat SDK for Android](https://sendbird.com/docs/chat/sdk/v4/android/overview) v4. Each sample contains the same app built two ways: `compose` with Jetpack Compose and `views` with Android Views. Start with `compose`.

| Sample | What it shows |
|---|---|
| [Chat](basic) | Open channels and group channels. Screens load their data with queries and stay current with channel event handlers. |
| [Chat (Local Caching)](local-caching) | Group channels with local caching. The SDK keeps channels and messages on the device with `GroupChannelCollection` and `MessageCollection`, so the app opens with cached data and keeps working offline. |

Each sample's README explains how to run it, how to use your own Sendbird application, and the main SDK calls with code snippets.

## Requirements

- Android Studio with Android Gradle Plugin 9.5 support
- JDK 17 or higher (the JDK bundled with Android Studio works)
- Android 7.0 (API level 24) or higher

## Build with Claude Code or Codex

> **Already added the Sendbird marketplace?** If it points to `sendbird/sendbird-plugins`, skip the marketplace add command below. If it points to an older source, remove that source with `claude plugin marketplace remove sendbird` or `codex plugin marketplace remove sendbird` before adding the current one. See the [plugin installation guide](https://tools.docs.sendbird.com/plugins/client).

To create test users for an existing sample, follow the instructions for [Chat](basic/README.md#use-your-own-sendbird-application) or [Chat with local caching](local-caching/README.md#use-your-own-sendbird-application). The Client Plugin’s `setup --product chat` step below is for adding Chat to your own project.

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

## Run a sample

```
// Clone this repository
git clone git@github.com:sendbird/SendBird-Android.git

// Move to a sample
cd SendBird-Android/basic           // Chat sample
cd SendBird-Android/local-caching   // Chat (Local Caching) sample
```

Open the sample's folder in Android Studio, pick the `compose` or `views` run configuration, and run it on a device or an emulator.

To run a sample with your own Sendbird application, create two test users with an access token in a test application, and sign in with a user ID and its token. **Keep signing in without a token and retrieving the user list from the SDK off**, which is the default. See **Use your own Sendbird application** in the README of [Chat](basic/README.md#use-your-own-sendbird-application) or [Chat (Local Caching)](local-caching/README.md#use-your-own-sendbird-application).

## 🔒 Security tip

Before launching, review **Settings > Application > Security** in the dashboard:

- Set **Access token permission** to **Deny login** so that users without an access or session token can't sign in. With **Read & Write**, anyone can sign in as any user ID that has no token. After the change, your server issues the tokens that users sign in with.
- In **Access control list**, review **Allow creating open channels**, **Allow creating group channels** and **Allow retrieving user list**. Most apps should turn them off.

## Learn more

- [Chat SDK for Android documentation](https://sendbird.com/docs/chat/sdk/v4/android/overview)
- [Chat SDK for Android on GitHub](https://github.com/sendbird/sendbird-chat-sdk-android)
- [Feature-specific samples](https://github.com/sendbird/sendbird-chat-sample-android)
