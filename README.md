# TrailLog

A native Android outdoor activity tracker built as a skills showcase.
Record hikes, runs, rides, and walks with live GPS tracking, review each
route on a map with elevation and weather, attach photos and checkpoint
scans mid-activity, and export everything — all with a Jetpack Compose
UI that adapts to phones, tablets, large screens, and foldables.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/history.png" width="270" alt="Activities history with type filter chips, monthly summary, and route sparklines"><br><b>Activities</b></td>
    <td align="center"><img src="docs/screenshots/record.png" width="270" alt="Record screen with live map centered on the current location"><br><b>Record</b></td>
    <td align="center"><img src="docs/screenshots/detail.png" width="270" alt="Activity detail with route map, stats, and elevation chart"><br><b>Detail</b></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/settings.png" width="270" alt="Settings with theme, dynamic color, units, and simulator toggles"><br><b>Settings</b></td>
    <td colspan="2">Recordings can be renamed, filtered by activity type on the history screen, exported as GPX, shared as text, or added to the calendar. The monthly summary card always reflects the active filter.</td>
  </tr>
</table>

## Architecture

Clean Architecture split into three Gradle modules:

- `:core:domain` — pure Kotlin Multiplatform. Models, track statistics
  (`TrackMath` with glitch filtering), repository ports, settings,
  formatters, and GPX export. No Android APIs, no `java.time`, no
  locale-sensitive formatting: this module could target any platform.
- `:core:data` — KMP data layer. SQLDelight database, DataStore
  settings, and Ktor clients for the Open-Meteo weather API and the
  Nominatim reverse-geocoding API (both keyless public APIs). Still no
  Android dependencies.
- `:app` — Android only. Compose UI, the recording foreground service,
  CameraX + ML Kit capture, WorkManager sync, the Glance widget,
  Health Connect, biometric gate, and adaptive layouts. Every platform
  capability sits behind a domain port (`LocationProvider`,
  `SyncScheduler`, `HealthPort`, …).

```text
:app ──► :core:data ──► :core:domain
  └────────────────────► :core:domain
```

Dependency injection is Koin (no Hilt, by design: every shared-layer
library is Kotlin Multiplatform compatible — Koin, Ktor, SQLDelight,
DataStore preferences-core, coroutines, kotlinx-datetime and
kotlinx-serialization).

## Android features on display

| Area | What is demonstrated |
| --- | --- |
| Compose UI | Material 3, type-safe Navigation Compose routes, adaptive rail/column layouts, fold posture detection (`rememberFoldInfo`) with hinge-aware Record screen panes |
| Location | Fused Location (`LocationProvider` port) with high-accuracy priority, GPS fallback, glitch filtering, background-while-recording |
| Foreground service | Location-type FGS with live notification, Pause/Resume/Finish actions, deep link back into the Record screen |
| Maps | osmdroid OpenStreetMap rendering (no API key), post-layout camera moves, follow/recenter, route casing + markers |
| Camera | CameraX photo capture with FileProvider sharing, ML Kit barcode scanning checkpoints, torch toggle |
| Background work | WorkManager one-time processing (place name, weather cache, Health Connect write, widget refresh, completion notification) with retry, plus 12-hour periodic sync |
| Home widget | Glance widget showing the last activity, tap-to-open deep links |
| Health | Health Connect exercise-session write behind a port |
| Security | Optional biometric app lock (`BiometricPrompt`), backup/device-transfer excluded via `dataExtractionRules`, `allowBackup=false` |
| Sharing & export | Text share sheet, GPX export via FileProvider, calendar insert intent |
| Permissions | Runtime location (fine/coarse), notifications, camera, activity recognition — each with in-app rationale and Settings deep links |
| Data | SQLDelight schema with indexed queries and sampled sparklines, DataStore settings (theme, dynamic color, units, demo simulator), pause-excluded elapsed time persisted per activity |
| Networking | Ktor with timeouts/retry/content negotiation, `expectSuccess`, hourly-nearest weather selection, archive API for older activities |

## Foldables and large screens

- Screens reflow at the 600dp / 840dp breakpoints: bottom bar becomes a
  navigation rail, history becomes a two-pane layout, and detail gains a
  wider content column.
- The Record screen reads the hinge bounds from `rememberFoldInfo`:
  in tabletop posture the map pane and control pane split at the hinge,
  and in book posture they split side by side at the hinge fraction.
- One `Scaffold` hosts the nav graph at every size, so folding or
  unfolding never recreates screens or loses map state.

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/fold-history.png" width="380" alt="Pixel 10 Pro Fold unfolded: navigation rail and two-column activity grid"><br><b>Unfolded — rail + grid</b></td>
    <td align="center"><img src="docs/screenshots/fold-tabletop.png" width="380" alt="Pixel 10 Pro Fold half-opened in tabletop posture: map and controls split at the hinge"><br><b>Tabletop — hinge split</b></td>
  </tr>
</table>

Captured on a Pixel 10 Pro Fold AVD (API 37). Posture was set with
`adb emu posture 2` (half-opened) and `adb emu posture 3` (opened).

## Simulator mode

Settings → *Simulator demo points* generates a synthetic moving track
so the recording flow can be demoed on an emulator without GPS. It is
off by default, and the UI badges it wherever it affects data (Record
panel, live stats, notification). Emulator GPS fixes still appear on
the idle Record map.

## Building

Requires JDK 17+ (the build runs on Android Studio's bundled JBR) and
an Android SDK with compile SDK 37.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" # macOS example
./gradlew :app:assembleDebug
./gradlew :core:domain:testAndroidHostTest :core:data:testAndroidHostTest :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest   # needs a connected device or emulator
./gradlew :app:lintDebug
```

Versions (see `gradle/libs.versions.toml`): AGP 9.5.3, Kotlin 2.5.0,
Gradle 9.9.2, Compose BOM 2026.12.00, compileSdk 37.2, minSdk 26.

## Tests

63 tests cover the areas most likely to regress:

- `:core:domain` (20) — track statistics edge cases (GPS glitches, pause
  gaps, elevation noise), locale-invariant formatters, GPX export.
- `:core:data` (14) — Open-Meteo and Nominatim clients against a mock
  HTTP engine, plus repository round-trips on an in-memory SQLDelight
  database (ordering, sparkline sampling, delete cascades).
- `:app` unit tests (26, Robolectric) — the recording state machine
  (start, pause re-anchoring, pause-excluded elapsed time, finish,
  discard, flush retry, GPS-loss banner, simulator mode) and the
  History and Detail ViewModels against in-memory fakes.
- `:app` connected tests (3) — Compose UI tests for the history type
  filter: chips appear only for types with activities, selecting a chip
  filters both the list and the monthly total, and a single activity
  shows no chips.

## Known limitations

- The SQLDelight schema has a migration path (`1.sqm` establishes it);
  the first real schema change still needs its migration file written
  and tested against an existing database.
- Photo capture and barcode scanning need a device/emulator with a
  camera. On a camera-less emulator the Capture screen shows the
  CameraX initialization error instead of raw preview.
- The biometric prompt and Health Connect write need a device with
  enrolled biometrics / the Health Connect app; both degrade gracefully
  when unavailable.
- Fold posture layouts are implemented against `rememberFoldInfo`
  and exercised on a Pixel 10 Pro Fold AVD (unfolded and half-opened
  tabletop), but not on physical foldable hardware.

## License

MIT — see [LICENSE](LICENSE). Copyright (c) 2026 Greg Moyer.
