# ZCode Mobile App

[![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![WebView](https://img.shields.io/badge/Chromium-WebView-4285F4?logo=googlechrome&logoColor=white)](https://developer.android.com/develop/ui/views/layout/webapps/webview)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

[Simplified Chinese](README.md) | **English**

ZCode Mobile App is a third-party Android client for ZCode remote control pages, supporting Android 7.0 and later.

ZCode Mobile App wraps the official remote control page in a native shell: it uses an app container instead of the mobile browser to host the page, and adapts it for phone screens, touch interaction, and system behavior, making remote control more stable and usable on mobile.

> Note: This app does not replace ZCode's remote execution capabilities. It focuses on connection management, the native container, and mobile interaction optimization.

## Screenshots

The following screenshots show the current app on a real device. Click an image to view the original. Connection names, accounts, tasks, code, and service settings have been replaced with examples; these examples were not saved to the real workspace. Model names and capability badges illustrate the menu and settings layouts.

<table>
  <tr>
    <td width="33%" align="center"><a href="images/zmobile-connections.png"><img src="images/readme/zmobile-connections.png" alt="Connection list with example development, laptop, and test computers" width="100%"></a><br><b>Connection Management</b><br>Save multiple computers, view connection status, and reorder the list.</td>
    <td width="33%" align="center"><a href="images/zmobile-workspaces.png"><img src="images/readme/zmobile-workspaces.png" alt="Projects and tasks after connecting to ZCode" width="100%"></a><br><b>Projects and Tasks</b><br>Browse and switch tasks by project after connecting to ZCode.</td>
    <td width="33%" align="center"><a href="images/zmobile-conversation.png"><img src="images/readme/zmobile-conversation.png" alt="Example conversation about adding search to a task list" width="100%"></a><br><b>Task Conversations</b><br>Read results, ask follow-up questions, and open code changes.</td>
  </tr>
  <tr>
    <td align="center"><a href="images/zmobile-model-menu.png"><img src="images/readme/zmobile-model-menu.png" alt="Model selection menu with capability badges and thinking intensity" width="100%"></a><br><b>Model Selection</b><br>Choose a model and view its capabilities and thinking intensity.</td>
    <td align="center"><a href="images/zmobile-code-review.png"><img src="images/readme/zmobile-code-review.png" alt="Side review panel showing example files and code differences" width="100%"></a><br><b>Code Review Panel</b><br>Browse files and review added and deleted lines in the side panel.</td>
    <td align="center"><a href="images/zmobile-model-settings.png"><img src="images/readme/zmobile-model-settings.png" alt="Model settings with providers, model lists, and capability badges" width="100%"></a><br><b>Model Settings</b><br>View providers, model lists, and capability settings on your phone.</td>
  </tr>
</table>

## Features

- **Connection Management:** Connect by scanning a QR code, entering a URL, or using a clipboard shortcut. Save, edit, copy, delete, and reorder multiple connections by long-pressing and dragging.
- **Startup:** Opens the connection list after exiting and restarting the app so you can choose a connection, without automatically reopening the previous session.
- **Event Notifications:** Supports task completion, task failure, approval requests, and questions. Each type can be enabled separately; tapping a notification opens the corresponding task session.
- **Notification Alerts:** Set sounds and vibration separately for each type of task notification.
- **Background Keep-Alive:** An optional foreground service and screen-off WakeLock reduce background disconnections, with guidance for battery optimization settings.
- **Display Settings:** Supports immersive full-screen mode, a configurable top bar, and full-page scaling. The remote page's top-bar menu provides quick actions to enter or exit full-screen mode and hide the top bar. Includes Light, Dark, and Graphite themes.
- **Page Adaptation:** Improves narrow-screen layouts for task lists, settings, and dialogs, adjusts conversation input text size, and reduces unwanted keyboard activation when opening project or model menus.
- **Custom Scripts** Import and enable the third-party [ZCode Token Usage Statusbar](https://github.com/ByteRax/zcode-token-usage-statusbar) script to see token usage, context usage, and generation speed below remote conversations.
- **Landscape Sidebar:** On tablets and landscape phones, a button to the left of the remote page navigation controls collapses or expands the task sidebar. This button is hidden in phone portrait mode.
- **Mobile Interaction:** Handles Back actions by page level, keeps inputs clear of the keyboard, reduces accidental touches, and supports long-press text selection.
- **Security Features:** Supports fingerprint authentication and pattern verification.
- **Interface Language:** Supports Simplified Chinese, English, and following the system language.
- **Campaign Reminders:** Shows a campaign banner at the bottom of the task list when the account has an available ZCode token reward campaign, while retaining the in-session pop-up.
- **In-App Updates:** Can check GitHub Releases on startup, download APKs, launch the system installer, and ignore a selected version.

## Quick Start

1. Download and install the release APK from [GitHub Releases](https://github.com/my-dlq/zcode-mobile-app/releases).
2. Enable remote control in ZCode on your computer, obtain the remote URL or QR code, and keep the computer online.
3. Open the app and use the menu to scan a QR code or add a connection. If the clipboard contains a recognizable remote URL, you can also use the quick-connect option.
4. Tap a saved connection to open the remote page. If it says it is waiting for pairing confirmation on the desktop, complete the required connection or pairing steps on the computer before selecting a project and task session.

You can save multiple connections. **Only the most recently opened connection is monitored**; switching connections also switches the event source.

### Two Settings Areas

| Entry Point | Purpose |
| --- | --- |
| Settings in the app menu | Display, themes, language, notifications, security verification, background keep-alive, and app updates |
| Settings inside the remote page | ZCode workspace, model, plugin, and other remote settings; available options depend on the official page |

The remote page's top-bar menu also provides quick full-screen and hide-top-bar actions. To show the top bar again, return to the connection list, open the upper-right menu, then go to **Settings → Display & Fullscreen** and enable **Show top bar**.

## Notifications and Back Navigation

### Four Notification Types

| Type | What It Tells You |
| --- | --- |
| Approval request | A task needs you to approve or reject an action |
| Question | A task needs an answer or additional information |
| Task completion | A task or background executor reports completion |
| Task failure | A task reports failure |

- Enable notifications and the desired event types in the app's notification settings, and grant the system notification permission.
- When you are viewing a task session in the foreground, its events do not produce duplicate system notifications. Events from other sessions still follow your notification settings.
- Tapping a notification opens the corresponding connection and task session. The remote URL and target session must remain accessible.
- To receive notifications in the background, enable background keep-alive and adjust battery restrictions as prompted by your phone. Monitoring may stop if the computer goes offline, the network disconnects, or the app is force-stopped.

### System Back Button and Back Gesture

| Current Screen | Back Action |
| --- | --- |
| Keyboard, menu, dialog, or slide-out panel is open | Dismiss the keyboard or close the topmost overlay first |
| Task session, settings detail, or another nested page | Return to the previous page level |
| Remote task home page | Press Back again within the prompted time window to open the app's connection list |
| App connection list | Return directly to the phone's home screen |

Use the button at the upper left of the remote page to collapse or expand the landscape task sidebar. The system Back button does not toggle it.

Returning to the phone's home screen from the connection list retains the remote page in the background, and background keep-alive continues according to your settings. Restarting the app after exiting opens the connection list, including after Android has reclaimed the process. Tap a connection to open its remote page.

## View ZCode Usage on Mobile

A third-party project provides the usage statistics and status bar. Use the project below to add a usage bar to remote conversations on your phone.

### [ZCode Token Usage Statusbar](https://github.com/ByteRax/zcode-token-usage-statusbar)

#### Overview

The project provides a desktop plugin that collects and sends usage data, and a remote-page script that displays token usage, context-window usage, and generation speed below the chat input. The bar also provides details such as session totals, tool calls, and subagent stats.

#### Installation and Import

ZCode Mobile App can import custom scripts from HTTPS links and local `.js` files.

1. **Desktop.** Install the desktop plugin and enable status bar data push under **Maintenance → Mobile Remote Control** in the plugin settings.
2. **App.** Open **Settings → Custom scripts**, choose **Import from link**, and paste the [release script URL](https://github.com/ByteRax/zcode-token-usage-statusbar/releases/latest/download/zusage-mobile.user.js). You can also import a downloaded `.js` file.

For details, see the upstream guides for [desktop plugin installation](https://github.com/ByteRax/zcode-token-usage-statusbar/blob/main/docs/user-guide.md#插件安装) and [remote script setup and usage](https://github.com/ByteRax/zcode-token-usage-statusbar/blob/main/docs/user-guide.md#移动端远程控制页面).

#### Enable and Use in the App

In the app, open **Settings → Custom scripts**. Turn on **Allow custom scripts**, then enable `zusage-mobile.user.js` in the list. Reopen the remote session and tap an item in the bottom status bar for details.

#### Screenshots

The conversation screenshots use sample messages and usage figures.

<table>
  <tr>
    <td width="33%" align="center"><a href="images/zmobile-script-chat-summary.png"><img src="images/readme/zmobile-script-chat-summary.png" alt="Example task conversation with turn usage, context usage, and generation speed in the bottom bar" width="100%"></a><br><b>Conversation and Usage</b></td>
    <td width="33%" align="center"><a href="images/zmobile-script-chat-project.png"><img src="images/readme/zmobile-script-chat-project.png" alt="Example task conversation with daily, project, and subagent statistics in the bottom bar" width="100%"></a><br><b>Conversation and Project Stats</b></td>
    <td width="33%" align="center"><a href="images/zmobile-script-chat-tools.png"><img src="images/readme/zmobile-script-chat-tools.png" alt="Example task conversation with an open tool usage popover above the bottom bar" width="100%"></a><br><b>Conversation and Tool Calls</b></td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top"><b>Session Usage</b><br><a href="images/zmobile-script-context.png"><img src="images/readme/zmobile-script-context.png" alt="Session usage popover with token totals and model rankings" width="100%"></a></td>
    <td width="33%" align="center" valign="top"><b>Generation Speed</b><br><a href="images/zmobile-script-speed.png"><img src="images/readme/zmobile-script-speed.png" alt="Generation speed popover with the current rate and a chart of the last ten turns" width="100%"></a></td>
    <td width="33%" align="center" valign="top"><b>Subagents</b><br><a href="images/zmobile-script-subagents.png"><img src="images/readme/zmobile-script-subagents.png" alt="Subagent summary popover" width="100%"></a></td>
  </tr>
</table>

## Frequently Asked Questions

**Why does the page keep waiting for desktop pairing confirmation?**

Make sure ZCode is online on the computer, the current remote control entry is valid, and any required desktop pairing is complete. If the URL has expired, obtain a new remote URL and update the saved connection.

**Why am I not receiving task notifications?**

Check the app's notification master switch, the relevant event type, and the system notification permission. Confirm that the currently opened connection is the one producing the events. Notifications are suppressed while you are viewing the same session in the foreground. For background notifications, also check keep-alive and battery restrictions.

**Why is the background service notification still visible after I return to the home screen?**

Returning to the home screen closes the foreground interface while background keep-alive may continue. Turn off background keep-alive in app settings if you no longer need it.

**What should I do if the official page changes and the layout or controls stop working correctly?**

First check that you have the latest available APK. If the issue persists, open an Issue with your phone model, Android version, app version, and steps to reproduce. Remove remote URLs, device identifiers, and tokens from logs and screenshots before sharing them.

## Local Data and Connections

- The app saves connection URLs, connection names, recent sessions, and user preferences locally on the phone.
- To deliver notifications and deduplicate events, a local SQLite database also stores task identifiers, titles, event types, and processing states.
- WebView connects to the corresponding remote services for pages and communication. This project does not provide an additional remote data relay service. WebView manages page login state and caches.
- Remote URLs may contain connection credentials. Do not include real URLs in public documentation, Issues, or screenshots.

## Tech Stack

| Category | Technology |
| --- | --- |
| Language | Kotlin 1.9.24 |
| UI | Android View, XML, ViewBinding, Material Components |
| Web Container | AndroidX WebKit, system Chromium WebView |
| QR Scanning | CameraX 1.3.3, ZXing Core 3.5.3 |
| Storage | SharedPreferences, Gson, SQLite (notification delivery and deduplication) |
| Minimum Version | Android 7.0 / API 24 |
| Compile Target | compileSdk 34 / targetSdk 34 |
| Java | JDK 17 |
| Build | Gradle, Android Gradle Plugin 8.4.1 |

## Prerequisites

- Android Studio Hedgehog, Iguana, Jellyfish, or newer
- JDK 17
- Android SDK Platform 34
- Android SDK Build Tools
- An Android emulator or an Android device with USB debugging enabled

Before building, point `JAVA_HOME` to JDK 17 and configure the local Android SDK through Android Studio.

Building a release APK also requires `ZCODE_RELEASE_*` signing properties in a local `gradle.properties` file at the project root; see `gradle.properties.example` for the property names. Do not commit that file or the signing key. Use the original signing key to allow upgrades over published versions.

## Build and Test

Run from the project root:

The following commands apply to macOS, Linux, or Git Bash. In Windows PowerShell or CMD, replace `./gradlew` with `.\gradlew.bat`.

```bash
# Build the Debug APK
./gradlew assembleDebug

# Build the Release APK
./gradlew assembleRelease

# Run JVM unit tests
./gradlew testDebugUnitTest

# Run Android instrumented tests, requires a connected device or emulator
./gradlew connectedDebugAndroidTest

# Run static analysis
./gradlew lint
```

APK output paths (`<version>` is the `versionName` in `app/build.gradle.kts`):

```text
app/build/outputs/apk/debug/zcode-mobile-app-v<version>-debug.apk
app/build/outputs/apk/release/zcode-mobile-app-v<version>.apk
```

The debug package is `ai.zcode.remote.debug`, and the release package is `ai.zcode.remote`. They can be installed together; connection data and login state are separate.

## Development Conventions

- Organize new features under `ui/<feature>`, with page-private components in the matching feature directory.
- Put data models in `data/model` and persistence logic in `data/repository`.
- Keep WebView logic in `ui/remote/web`.
- Register new Activities in the Manifest and launch them through the target Activity's `start(...)` method.
- User-facing text and code comments are in Chinese, following the existing project style.
- Before changing WebView injection rules, confirm the remote DOM structure first, then verify against the real page via emulator/CDP.
- Group related changes into one logical commit and describe the behavior changes and verification results. Automated collaborators should commit, push, and merge only as authorized by the maintainer.

## Contributing

Issues, suggestions, and pull requests are welcome.

### Submitting an Issue

Please include as much of the following as possible:

- Phone or emulator model
- Android version
- App version or APK build time
- Steps to reproduce
- Screenshots or screen recordings
- Relevant logs (remember to remove remote links, device IDs, tokens, and other sensitive information)

### Submitting a Pull Request

1. Fork this project and create a separate branch, for example `feature/xxx` or `fix/xxx`.
2. Keep the scope of changes focused; avoid mixing unrelated refactoring into a bug fix.
3. For Android UI changes, verify on an emulator or a real device.
4. For WebView injection changes, verify both the native layer (adb / screenshots) and the CDP page layer, and describe your verification environment and results in the pull request.
5. Provide a clear commit message and test results.

## Disclaimer

- This project is an independent, community-developed third-party open-source client with **no affiliation** to [ZCode](https://zcode.z.ai) / Z.ai, and has received no official authorization, sponsorship, or endorsement.
- "ZCode", "Z.ai", and related names, trademarks, and logos belong to their respective owners; this project references them solely to denote the official product.
- The task progress, charts, terminal output, and other page content shown in the app are generated and hosted by ZCode's official remote service. Official remote addresses (such as `https://zcode.z.ai/remote`) are owned and operated by ZCode. This project handles client connections and display adaptation; see "Local Data and Connections" for information saved on the phone.
- This project adapts the official page for mobile display by injecting CSS/JS, which may break when the official page is redesigned; please do not attribute resulting display or usage issues to the official side.
- When using this project to connect to remote services, please follow ZCode's official terms of service and license agreements. Use is at your own risk.

## License

This project is released under the [MIT License](LICENSE).
