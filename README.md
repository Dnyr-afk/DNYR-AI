# DNYR AI

DNYR AI is an Android-first personal AI agent designed to help users operate their own device through explicit, user-granted Android capabilities.

## Product direction
- Natural-language task planning and execution.
- Android Accessibility-based UI interaction, only after the user explicitly enables the service.
- Visible execution state, step-by-step activity log, and user confirmation for sensitive actions.
- Pluggable AI providers and skills.
- Privacy-first defaults: no hidden control, no credential collection, and no actions outside granted Android permissions.

## Current milestone
**Foundation / MVP scaffold.** This repository is the starting point, not a claim that the full agent is complete.

## Build
Open the project in Android Studio (Giraffe or newer) and sync Gradle, or run:

```bash
gradle :app:assembleDebug
```

The GitHub Actions workflow builds the debug APK on pushes and pull requests.

## Android requirements
- Minimum SDK: 26
- Target SDK: 35
- Accessibility interaction requires the user to enable DNYR AI manually in Android Settings.
- Android restrictions still apply; the app cannot silently grant itself permissions or bypass secure/system-protected screens.

## Safety
DNYR AI must clearly show when automation is active. Destructive, financial, account-security, messaging, and purchase actions require a confirmation step. The agent must stop when it encounters a permission boundary, authentication challenge, or unsupported screen.
