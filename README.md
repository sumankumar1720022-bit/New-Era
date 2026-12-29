# New Era

A simple Android AI voice assistant with the wake phrase **Yara**.

## Current status

**Milestone 1 — Android starter:** in progress.

The first version contains a minimal Kotlin + Jetpack Compose chat screen. It is a UI scaffold only: AI responses, speech recognition, text-to-speech, and wake-word detection are not connected yet.

## Tech stack

- Kotlin
- Android
- Jetpack Compose
- Material 3

## Build

1. Open this repository in Android Studio.
2. Allow Gradle to sync.
3. Run the `app` configuration on an Android device or emulator.

Requirements: Android Studio with JDK 17 and Android SDK 35 installed.

## Planned small steps

1. Verify the starter app builds and launches.
2. Connect an AI backend without putting provider API keys in the Android app.
3. Add tap-to-talk speech input and spoken replies.
4. Evaluate a privacy-conscious, battery-aware **Yara** wake-word approach.

Wake-word listening will be added only after the basic app and voice flow are working. Background microphone access is subject to Android permissions and platform restrictions.

## Security

Do not commit API keys, passwords, signing keys, or private user data. Provider credentials should be kept on a secure backend, not embedded in the APK.
