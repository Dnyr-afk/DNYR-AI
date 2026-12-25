# DNYR AI

Arabic-first Android developer companion. This repository is under active development.

## Current implemented modules
- Gemini chat using the Gemini REST generateContent endpoint (requires a user-provided API key).
- Provider key encrypted at rest using AES/GCM with a device-local Android Keystore key.
- Conversation context sent with the most recent messages.
- SAF-based text-file import/edit/export; access is limited to files explicitly selected by the user.
- Termux launcher bridge. Shell commands run in Termux itself; DNYR does not claim to provide an embedded shell.
- Local Android actions: launch selected popular apps, open system settings, browser search, camera, and dialer preparation.
- Optional accessibility service entry in Settings. The service does not collect event content or automate other apps in this release.

## Build
GitHub Actions builds ` :app:assembleDebug ` on pushes and pull requests to main. Artifact: `DNYR-AI-debug`.

## Setup
1. Install the APK.
2. Create a Gemini API key in Google AI Studio and enter it in DNYR AI > Settings. The key is encrypted with Android Keystore and is never committed to this repository.
3. For a terminal, install Termux from its official release source and open it from the Terminal tab.
4. Use Projects to open a text/code file through Android's system file picker. Save creates a copy at a destination you choose.

## Important scope and security notes
- Gemini calls require internet access and are subject to Google's availability, quotas, and API terms.
- The app cannot build Android APKs by itself. Android builds require a configured Termux/Gradle/Android SDK environment or a remote build runner; this UI currently opens Termux rather than pretending to be an embedded build system.
- The accessibility service is opt-in and currently performs no screen reading, tapping, typing, or background monitoring.
- This release does not yet implement GitHub account operations, autonomous multi-step device control, APK build orchestration, Trading Agent, or Video Studio.
- Do not share API keys or commit credentials to GitHub.


## Validation
Every source update is built by the repository's Android CI workflow. A successful APK assembly is required before publishing a build artifact.
