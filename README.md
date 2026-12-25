# DNYR AI

Arabic-first Android companion for AI chat, selected device actions, local text/code editing, and GitHub repository discovery.

## Implemented
- Gemini chat through Google's generateContent REST API, with recent conversation context.
- Gemini API key and GitHub personal access token encrypted at rest with AES/GCM using Android Keystore.
- Arabic voice dictation into the chat composer using Android speech recognition.
- File workspace using Android's Storage Access Framework: explicitly open, edit, and save text/code files.
- GitHub account connection and listing of the authenticated user's repositories (read-only browser).
- Termux launcher for a real on-device shell environment; commands run inside Termux, not inside DNYR.
- Local device actions: launch supported apps, open selected system settings, browser search, camera, and dialer preparation.
- Optional accessibility settings entry. The accessibility service does not capture screen content, click, type, or monitor other apps in this build.

## Setup
1. Install the APK.
2. In Settings, enter a Gemini API key to enable AI chat.
3. In Settings, enter a GitHub personal access token to list repositories. For the current read-only browser, grant only Metadata and Contents read access.
4. Install Termux separately if you need a shell; the Terminal tab opens it.
5. Use Projects to open a file through Android's picker and save your edited copy.

## Build
GitHub Actions runs `gradle :app:assembleDebug --no-daemon` on pushes and pull requests to `main`. Artifact: `DNYR-AI-debug`.

## Explicit limitations
This is an early developer companion, not yet the full autonomous coding agent originally envisioned. It does not yet clone/push/pull repositories, write files to GitHub, run Gradle builds itself, execute arbitrary shell commands from the chat, operate arbitrary third-party app interfaces, or include Trading Agent / Video Studio. APK building requires a configured Termux/Android SDK environment or a remote build runner. These capabilities must not be inferred from the presence of the related tabs.
