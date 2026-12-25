# DNYR AI

Arabic-first Android developer companion for AI chat, GitHub source editing, local text/code editing, selected device actions, and a Termux command bridge.

## Implemented
- Gemini chat through Google's generateContent API with recent conversation context.
- Gemini API key and GitHub personal access token encrypted at rest using AES/GCM with Android Keystore.
- Arabic voice dictation into the chat composer using Android speech recognition.
- Local text/code file open, edit, and save through Android Storage Access Framework.
- GitHub repository listing, directory browsing, file reading, and direct file create/update commits through GitHub Contents API.
- Termux command bridge: send a user-entered shell command to Termux and receive stdout/stderr and exit code back in DNYR AI.
- Arabic command normalization: common letter variants (أ/إ/آ, ة, ى) and diacritics are normalized so colloquial requests such as “خش على أول محادثه في الواتساب” reach the local action router rather than falling through to Gemini.
- Chat-routed explicit device commands: messages beginning with supported action phrases (for example, “افتح انستا”, “افتح واتساب”, “ارجع”, “اقرأ الشاشة”, “اضغط على …”) are sent to the on-device action router instead of being answered as ordinary Gemini chat.
- Local device actions: launch selected apps, open selected system settings (including Accessibility settings), browser search, camera, and dialer preparation.
- Optional AccessibilityService: on explicit user request, reads visible accessibility labels locally and can click a visible matching text label. It does not persist or upload screen text. The service must be enabled manually in Android Accessibility settings. Gesture control, arbitrary typing, reliable multi-step automation, and universal app compatibility are not implemented.

## Setup
1. Install the APK.
2. In Settings, enter a Gemini API key to enable AI chat.
3. In Settings, enter a GitHub fine-grained personal access token. Grant Metadata: Read and Contents: Read and write only for repositories you intend to edit. Do not share the token.
4. Install Termux from its official source. In Termux, create `~/.termux/termux.properties` if needed and set `allow-external-apps=true`, then restart Termux.
5. In Android App Info for DNYR AI, grant the additional permission **Run commands in Termux environment**. This is required for the Terminal tab.
6. Use GitHub tab to browse a repository, open a file, edit it, and commit. To create a file, enter its path, write the contents, and use Commit; an empty SHA creates a new file.

## Build
GitHub Actions runs `gradle :app:assembleDebug --no-daemon` on pushes and pull requests to `main`. Artifact: `DNYR-AI-debug`.

## Explicit limitations
This release does not yet provide a full local Git clone/pull/push client, autonomous multi-step screen control, gesture control, arbitrary typing, robust project-wide code indexing/refactoring, APK builds directly inside the app, or Trading Agent / Video Studio. Chat-routed actions only execute the supported explicit commands; ordinary conversational requests remain Gemini responses. Opening apps and reading/clicking visible labels is not equivalent to full remote-control access. GitHub file edits use the Contents API and create one commit per file. Termux must be separately installed and configured; commands are executed in the user's Termux environment and may access files and data available to that environment. Review commands before running them.
