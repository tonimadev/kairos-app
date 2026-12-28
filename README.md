<img src="/images/kairos-banner.webp" width="1024" height="500">

[![Android CI - Kairos Multi-Module](https://github.com/tonimadev/kairos-app/actions/workflows/android-ci.yaml/badge.svg)](https://github.com/tonimadev/kairos-app/actions/workflows/android-ci.yaml) [![KMP Multiplatform CI (macOS, Windows, Linux, iOS)](https://github.com/tonimadev/kairos-app/actions/workflows/kmp-ci.yaml/badge.svg)](https://github.com/tonimadev/kairos-app/actions/workflows/kmp-ci.yaml) [![codecov](https://codecov.io/gh/tonimadev/kairos-app/graph/badge.svg?token=TKC92HM5VY)](https://codecov.io/gh/tonimadev/kairos-app)

# Kairós — Calendar Alarms & AI Assistant (Android, Wear OS, macOS, Windows, Linux & iOS)

Kairós is a Kotlin Multiplatform application that transforms your calendar appointments into unmissable full-screen alarms across **Android**, **Wear OS**, **macOS**, **Windows**, **Linux**, and **iOS**. It synchronizes with native system calendars and ICS/WebCal feeds so you never miss an important event.

## 🚀 Download

- **Android & Wear OS**: <a href='https://play.google.com/store/apps/details?id=digital.tonima.kairos' target="_blank" rel="noopener noreferrer"><img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png' width='180'/></a>
- **Desktop Installers (macOS `.dmg`, Windows `.msi` / `.exe`, Linux `.deb` / `.tar.gz`)**: [Latest GitHub Releases](https://github.com/tonimadev/kairos-app/releases/latest)
  - **macOS note:** The `.dmg` is currently unsigned/notarized. After dragging `Kairos.app` to `/Applications`, if macOS Gatekeeper blocks it (or reports it as damaged), run once in Terminal:
    ```bash
    xattr -dr com.apple.quarantine /Applications/Kairos.app
    ```

---

## 🌍 Platforms

| Platform | UI & Engine | Calendar & Alarm Integration |
|---|---|---|
| **macOS** | Compose Multiplatform (`:desktopApp` + `:shared`) | Native **Apple Calendar (EventKit)** via JXA, **Google Sign-In (OAuth 2.0 PKCE) & Google Calendar Sync**, ICS/WebCal feeds, macOS Menu Bar Tray, Always-On-Top Alarm Window, `.dmg` installer |
| **Windows** | Compose Multiplatform (`:desktopApp` + `:shared`) | Local calendars, **Google Sign-In (OAuth 2.0 PKCE) & Google Calendar Sync**, ICS/WebCal feeds, System Tray + Always-On-Top Alarm Window, `.msi` & `.exe` installers |
| **Linux** | Compose Multiplatform (`:desktopApp` + `:shared`) | Local calendars, **Google Sign-In (OAuth 2.0 PKCE) & Google Calendar Sync**, ICS/WebCal feeds, `notify-send` + System Tray, `.deb` & portable `.tar.gz` |
| **iOS** | SwiftUI host (`iosApp/`) + Compose Multiplatform (`KairosShared`) | Native **EventKit (`EKEventStore`)**, **Google Sign-In (OAuth 2.0 PKCE) & Google Calendar Sync**, `UNUserNotificationCenter`, ICS/WebCal feeds |
| **Android** | Jetpack Compose (`:app`) | `CalendarContract`, **Google Sign-In & Two-Way Google Calendar Sync**, AlarmManager, AppFunctions (API 36+), Glance Widgets, Firebase AI (Gemini Nano + Cloud) |
| **Wear OS** | Wear Compose (`:wear`) | Watch Face Complications, Tiles, Standalone/Synced Event Alarms |

---

## ✨ Key Features

- **Unmissable Full-Screen Alarms**: Dedicated always-on-top alarm window on Desktop and full-screen wake alerts on Android & Wear OS.
- **Google Sign-In & Two-Way Google Calendar Sync**: Connect your Google account across **Android** (Google Identity Authorization API) and **macOS / Windows / Linux / iOS** (OAuth 2.0 PKCE) to sync Google Calendars & events, extract Google Meet / Zoom / Teams links, and create events directly in Google Calendar.
- **Smart Calendar Sync**: Native Apple Calendar (macOS/iOS EventKit), Android `CalendarContract`, Google Calendar API v3, and cross-platform ICS/WebCal subscriptions with `RRULE` expansion.
- **Smart Alarm Rules & Challenges**: Conditional rules (`SKIP_ALARM`, `OVERRIDE_OFFSET`, `VIBRATE_ONLY`, `FORCE_RING`, `REQUIRE_CHALLENGE`), cascading alerts, vacation pause, and anti-snooze math challenges.
- **AI-Powered Daily Summaries & Chat**: On-device Gemini Nano + Firebase AI on Android, plus offline briefing & optional Gemini REST API chat on macOS, Windows, Linux, and iOS.
- **Android-Compatible Backups**: Export and restore settings, alarm rules, ICS subscriptions, and checklists via `KairosBackupCodec` JSON across platforms.
- **Full Wear OS Integration**: Complications, Tiles, and on-body alarm sync.

<p align="center">
  <img src="/images/watch1.webp" width="200">
  <img src="/images/watch2.webp" width="200">
  <img src="/images/tile.gif" width="300">
</p>

---

## 🎬 AI Assistant in Action

<p align="center">
  <a href="/images/ai-demo.mp4"><img src="/images/ai-demo.gif" width="720" alt="Kairós AI assistant demo: daily briefing, streamed chat answers and an event created through tool calling"></a>
</p>

1. **Daily briefing** generated from today's calendar events.
2. **Streamed chat answers** grounded in the user's agenda ("How is my agenda today?", "What time should I sleep?").
3. **Tool calling**: "Schedule dentist Wednesday, 10am" triggers `create_event`, which is a `CRITICAL` action and asks for confirmation before the event is saved to the calendar.

<sub>Click the animation for the full-quality video. Recorded on an Android emulator; model responses come from a scripted stand-in for the Gemini backend, so the UI and tool-calling flow are real but the answers are pre-written.</sub>

---

## 📱 Screenshots

<p align="center">
  <img src="/images/screenshot-home.webp" width="220" alt="Home: the day's events as alarm cards">
  <img src="/images/screenshot-alarm.webp" width="220" alt="Full-screen event alarm">
  <img src="/images/screenshot-settings.webp" width="220" alt="Alarm settings">
  <img src="/images/screenshot-ai-chat.webp" width="220" alt="AI assistant chat">
</p>

<sub>Store listing graphics (feature graphic and framed screenshots in all 10 supported languages) live in `fastlane/metadata/android/<locale>/images/`.</sub>

---

## 🛠 Tech Stack

- **Language**: 100% Kotlin (Kotlin Multiplatform)
- **UI**: Jetpack Compose & Compose Multiplatform (Android, Wear OS, macOS, Windows, Linux, iOS)
- **Architecture**: MVVM + MVI, Clean Architecture, Multi-module (`bridge`/`impl` + KMP `:shared`)
- **Navigation**: Navigation 3 (`NavDisplay` + `NavBackStack`), via an `AppNavigator` seam
- **Async & Networking**: Kotlin Coroutines + Flow, Ktor Client (CIO / Darwin), Retrofit / OkHttp (Android)
- **Persistence & Background**: DataStore, Room, WorkManager, AlarmManager, JSON (`kotlinx.serialization`)
- **DI**: Hilt (Android / Wear OS)
- **AI**: Firebase AI (Gemini Pro/Flash) & Gemini Nano (Android) + Gemini REST API (Desktop & iOS)
- **System**: Android AppFunctions (API 36+), Apple EventKit (macOS & iOS), Wearable Data Layer
- **Testing**: JUnit4, `kotlin.test`, Robolectric, Turbine, MockK

---

## 🏗 Architecture

### Multi-Module Structure

```
kairos-app/
├── shared/                     → KMP shared domain/data engine (ICS/RRULE, AlarmEngine, Insights,
│                                  Gemini REST AI, EventKit/Desktop/iOS bridges) + Compose Multiplatform UI
├── desktopApp/                 → Compose Desktop app for macOS (.dmg), Windows (.msi/.exe), Linux (.deb)
├── iosApp/                     → Xcode SwiftUI host app embedding KairosShared.framework
├── app/                        → Android composition root: MainActivity, AppNavigator impl, Widgets, Receivers
├── core/                       → Android foundation: analytics, permissions, alarm scheduling/sound, wear sync
├── core/data/                  → Android shared domain/data layer (Room, CalendarContract, Google Auth/Calendar API, Retrofit, WorkManager)
├── core/model/                 → KMP pure Kotlin domain models (Event, AlarmRule, KairosBackupCodec, …)
├── core/navigation/            → KMP `AppNavigator` / `FeatureNavKey` / `BaseIntent` contracts
├── core/ui/                    → KMP shared design system (KairosTheme, Dimensions, Typography)
├── core/billing/{bridge,impl}/ → Billing/subscription contract + implementation
├── feature/calendar/{bridge,impl}/ → Home screen, event CRUD, import/manage calendars, auth
├── feature/settings/{bridge,impl}/ → Settings screen, permission gating
├── feature/ai/{bridge,impl}/       → AI agent, chat history, daily briefing
├── feature/alarm/impl/             → Alarm MVI (screen itself lives in `app/`, shared with `wear/`)
├── wear/                       → Wear OS UI, Tiles, Complications
├── build-logic/                → Convention plugins (`kmp-library`, `kmp-compose`, `android-*`)
└── gradle/                     → Version catalog (`libs.versions.toml`)
```

> See [KMP.md](KMP.md) for detailed Kotlin Multiplatform & Desktop/iOS setup notes.

### MVVM + MVI Pattern

The app uses **unidirectional data flow** across all features:

```
View (Compose) ──EventIntent──▶ ViewModel ──▶ UseCases / Repositories
       ▲                            │
       │                            ▼
       └──── UiState (StateFlow) ───┘
             (Includes SideEffects)
```

---

## 🤖 AI Agent Architecture

The Android app integrates an **AI Agent** using a **hybrid approach**:
- **Cloud-hosted (Gemini Pro/Flash)**: Used for complex tasks like "Function Calling" (executing actions).
- **On-Device (Gemini Nano)**: Used for privacy-sensitive tasks like the **Daily Briefing**, utilizing the device's hardware for inference (`InferenceMode.PREFER_ON_DEVICE`).

On **macOS, Windows, Linux, and iOS**, `KairosAiService` provides offline daily briefings and agenda Q&A out of the box, and connects to the Gemini REST API when a Gemini API Key is configured in **Settings**.

### Risk Levels

| Level | Behavior | Example |
|---|---|---|
| `SAFE` | Executes immediately, no feedback | `SearchTool` → search events |
| `MODERATE` | Executes immediately + snackbar notification | `ToggleGlobalAlarmsTool` → toggle alarms |
| `CRITICAL` | Pauses, saves intent in `pendingAIAction`, requires explicit user confirmation | `CreateEventTool` → create calendar event |

---

## 🏁 Getting Started

### Prerequisites
- JDK 21
- Android Studio / IntelliJ IDEA (with Android SDK 37 for `:app` / `:wear`)
- Xcode 15+ (on macOS, for `iosApp/`)

### Clone & Run
```bash
git clone https://github.com/tonimadev/kairos-app.git
cd kairos-app
```

- **Desktop (macOS / Windows / Linux)**:
  Optional: configure `GOOGLE_DESKTOP_CLIENT_ID` and `GOOGLE_DESKTOP_CLIENT_SECRET` in `local.properties` or environment variables to enable Desktop Google Sign-In.
  ```bash
  ./gradlew :desktopApp:run
  ```
- **Desktop Installers**:
  ```bash
  ./gradlew :desktopApp:packageDmg   # macOS (.dmg)
  ./gradlew :desktopApp:packageMsi   # Windows (.msi)
  ./gradlew :desktopApp:packageExe   # Windows (.exe)
  ./gradlew :desktopApp:packageDeb   # Linux (.deb)
  ```
- **iOS**: open `iosApp/iosApp.xcodeproj` in Xcode and run on Simulator or Device.
- **Android & Wear OS**:
  ```bash
  ./gradlew :app:installDebug
  ./gradlew :wear:installDebug
  ```

### Testing and Quality
- KMP unit tests: `./gradlew :core:model:jvmTest :shared:jvmTest`
- Android/Wear unit tests: `./gradlew testDebugUnitTest`
- Full style & static analysis: `./gradlew spotlessCheck sortDependencies detekt`

---

## 🤝 Contributing
Contributions are welcome! Make sure to run `./gradlew spotlessApply sortDependencies` before opening a Pull Request.

---
- **Website**: [https://ipirangatech.com](https://ipirangatech.com)
- **Privacy Policy**: [https://ipirangatech.com/kairos-policy/](https://ipirangatech.com/kairos-policy/)

Developed by **tonimadev**
