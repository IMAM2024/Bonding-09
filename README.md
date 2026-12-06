# Bonding-09 — Native Android WebView App

Target Website: https://imam2024.github.io/My-IPE-09/
Package Name: com.bonding09.app
Tech Stack: Kotlin 2.0 · Jetpack Compose · Material 3 · Edge-to-Edge · Min SDK 24 · Target SDK 35

## Included Features
- Full-screen edge-to-edge WebView with JavaScript, DOM storage, cookies, and file/camera upload (`onShowFileChooser`).
- System Back button handling: navigates WebView history, or shows "Press back again to exit" toast before closing.
- Top linear loading progress bar driven by `WebChromeClient.onProgressChanged`.
- Pull-to-refresh via `SwipeRefreshLayout` with scroll-top guard (`webView.scrollY > 0`).
- Real-time `ConnectivityManager` offline detection with a native Compose `No Internet Connection` screen and `Retry` button.
- Domain-locked navigation: keeps `imam2024.github.io` inside the app and launches external links (WhatsApp, Facebook, YouTube, `tel:`, `mailto:`) in their native apps.

## Open in Android Studio
1. Extract this archive into a folder named `Bonding-09`.
2. Open Android Studio (Ladybug / 2024.2 or newer) and choose **Open** -> select the extracted folder.
3. Let Gradle sync, then click **Run** on an Android device or emulator (API 24+).
