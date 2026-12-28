# Phone AI

Phone AI is an Android assistant powered by Gemini, with a redesigned home screen and chat experience. The home page includes quick actions to ask a question, attach a photo, choose an installed app, or prepare an SMS draft. Conversations support text, voice input, and spoken answers.

## Download and install the APK

1. Open the repository's **Actions** tab and select the latest successful **Build Android APK** run.
2. Download the `Phone-AI-debug-APK` artifact. On your phone, extract the downloaded ZIP to get `app-debug.apk`.
3. Open the APK and approve Android's prompt to allow installation from the app you used to download it. Install the app.
4. Open **Phone AI**, tap the gear icon, and enter your Gemini API key. It stays in the app's memory only and is cleared when the app closes.

The debug APK is for personal testing and is not a Play Store release.

## Features

- Ask Gemini questions by typing or using **Voice**; answers can be read aloud with **Listen**.
- Attach an image and ask a question about it.
- Open apps using the **Open an app** quick action, or type `open app: YouTube`.
- Use **Write a message** to prepare an SMS. Review its recipient and contents in your messaging app, then tap **Send** yourself.

Android does not let an ordinary app silently control every other app or send messages without user consent. This app does not send SMS automatically.

## Build

Pushing to `main` or manually starting **Build Android APK** in Actions builds a debug APK and uploads it as an artifact for 30 days. The app calls Google's Gemini API directly over HTTPS. Do not distribute this version to others: a public app should use a secure backend proxy rather than ask users to paste an API key into a client app.
