# RJ AI 2.2

**Your Phone. Your Intelligence. Your RJ.**

RJ AI 2.2 upgrades the existing Kotlin Android app and preserves its Gemini chat, encrypted on-device API-key storage, speech input and text-to-speech, image/PDF/TXT attachments, local chat history, SQLite memory, and Android intent handoffs.

## What works

- **Navigation:** No bottom navigation or permanent tabs. Tap the upper-left hamburger to open the animated left drawer with Home, Chat, Actions, Study, Memory, Settings, and About RJ AI. Tap outside or press Android Back to close it. Long-press a saved chat to rename or delete it.
- **Welcome and guest mode:** A branded splash leads to Welcome Back on first launch. Guest Mode is persisted locally and opens the existing assistant without requiring an account; leaving Guest Mode keeps local chats and notes. Google sign-in is shown as unavailable until the app owner configures Firebase and OAuth; it does not simulate authentication.
- **Branding and About:** The APK manifest uses an Android adaptive launcher icon and themed monochrome asset, and the same RJ artwork appears on Welcome and About. The supplied reference image files were not present in the project/session files, so the current robot mark is a vector approximation, not the exact attached logo.
- **About:** The drawer includes an About RJ AI destination with app identity and honest capability notes.
- **UI:** Dark neon UI and Canvas orb; action cards now lay out icon and text side-by-side with readable title/description colors and enough height. The chat composer stays below the scroll area and uses Android `adjustResize` for the keyboard.
- **Live connection indicator:** Shows ONLINE only when Android reports a validated internet connection; otherwise it displays OFFLINE · LOCAL TOOLS.
- **Voice:** Existing foreground-only hands-free mode recognizes “Hello RJ” and “Hey RJ” while the app is open. It supports Hindi/English recognition service locales according to the device's configured locale. Tap the microphone while speech is playing to interrupt. No background microphone service is used.
- **Memory and chats:** Locally saved conversations can be renamed/deleted. Approved SQLite notes can be edited/deleted and toggled off before inclusion in Gemini prompts.
- **Study:** Class 11 Physics, Chemistry, Mathematics, and Computer Science prompts are available for notes, formulas/derivations, worked numericals, practice, mock tests, revision and self-checks. Generated help requires internet and a Gemini key; scores are not automatically tracked.
- **Board context:** Study prompts can include CBSE, ISC, State board, or Other/not sure as context only; the app does not bundle or verify an official syllabus.
- **Documents and images:** Existing image, PDF (up to 6 MB) and TXT (up to 1 MB) Gemini upload flows remain. PDFs are sent as Gemini inline document data; this build does not extract PDF page text locally or perform OCR on scanned PDFs. It reports file read/size errors.
- **Actions:** A defined English/Hinglish action parser can prepare app launches, web searches, Settings, Android Clock timers/reminders, SMS/WhatsApp drafts, and dialer handoffs. Plans require confirmation. Message/call actions are never silently sent/placed. RJ reports Android handoffs, not completion in another app.
- **Offline:** Saved chats, saved notes, local app/Settings shortcuts, and supported Clock handoffs. Gemini answers, web search, vision, cloud document analysis and generated study help require internet.

## Build and install

1. Open this repository in Android Studio with JDK 17 and Android SDK 35, then sync Gradle.
2. Build `:app:assembleDebug` or run `gradle --no-daemon :app:assembleDebug` from the project root (CI uses Gradle 8.9).
3. Find the APK at `app/build/outputs/apk/debug/app-debug.apk`.
4. Download `RJ-AI-v2.2-APK` for the APK and `RJ-AI-v2.2-Source` for the editable project ZIP from the same successful Actions run.
5. In RJ AI Settings, enter your Gemini API key to use online AI.

**Upgrade warning:** CI debug builds use generated signing keys that may not match earlier APKs. If Android rejects an update because of a signature mismatch, uninstall the earlier build before installing v2.2. Uninstalling clears local chats, notes, and the encrypted API key. Future seamless updates require one stable private signing key.

## Honest integration limits and setup needs

- **Google Search:** The Research shortcut opens a real Google results page in the user's browser after checking that Android reports validated internet. Search results are not fetched, displayed, cited, or summarized inside RJ AI. An in-app results feature requires a trusted backend and a supported search API/provider configuration; none is configured here. No search API secret is embedded in the APK.
- **Google sign-in:** Not configured. The welcome screen's Google button is disabled and points to setup instructions; no Firebase project, OAuth client ID, or SHA configuration was provided. Guest Mode is available.
- **Backend/API security:** Gemini currently receives the user's key entered in Settings, encrypted at rest with Android Keystore, and makes HTTPS requests directly from the phone. This is not a secure server-side key proxy; do not distribute publicly.
- **Wake word:** Recognition is foreground-only. Android background wake phrase detection, a foreground service and notification are not implemented.
- **Study tracking:** Chapter/content requests are prompts to Gemini, not a curriculum database. There are no verified past-year questions, board-specific syllabus selection, automatic mock-test grading, progress metrics, or weak-topic analytics.
- **Physical device checks:** No Vivo Y20G or Android emulator was available for installation, UI screenshots, speech, OEM battery, or external intent tests.

## Firebase/Google Sign-In setup required to enable login

Create a Firebase project owned by the app owner; register Android package `com.example.phoneai`; add the debug/release SHA-1 and SHA-256 fingerprints; enable Google as a Firebase Authentication provider; configure the matching OAuth client and download that project's `google-services.json` into `app/`. Then add and configure Firebase Auth and implement/test Google account selection, success, cancellation, logout and errors before enabling the button. This build has no Firebase credentials or authentication dependency. Do not put service-account secrets or private OAuth secrets in the Android app.

## v2.2 validation and remaining limitations

The project has no local Gradle installation or Android device/emulator in this environment, so an APK installation, Android 13 launcher appearance, UI/voice behavior, and auth flows have not been tested here. Google sign-in, Firebase, a search backend, and a secure Gemini proxy need owner-provided configuration. The attached reference images were unavailable as local files; the icon and login branding are recreated with an original vector approximation rather than those exact pixels. Version is `2.2`, `versionCode` 8.
