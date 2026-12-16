# TallyUp

A private, offline expense tracker for Android, built with Kotlin, Jetpack Compose and Room.
Everything you enter stays on your phone: no account, no ads, no servers.

[![Build debug APK](https://github.com/JainamSoni492/TallyUp-Expense_Tracker/actions/workflows/build.yml/badge.svg)](https://github.com/JainamSoni492/TallyUp-Expense_Tracker/actions/workflows/build.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

## Features

- **Transactions**: expenses, income and transfers between accounts, with category, note, date and time, place and receipt photo
- **Accounts**: swipeable bank-card style accounts; hold a card (or tap *Order*) and drag it up or down to reorder
- **Customizable home dashboard**: hold any card and drag it anywhere, resize it with the corner handle (half or full width, small, normal or large); text and charts scale with the card
- **Insights**: monthly summary, trend line, weekly comparison, last 30 days, category breakdown and a calendar heatmap
- **Money tools**: budgets, goals, loans, pending money (to give or get), recurring entries, net worth, labels and people
- **Quick expense**: add an entry from a notification, Quick Settings tile or app shortcut without opening the app
- **Data**: CSV import and export, JSON backup and restore
- **Privacy**: all data is stored locally; optional app lock

## Built with

[![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com)

Kotlin, Jetpack Compose (Material 3), Room database, DataStore, Navigation Compose and Coroutines.

## Build and run

Requirements: [Android Studio](https://developer.android.com/studio) (recent stable), JDK 17 (bundled with Android Studio) and an Android 8.0+ (API 26) device or emulator.

1. Clone the repository
   ```
   git clone https://github.com/JainamSoni492/TallyUp-Expense_Tracker.git
   cd TallyUp-Expense_Tracker
   ```
2. Open the cloned folder in Android Studio and wait for Gradle sync to finish
3. Plug in a phone (with USB debugging on) or start an emulator, then press **Run**

Or from a terminal: `./gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/`.

## Project layout

```
app/src/main/java/com/example/tallyup/
  ui/        Compose screens (home dashboard, accounts, transactions, tools, settings)
  data/      Room database, DAOs, models and settings store
  util/      Pure Kotlin logic (analytics, ledger, dashboard layout, CSV and backup)
  quick/     Quick expense (notification, tile, shortcut)
  security/  App lock and privacy settings
docs/        Design notes and feature list
```

## Contributing

Bug reports and ideas are welcome: [open an issue](https://github.com/JainamSoni492/TallyUp-Expense_Tracker/issues).
Pull requests are welcome too; please keep changes focused and run `./gradlew test` first.

## License and credits

TallyUp is released under the **GNU General Public License v3.0**, see [LICENSE](LICENSE).

The visual design (palette, typography, card styling, navigation dock and bundled fonts) is adapted from
[Kanri](https://github.com/omkarnub/Kanri) by Omkar Nub, also GPL-3.0. See
[NOTICE-UI-ATTRIBUTION.md](NOTICE-UI-ATTRIBUTION.md). Icons are from Material Design Icons
(see `app/src/main/assets/icons/LICENSE-MDI.txt`).

Made by [@JainamSoni492](https://github.com/JainamSoni492).
