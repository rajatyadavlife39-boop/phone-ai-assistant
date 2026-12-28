# RJ AI

RJ AI is a personal Android assistant powered by Google Gemini. It includes a chat-first home screen, a sidebar for previous conversations titled from their first message, photo questions, voice input, spoken answers, app launching by typed command, SMS drafts, and an opt-in hands-free **Hey RJ** listening mode.

The current command-center update adds a dark neon home, a lightweight Canvas holographic core with idle/listening/thinking/speaking/error states, five working navigation destinations, SQLite-backed user-approved notes, and Android-intent actions for installed apps, web search, camera, maps, settings, and timers. Recent conversation context and notes matched to the current question are included in Gemini requests.

## Install on your Android phone

1. Open the repository's **Actions** tab and select the latest successful **Build Android APK** run.
2. Download the versioned `RJ-AI-vX.Y-APK` artifact and extract it to get `RJ-AI-vX.Y.apk`.
3. Open the APK on your phone and allow installation from your download app if Android asks.
4. Open **RJ AI**, tap the gear icon, and enter a Google Gemini API key. It is encrypted on the device and stays saved until you change or remove it in Settings.

This debug APK is intended for personal testing, not Play Store distribution.

## Use it

- Ask Gemini questions by typing, tapping the microphone, or attaching a photo, PDF, or plain-text file. Use the `+` button to select an attachment type. PDFs up to 6 MB are sent as Gemini inline document data; text files are limited to 1 MB. Unsupported, empty, or oversized files show an error instead of being silently ignored.
- Tap **New chat** to start a conversation. Tap the menu button to open previous chats; each conversation is saved on-device and titled from its first message.
- Open **Settings** with the gear button in the header.
- Tap **Hey RJ** and allow microphone access to enable hands-free voice conversation while the app stays open. Say **“Hey RJ”** followed by your question, or say the wake phrase, wait for RJ AI's spoken “Yes? I'm listening,” then ask. RJ AI speaks its answer and listens again for the next wake phrase. Tap **Listening** to turn this mode off. Android stops listening in the background; wake-word listening depends on Android's speech recognition service and is not Google's system-level always-on hotword.
- In **Settings → Voice**, choose and preview a free text-to-speech voice already available on your phone. Use **Get more voice packs** to open Android's voice-data installer; availability and downloads depend on your phone's installed TTS engine. Your selection is remembered on the device.
- RJ AI reapplies the saved voice before each spoken reply and shows an error if the phone's TTS engine cannot activate it. The chat background has a subtle, continuously moving color animation.
- Type `open app: YouTube` to launch a matching installed app.
- Confirm a detected multi-action plan before RJ launches its supported steps (open an installed app, open web search results, and/or open an Android timer). RJ reports what it launched; it cannot verify what happened inside another app.
- Type `send sms to +15551234567: Hello` to open an SMS draft. Review it in your messaging app and tap **Send** yourself.
- Open **Settings** to set your profile name, update or remove the saved API key, view your saved conversation, or clear chat history. Chat history stays on this device.
- Chat messages use short fade/slide animations, and mathematical notation such as `\Delta` and subscripts is rendered as readable symbols.

The app does not silently send SMS or control other apps. When a Gemini request fails, RJ AI displays the HTTP status and Google's API error detail to help diagnose an invalid key, disabled API access, quota, or connectivity issue.

## Current integration limits

This existing repository is Kotlin-based, so the new Android implementation follows its Kotlin project structure rather than converting the app to Java. Gemini requests still use the API key entered by the user and stored encrypted on-device; a deployed secure backend and Firebase project credentials were not provided. Google sign-in, persistent background wake-word service, multi-page PDF parsing, and full autonomous action planning are not included. PDF understanding uses Gemini's inline document support and is bounded to 6 MB; TXT files are added to the prompt with a 1 MB input limit. Memory retrieval is local keyword matching over user-approved SQLite notes, not semantic search.

## Build

Pushing to `main` or manually starting **Build Android APK** in Actions creates a versioned debug APK artifact available for 30 days. Increase both `versionCode` and the final digit of `versionName` in `app/build.gradle.kts` for each app update (for example, `1.1` → `1.2`); the workflow names the download from that version automatically. The app connects directly to Google's Gemini API over HTTPS. Do not distribute this version to others: a public app should use a secure backend proxy rather than putting user API keys in a client app.
