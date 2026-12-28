# YoutubeApp

A modern, feature-rich YouTube client for Android built with Jetpack Compose. This app leverages the power of WebView with custom script injections to provide an enhanced YouTube experience, including SponsorBlock integration and native Android features like Picture-in-Picture.

## Features

-   **Jetpack Compose UI**: Built entirely with modern Android UI toolkit.
-   **Native-Style Swipe-Down Miniplayer**: Dual-WebView architecture separates Browse (`m.youtube.com` feeds, search, subscriptions, Shorts) from Watch (`/watch`), letting you swipe down on the video player to minimize playback into a floating miniplayer (phone bar or tablet corner card) and keep browsing while watching—with zero ExoPlayer dependency.
-   **SponsorBlock Integration**: Automatically skip sponsorships, intros, outros, and highlight segments with undo/jump notices.
-   **Built-in Ad Blocker**: Network request filtering, scriptlets, and cosmetic rules with multi-list support (including uBlock Origin filter lists).
-   **Picture-in-Picture (PiP) & Background Playback**: Pure video-only PiP window, foreground `PlaybackService` with `MediaSession` controls, and transition pause guards so exiting fullscreen, entering PiP, or resizing on tablets never pauses playback.
-   **Streamlined Account Switching**: Direct **Switch account** shortcut on the **You** page and Settings menu that routes straight to `/account` and automatically returns to Home after switching Google or Brand accounts.
-   **Adaptive Layout**: Supports phones and tablets across portrait and landscape orientations using Material 3 Adaptive components.
-   **Enhanced WebView Player**:
    -   Fullscreen support with orientation handling and uninterrupted audio/auto-unmute on Watch loads.
    -   Automatic dimming (cinema mode) and custom subtitle sizing / preferred caption language.
    -   JavaScript bridge (`AndroidBridge`) for seamless communication between the web player and Android.
-   **Modern Navigation**: Powered by Navigation 3 for a robust and flexible navigation experience.
-   **Deep Link Support**: Handles YouTube URLs shared from other apps.
-   **Settings Customization**:
    -   Configure SponsorBlock skip categories and notice duration.
    -   Manage Ad Blocker filter lists.
    -   Custom User Agent string, subtitle scaling, auto-dimming, and preferred caption language.

## Tech Stack

-   **Language**: [Kotlin](https://kotlinlang.org/)
-   **UI Framework**: [Jetpack Compose](https://developer.android.com/jetpack/compose)
-   **Design System**: [Material 3](https://m3.material.io/)
-   **Navigation**: [Navigation 3](https://developer.android.com/guide/navigation/navigation-3)
-   **Local Storage**: [Room](https://developer.android.com/training/data-storage/room)
-   **Preferences**: [DataStore](https://developer.android.com/topic/libraries/architecture/datastore)
-   **Network**: [Retrofit](https://square.github.io/retrofit/) & [OkHttp](https://square.github.io/okhttp/)
-   **JSON Parsing**: [Moshi](https://github.com/square/moshi)

## Getting Started

### Prerequisites

-   Android Studio Jellyfish or newer.
-   Android SDK 26 (Android 8.0) or higher.

### Building

1.  Clone the repository:
    ```bash
    git clone https://github.com/yourusername/YoutubeApp.git
    ```
2.  Open the project in Android Studio.
3.  Sync the project with Gradle files.
4.  Run the `app` module on your device or emulator.

## Project Structure

-   `ui/`: Contains Compose-based UI components (including the dual Browse/Watch `YoutubeWebView`, `WatchSwipeContainer`, `MiniplayerBar`, and JS injectors), screens, and themes.
-   `data/`: Handles data management, including SponsorBlock, AdBlock filter lists, and settings persistence.
-   `bridge/`: Contains the `AndroidBridge` JavaScript interface for WebView communication.
-   `service/`: Contains `PlaybackService` for background media playback and notifications.
-   `navigation/`: Defines the app's navigation structure and destinations.

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.
