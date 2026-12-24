# Hackers for Android

A native Kotlin and Jetpack Compose Hacker News client. The SwiftUI app lives
outside this directory and builds independently.

- Browse Top, New, Best, Ask, Show, Jobs, Active, and Pool with pull-to-refresh and automatic pagination.
- Tap a comment body to collapse it and its replies, then tap the compact row to expand it again.
- Share an HN discussion from the toolbar, or long-press a comment and choose **Share comment** to share its permalink.
- Read articles in a themed browser Custom Tab (with a "View HN Discussion" menu action) or the external browser.
- Search stories by popularity or date, and bookmark stories on this device.
- Add Stories and Bookmarks widgets from your launcher. Set a feed category or bookmark order and choose whether taps open articles or discussions. Tap the widget heading to change its settings.
- Choose System, Light, or Dark appearance and configure feed density, read-story dimming, and category memory.

The public feeds and discussions come from Hacker News, and search uses HN
Algolia. Bookmarks and settings stay on the device. Native HN sign-in, voting
and replies are not included; use **Open on Hacker News** to use those features
in your browser. iCloud sync and iOS-specific browser and sharing features are
not included.

If refreshing fails, the feed keeps the stories already on screen so you can
keep browsing and retry when connected. Android can restore your Bookmarks
screen, open discussion, and current search (including its sort) if the
system reclaims the app's process. It reloads live content from the network;
search results and comments aren't cached on disk. The Stories widget keeps first-page feed snapshots and refreshes them in the background when Android allows.

## Build and test

Install JDK 17 and Android SDK Platform 35, Build Tools 35.0.0, and Platform
Tools. Open this directory in Android Studio, or set `ANDROID_HOME` and run:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.terra7018.hackers/.MainActivity
```

The debug APK installs on Android 8.0 (API 26) and later. To run the Compose flow
tests, connect a device or start an emulator (for example, a Pixel 6 API 35 AVD):

```sh
./gradlew :app:connectedDebugAndroidTest
```
