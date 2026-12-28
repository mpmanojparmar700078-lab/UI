# UI Agent Mobile

Chat-only Android app powered by Gemini.

- No shell, terminal, file browsing, file read/write/delete, device control, contacts, location, microphone, or camera features.
- The only Android permission is Internet, used for Gemini chat requests.
- Gemini API keys are encrypted at rest with Android Keystore.
- Add repository Actions secrets: ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS (uiagentmobile), ANDROID_KEY_PASSWORD.
