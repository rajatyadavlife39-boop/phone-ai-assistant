# RJ AI 2.0

**Your Phone. Your Intelligence. Your RJ.**

RJ AI is an Android assistant built on the existing Kotlin project. Version 2.0 keeps the v1.4 chat, Gemini requests, encrypted on-device API-key storage, speech input and output, image and PDF/TXT questions, saved conversations, SQLite memory, and supported Android intents.

## What is implemented

- Six destinations: **Home, Chat, Actions, Study, Memory, Settings**.
- Dark animated command-center background and a lightweight Canvas orb with idle, listening, thinking, speaking, executing, and error states. The microphone recognizer provides a real listening amplitude signal; speaking uses a state animation and is not synchronized to measured TTS audio amplitude.
- Foreground-only hands-free mode recognizes **“Hello RJ”** and **“Hey RJ”** while the app is active. Tapping the microphone during RJ's hands-free speech interrupts it. Android stops listening when the app is in the background.
- Action plans for launching installed apps, opening Android Settings or browser search, setting a Clock timer, preparing SMS/WhatsApp drafts, and opening the phone dialer. Plans require confirmation. RJ does not send messages or place calls, and cannot confirm work performed inside another app. WhatsApp must be installed and able to handle the draft link.
- Class 11 Physics, Chemistry, Mathematics, and Computer Science study prompts for notes, formulas/derivations, worked numericals, practice questions, mock tests, revision plans, and self-checks. Generated help requires internet and a configured Gemini API key.
- User-edited local memory with an on/off switch for including relevant saved notes in online AI requests. Turning memory off retains the notes on-device but excludes them from prompts.
- PDF files up to 6 MB and TXT files up to 1 MB can be sent to Gemini. PDF understanding uses Gemini inline document support; it is not local PDF text extraction. Unsupported, empty, and oversized files report errors.
- Offline: saved chat history, saved memory notes, app and Settings shortcuts, and supported Android Clock handoffs. Gemini answers, web search, vision, document analysis, and generated study help need internet.

## Set up and build

1. Install Android Studio with JDK 17 and Android SDK 35.
2. Open this repository as a Gradle project and let Gradle sync.
3. In Android Studio, build the debug APK, or run `gradle --no-daemon :app:assembleDebug` from the project root (the CI workflow uses Gradle 8.9). The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
4. On a phone, install the debug APK. The application ID is unchanged (`com.example.phoneai`), but these CI debug APKs use different generated signing certificates. Android will require uninstalling an existing v1.x build before installing v2.0.
5. In **Settings → Profile and Gemini API key**, enter a Gemini API key to use online AI.

The GitHub Actions workflow builds and publishes `RJ-AI-v2.0.apk` as the `RJ-AI-v2.0-APK` artifact. Debug signing is for personal testing, not Play Store distribution.

## Action command examples

- `Open YouTube and search Class 11 thermodynamics, then set a 45-minute timer`
- `Send SMS to +15551234567: I will call you later`
- `WhatsApp to +15551234567: Hello`
- `Call +15551234567`
- `Remind me in 20 minutes to take a break`

Message and call plans require confirmation. SMS opens the system message composer; WhatsApp opens a prefilled WhatsApp link when WhatsApp is installed; calls open the dialer. The user must review and complete these actions in Android or the other app. Timer reminders are handed to the installed Clock app and must be confirmed there. Unsupported or incomplete sensitive commands are not executed as partial plans.

## Security, privacy, and known limits

- The API key remains encrypted with Android Keystore on this phone, but the app currently sends Gemini requests directly from the client. A client-side key is not equivalent to a secure backend; do not distribute this build publicly.
- Google Sign-In is not configured. This repository has no Firebase project configuration or OAuth client ID, so no sign-in button or fake login flow was added.
- Background wake-word listening is not implemented. Hands-free listening is visible and only active while RJ AI is in the foreground.
- Action parsing handles a defined set of English/Hinglish commands; it is not a general autonomous planner. RJ only reports that it handed an action to Android or opened an app, not that the external task completed.
- Study test scores and weak topics are not tracked automatically. Saved progress can be recorded manually in Memory.
- There is no dedicated RJ notification/alarm scheduler; reminders use the Android Clock app where supported.
- No physical Vivo Y20G test was available. CI verifies that the Android debug APK compiles and packages; device-specific installation, recognition quality, and OEM battery behavior must be checked on the target phone.
- The previous v1.x CI signing key was not retained, and its certificate does not match v2.0. A one-time uninstall is required; uninstalling clears app-local chats, notes, and the encrypted API key. Enter the Gemini key again after installing. Seamless installs for future versions require a stable private signing key, which is not configured in this repository.

## Release version

The Android version is `2.0` (`versionCode` 6). For later releases, increment `versionCode` and update `versionName`; the Actions workflow uses the version name for the APK filename and artifact.
