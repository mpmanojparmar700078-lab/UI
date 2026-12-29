# UI Agent Mobile (v2.0)

Gemini & Siri-style personal AI assistant for Android that works both as a full chat app and directly **over any app on your screen**.

## Features

- **Autonomous On-Screen Control (`AssistantAccessibilityService`)**
  - Reads the active app screen underneath the assistant overlay.
  - Performs taps, long-presses, typing, scrolling, swiping, back/home/recents/notifications/quick settings/screenshot/lock actions.
  - Multi-step Gemini agent loop (up to 5 / 10 / 15 configurable steps) with live progress logs and an instant **Stop** button.
- **Floating Assistant Orb & Live Status Pill (`FloatingBubbleService`)**
  - Draggable Gemini-style floating orb over every app that snaps to screen edges.
  - Shows a live translucent status pill at the top of the screen while executing actions inside another app.
- **Gemini-Style Overlay (`AssistantOverlayActivity`)**
  - Supports Android Default Digital Assistant (`ACTION_ASSIST`), Quick Settings Tile (`UiAgentTileService`), text selection (`Ask UI Agent`), and Share (`ACTION_SEND`).
  - Live voice listening via `SpeechRecognizer` with partial transcription and optional auto-send, plus TTS voice replies.
  - Quick action chips (`YouTube kholo`, `Torch ON`, `7 baje alarm`, `Battery kitni hai`, `Screen par kya hai`).
- **Device & App Actions (`DeviceActionExecutor`)**
  - Open installed apps (with Hinglish/short-name alias matching like `yt`, `wa`, `insta`, `cam`, `sett`).
  - YouTube / Web / Maps searches, URL opening.
  - Alarms, timers, calendar events, dialer/calls, SMS, WhatsApp drafts.
  - Flashlight toggle, volume control, media playback controls, clipboard copy, battery status, settings panels.
- **Safety & Privacy**
  - Gemini API keys are encrypted at rest with Android Keystore (up to 4 keys with automatic failover).
  - Confirmation safeguard toggle (`Confirm sensitive actions`) asks before irreversible messages, direct calls, or destructive actions.
  - Local fast command routing for instant simple commands (`torch on/off`, `volume up/down/mute`, `open <app>`, `home`, `back`, `screenshot`, `battery`).
- **Models & Themes**
  - Choose between `gemini-3.5-flash-lite` (default), `gemini-2.5-flash`, and `gemini-2.0-flash` with automatic fallback on HTTP 404.
  - 4 themes: Rainbow (ambient mesh), Daylight, Warm Paper, and Night Slate.

## Setup on Your Phone

1. Open the app → **Settings** → **API Keys & Model** → add at least one Gemini API key.
2. Under **Assistant & Phone Control**:
   - Enable **Screen Control (Accessibility)** → turn on *UI Agent Screen Control*.
   - Grant **Display Over Other Apps** and toggle **Floating Assistant Orb** ON.
   - Grant **Microphone** for instant live voice commands.
   - Optionally set **UI Agent** as your **Default digital assistant** and add the **Quick Settings tile**.

## CI Build

GitHub Actions workflow (`.github/workflows/android-apk.yml`) builds and signs the release APK using repository secrets:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`uiagentmobile`), `ANDROID_KEY_PASSWORD`.
