# Phone AI

An Android assistant starter app powered by Gemini. It supports typed questions, speech-to-text input, spoken answers, and image questions. It can launch matching installed apps and hand an SMS draft to your messaging app for review.

## Download and install the APK

1. Open the repository's **Actions** tab and select the latest successful **Build Android APK** run.
2. Download the `Phone-AI-debug-APK` artifact. On your phone, extract the downloaded ZIP to get `app-debug.apk`.
3. Open the APK and approve Android's prompt to allow installation from the app you used to download it. Install the app.
4. Open **Phone AI** and paste your Google Gemini API key. The key stays in the app's memory only and is cleared when the app closes.

The debug APK is for personal testing and is not a Play Store release.

## Supported actions

- Ask questions by typing or using **Voice**; **Speak** reads the latest answer aloud.
- Attach an image and ask a question about it.
- Type `open app: YouTube` (replace `YouTube` with an installed app's name) to launch a matching app.
- Type `send sms to +15551234567: Hello` to open an SMS draft. Check the recipient and text, then tap **Send** yourself.

Android does not let an ordinary app silently control every other app or send messages without user consent. This starter app does not send SMS automatically.

## Build

Pushing to `main` or manually starting **Build Android APK** in Actions builds a debug APK and uploads it as an artifact for 30 days. The app calls Google's Gemini API directly over HTTPS. Do not distribute this version to others: a public app should use a secure backend proxy rather than ask users to paste an API key into a client app.
