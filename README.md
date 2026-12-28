# RJ AI 2.4

**Your Phone. Your Intelligence. Your RJ.**

RJ AI 2.4 includes defensive recovery for saved conversations, safer attachment selection/reading, and error reporting around chat requests. It preserves the existing Gemini chat, Firebase Google sign-in integration, encrypted on-device API-key storage, speech input and text-to-speech, image/PDF/TXT attachments, local chat history, SQLite memory, and Android intent handoffs.

## What works

- **Navigation:** No bottom navigation or permanent tabs. Tap the upper-left hamburger to open the animated left drawer with Home, Chat, Actions, Study, Memory, Settings, and About RJ AI. Tap outside or press Android Back to close it. Long-press a saved chat to rename or delete it.
- **Welcome, Google sign-in and guest mode:** A branded splash leads to Welcome Back. Google sign-in uses Credential Manager to get a Google ID token, then authenticates with Firebase Auth; account sessions persist and Settings can sign out/switch accounts. Guest Mode is persisted locally and keeps local chats and notes. The sign-in flow requires the owner's `google-services.json`; without it, the app explains setup instead of pretending sign-in worked.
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
4. Download `RJ-AI-v2.4-APK` for the APK and `RJ-AI-v2.4-Source` for the editable project ZIP from the same successful Actions run.
5. In RJ AI Settings, enter your Gemini API key to use online AI.

**Upgrade warning:** CI debug builds use generated signing keys that may not match earlier APKs. If Android rejects an update because of a signature mismatch, uninstall the earlier build before installing v2.4. Uninstalling clears local chats, notes, and the encrypted API key. Future seamless updates require one stable private signing key.

## Honest integration limits and setup needs

- **Google Search:** The Research shortcut opens a real Google results page in the user's browser after checking that Android reports validated internet. Search results are not fetched, displayed, cited, or summarized inside RJ AI. An in-app results feature requires a trusted backend and a supported search API/provider configuration; none is configured here. No search API secret is embedded in the APK.
- **Google sign-in:** The real Credential Manager + Firebase Auth flow is implemented, but this repository has no Firebase project configuration. The Google button gives setup guidance until `google-services.json` is supplied. Guest Mode remains available without Firebase.
- **Backend/API security:** Gemini currently receives the user's key entered in Settings, encrypted at rest with Android Keystore, and makes HTTPS requests directly from the phone. This is not a secure server-side key proxy; do not distribute publicly.
- **Wake word:** Recognition is foreground-only. Android background wake phrase detection, a foreground service and notification are not implemented.
- **Study tracking:** Chapter/content requests are prompts to Gemini, not a curriculum database. There are no verified past-year questions, board-specific syllabus selection, automatic mock-test grading, progress metrics, or weak-topic analytics.
- **Physical device checks:** No Vivo Y20G or Android emulator was available for installation, UI screenshots, speech, OEM battery, or external intent tests.

## Crash-recovery changes in v2.4

- Conversation history is stored as a versionless JSON document in `SharedPreferences`, not Room/SQLite. Local personal memories use SQLite. The crash description does not include Android logcat or a stack trace, so the exact device-side exception cannot be confirmed.
- History parsing now recovers message-by-message, inserts a visible recovery notice for malformed message fields, skips malformed sessions, and logs stack traces. Invalid/oversized history is not automatically deleted. When opening a chat, one rendering failure no longer prevents later messages from loading.
- Chat request failures are logged and surfaced in status and the conversation; loading/orb state is cleared on errors and late worker callbacks are ignored after Activity destruction. Assistant text is bounded before persistence/rendering.
- Document selection validates type and SAF metadata/permission errors; bounded streams reject empty or oversized content and provide readable errors. Reads and Gemini requests remain on the existing worker thread. PDF bytes are sent to Gemini for analysis; this is not local PDF page-text extraction, OCR, or a full PDF parsing engine.
- No pre-fix logcat crash reports were provided, so there is no before/after stack trace comparison. Local Gradle and a device/emulator are not available here. The CI build can check compilation/package generation, but the listed runtime reproductions (including RAM-constrained Android 13 tests) must be run on-device before claiming the crashes are definitively fixed.

**Validation report:** Android source compilation/APK packaging and Android XML parsing are the checks available in this environment. **Not tested on-device:** short/long chat request and response, reopening/restarting/multiple chat sessions, attachments in old chats, small/large PDF, TXT, unsupported document, picker cancellation, offline behavior, Android 13, and low-memory operation. No crash logcat was supplied; compare device logs if the issue persists.

## Enable Google Sign-In (required before it can authenticate)

1. In [Firebase Console](https://console.firebase.google.com/), create a project, then add an Android app with package name `com.example.phoneai`.
2. In Firebase → Project settings → Your apps, add the SHA-1 and SHA-256 signing-certificate fingerprints for the APK you will install. For a local Android Studio debug build, run Gradle task `signingReport`; for a GitHub Actions build, use the fingerprints printed in that run's build log. If a later APK has a different signature, register its fingerprints too.
3. In Firebase → Authentication → Sign-in method, enable **Google** and complete the requested support email/OAuth setup.
4. Download the Firebase-generated `google-services.json`. For Android Studio/local builds, place it at `app/google-services.json`. This path is git-ignored; do not commit it.
5. To build an APK in this repository's GitHub Actions workflow, open repository **Settings → Secrets and variables → Actions → New repository secret**, name it `GOOGLE_SERVICES_JSON`, and paste the full JSON file contents as its value. Rerun **Build Android APK**; the workflow validates the package name and feeds the config to Gradle without adding it to the source ZIP. Download the new `RJ-AI-v2.4-APK` artifact and install that exact APK whose signing fingerprint you registered.

The app's Google button uses Credential Manager to request a Google ID token and exchanges it with Firebase Authentication. No one can create or guess the user's Firebase project, OAuth client, or signing fingerprints from source code. Never paste service-account keys or private OAuth secrets into the app or a public repository.

## v2.4 validation and remaining limitations

The source build can be verified without Firebase credentials, but actual Google authentication cannot be tested until the owner configures Firebase, registers the signing fingerprints, and supplies `google-services.json`. No Android device/emulator was available for installation or crash-reproduction tests. Other external limitations remain: no secure Gemini backend or in-app web-search provider is configured, and the attached reference images were unavailable as local files, so the logo is an original vector approximation. Version is `2.4`, `versionCode` 10.
