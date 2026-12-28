# Kairós Kotlin Multiplatform (macOS, Windows, Linux, iOS & Android)

Kairós now shares its core domain models, design system, ICS/RRULE engine, alarm scheduler, meeting insights, AI assistant, and adaptive Compose Multiplatform UI across **macOS**, **Windows**, **Linux**, **iOS**, and **Android**, while keeping the existing Play Store `:app` and `:wear` Android apps untouched.

## Modules

| Module | Targets | Purpose |
|---|---|---|
| `:core:model` | `jvm`, `iosArm64`, `iosSimulatorArm64` | Pure Kotlin domain models, `AlarmRuleEvaluator`, `MathChallengeGenerator`, `OfflineBriefingGenerator`, `KairosBackupCodec` |
| `:core:ui` | `androidLibrary`, `jvm`, `iosArm64`, `iosSimulatorArm64` | Shared `KairosTheme`, `Dimensions`, `Typography`, `parseMarkdownToAnnotatedString` |
| `:shared` | `androidLibrary`, `jvm`, `iosArm64`, `iosSimulatorArm64` | KMP engine (ICS/RRULE, Ktor sync, JSON storage, AlarmEngine, Gemini REST AI, platform bridges) + adaptive Compose Multiplatform UI (`KairosMultiplatformApp`) |
| `:desktopApp` | `jvm` (Compose Desktop) | Native Desktop app for macOS, Windows & Linux with System Tray / Menu Bar, Always-On-Top Alarm window, `.dmg`/`.msi`/`.deb` packaging |
| `iosApp/` | iOS (SwiftUI + `KairosShared`) | Xcode host project embedding `MainViewController` with EventKit & `UNUserNotificationCenter` |

## Running & Packaging

### macOS (primary desktop target)
- Run directly from source:
  ```bash
  ./gradlew :desktopApp:run
  ```
- Build native `.dmg` installer (on macOS):
  ```bash
  ./gradlew :desktopApp:packageDmg
  ```
- **Apple Calendar (EventKit)**: On macOS, Kairós integrates directly with Apple Calendar via EventKit (`osascript -l JavaScript`) for reading and creating events. You can also add any Google Calendar / iCloud / Outlook `webcal://` or `https://` ICS URL in **Calendars → Add URL**.

### Windows & Linux
- Run directly:
  ```bash
  ./gradlew :desktopApp:run
  ```
- Package installers:
  ```bash
  ./gradlew :desktopApp:packageMsi   # Windows
  ./gradlew :desktopApp:packageDeb   # Linux
  ```

### iOS (macOS + Xcode)
Open `iosApp/iosApp.xcodeproj` in Xcode and run on Simulator or Device. Xcode automatically invokes `./gradlew :shared:embedAndSignAppleFrameworkForXcode` during build.

## Gemini AI Assistant (Desktop & iOS)
- Works **offline** out of the box for daily briefings and basic agenda Q&A.
- To enable full Gemini AI chat and natural-language event creation, paste your Gemini API Key in **Settings → Gemini AI Configuration**.

## Android-Compatible Backups
Backups exported from **Settings → Export Backup** use `KairosBackupCodec` (`KairosBackupPayload` JSON), so you can restore settings and checklists between Android and macOS/Windows/Linux/iOS.
