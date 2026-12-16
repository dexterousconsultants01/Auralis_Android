# Auralis for Android

Native Kotlin + Jetpack Compose port of Auralis v18 (iOS).

## Build the APK (no Android Studio needed)
1. Create a GitHub repository and upload everything in this folder (keep `.github/workflows/build.yml`).
2. Open the **Actions** tab, run **Build Auralis APK** (it also runs on every push).
3. Download the `Auralis-apk` artifact, unzip, install `app-release.apk` on your phone (allow "Install unknown apps").

## Build in Android Studio
Open this folder, let Gradle sync (JDK 17), press Run. Minimum Android 8.0 (API 26).

## Structure
- `PlaybackService.kt` / `Player.kt`: Media3 ExoPlayer + MediaSession (background play, notification, Bluetooth, gapless queue)
- `Net.kt`: YouTube InnerTube / Piped / Audius resolver and catalog (ported from Network.swift)
- `Library.kt`: local music and videos via MediaStore
- `Downloads.kt`: offline downloads
- `Theme.kt`, `Common.kt`, `Root.kt`, `PlayerUI.kt`, `Online.kt`, `MusicVideo.kt`, `SettingsUI.kt`: Compose UI
