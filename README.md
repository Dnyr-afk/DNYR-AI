# DNYR AI

DNYR AI is an Arabic-friendly Android phone assistant with a dark interface and on-device command handling.

## Implemented in this build
- Launch installed apps: WhatsApp, YouTube, Telegram, Facebook, Instagram.
- Open Android system pages: general settings, Wi-Fi, Bluetooth, display, sound, and battery saver.
- Open the camera and web browser/search.
- Prepare a phone number in the system dialer. The app never places a call automatically.
- Arabic speech input using Android speech recognition and spoken replies using Android Text-to-Speech.
- A visible status panel for the optional user-enabled accessibility service.
- Core commands run locally and do not require an API key.

## Build
The GitHub Actions workflow builds a debug APK on every push to `main` and on manual workflow dispatch.

Artifact name: `DNYR-AI-debug`

APK output: `app/build/outputs/apk/debug/app-debug.apk`

## Android requirements and limits
- Minimum SDK 26; target SDK 35; Java 17.
- Accessibility service is opt-in and must be enabled manually by the device owner in Android Settings.
- The current accessibility bridge intentionally does not monitor or automate app screens; it exposes only basic Android global navigation methods for future, explicitly initiated workflows.
- Android decides whether a target app or system screen can be opened. Calls, messages, purchases, and other sensitive actions are not silently executed.
- Voice recognition availability and language quality depend on installed Android speech services.

## Project status
This repository contains a functional command-assistant MVP, not a general-purpose autonomous agent. It does not yet understand arbitrary natural language, operate arbitrary third-party app interfaces, or perform background tasks.
