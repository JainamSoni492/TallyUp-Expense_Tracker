# Quick Expense (lock screen / notification / tile / shortcut)

STATUS: written, NOT compiled or run (no Kotlin compiler, Android SDK or device in the authoring environment).
Run `./gradlew assembleDebug` and `./gradlew test`, then walk the checklist below on a phone.

## What Android allows
* On a phone with a PIN/pattern/password/biometric lock, Android runs NO notification action, tile or app screen
  until the user unlocks. This cannot be bypassed and the code does not try (the entry activity is not
  `showWhenLocked`). Typing into a notification's reply box on a locked secure phone also asks to unlock first.
* Fastest legal flow: pull the shade, tap Expense, unlock (fingerprint/face), the entry sheet is already open with
  the keyboard up. With only a swipe lock, no unlock beyond the swipe is needed.
* Third-party apps cannot add their own lock-screen shortcut slots (those are system-owned), so none is claimed.

## Entry points
1. Persistent silent notification (Settings > Quick expense): actions Expense / Income / "Type it".
   "Type it" saves a line such as `250 lunch`, `lunch 250`, `+50000 salary` with the remembered account without
   opening any screen, then shows a result notification with Undo (amount hidden on a locked screen).
2. Quick Settings tile "Quick expense" (can be added from Settings on Android 13+).
3. Long-press the app icon: Add expense / Add income.

## Data path
`QuickSaver` inserts a normal `Txn` into the existing Room database (balances, budgets, dashboard, analytics,
JSON/CSV export read it like any other). The save token is stored as the transaction's `externalId`; a repeated
token is reported as already saved, inside one database transaction, so double taps/re-delivery cannot duplicate.
Undo only deletes the row that still carries that token.
