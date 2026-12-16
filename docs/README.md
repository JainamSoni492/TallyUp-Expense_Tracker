# TallyUp — source-only zip

A native Android expense tracker (Kotlin, Jetpack Compose, Room). Written fresh, clean-room,
from the public description of the open-source "Paisa" expense manager. No code, assets,
icons or copy were taken from it.

## What's in the zip
- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/...` (strings, theme, colours, adaptive icon)
- `app/src/main/java/com/example/tallyup/...` (20 Kotlin files)
- `docs/` (this file, recon map, feature matrix)

No Gradle wrapper and no .idea files. Paste into an Android Studio project.

## Paste order
1. New project: "Empty Activity" (Compose), package `com.example.tallyup`, min SDK 26.
   Or open an existing project and use the same package name.
2. Replace `settings.gradle.kts`, root `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`.
3. Replace `AndroidManifest.xml`, and the files under `res/`
   (delete the template's `ic_launcher*` files and `values/themes.xml` / `colors.xml` first
   so nothing duplicates).
4. Delete the template's `MainActivity.kt` and `ui/theme/` folder; copy in the `java/` folder.
5. Gradle wrapper must be 8.7 or newer (AGP 8.5.2). Sync.

If Studio suggests newer versions of AGP, Kotlin, Compose BOM, Room or Navigation, accept them.
KSP's version must match the Kotlin version (`2.0.20` -> `2.0.20-1.0.25`).

## Rename / rebrand before you publish
Change `applicationId`, `namespace`, the app name in `strings.xml`, the icon and the colours.
"TallyUp" is a placeholder: run a trademark and Play Store name search first.

## Not verified
This was written without an Android SDK, so it has not been compiled or run.
Expect to fix a few small compile errors on first sync (missing import, API rename).

## Phase 2 correction: Accounts structure
- Bottom navigation: Home, Accounts, Reports, Search. Settings is the gear on Home.
- Home shows the summary card and recent transactions only (no account list).
- Accounts tab: swipeable cards (icon, name, holder/subtitle, balance), a trailing "Add account" card, and
  the selected account's recent activity underneath. Tap a card to open its details.
- Account details: balance card, All/Income/Expense/Transfers filter chips, history grouped by day.
  Only rows that affect the account appear; a transfer shows as "to X" (minus) on the source and
  "from Y" (plus) on the target.
- Balances are never stored. They are computed in `util/Ledger.kt` as starting balance plus every
  transaction's effect, so add / edit / delete / transfer cannot leave them out of sync.
- Transfers are a transaction with `transferAccountId` set. They are excluded from income, expense,
  Reports and the Home summary.
- Database v3 (migration 2->3 adds `accounts.holder` and `transactions.transferAccountId`; no data is dropped).
- Deleting an account that has transactions (including incoming transfers) requires moving them to another
  account first; the dialog previews the target's new balance.
- Unit tests for the balance rules: `app/src/test/.../LedgerTest.kt` (run with `./gradlew testDebugUnitTest`).

## Phase 3 additions
- **Categories**: deleting a category that transactions or recurring entries use now asks where to move them
  (same type only) and does move + delete in one database transaction. Renaming keeps the id, so history follows.
  Unused categories delete after a confirmation. (`CategoriesScreen.kt`, `MainViewModel.deleteCategory`)
- **Import CSV** (Settings > Data > Import CSV): system file picker, header auto-detection with manual column
  mapping, preview of valid / invalid / suspected-duplicate rows, tick-to-import-anyway for duplicates, optional
  creation of missing accounts and categories, one atomic database transaction, final summary.
  (`util/CsvParser.kt`, `util/CsvImport.kt`, `ui/ImportCsvScreen.kt`, `MainViewModel.commitImport`)
- Duplicate key: date + type + amount + normalised title + account (+ destination for transfers).
- **Paisa compatibility is NOT verified.** No real Paisa export was available. Column names are matched against a
  generic alias list plus this app's own export header. Send a real exported file to confirm / adjust.
- No schema change in Phase 3: database stays at v3, no migration needed.
- Tests: `CsvImportTest.kt` (written, not yet run: no Kotlin/Android toolchain was available).

## Import / Export (JSON and CSV)
Settings > Data has four entries: Export to CSV, Import CSV, Export JSON backup, Import JSON.
- **Export JSON** (`util/Backup.kt`, `MainViewModel.exportJson`): format `tallyup-backup` v1 with accounts (incl.
  starting balance, holder, colour, icon), categories, transactions (kind, amount, millisecond date, note, location,
  transfer target, stable `uid`) and recurring entries. Transactions without an identity get a random one first, in
  the same database transaction as the read, so every later export and re-import recognises the same rows.
  Not included: receipt photos, theme and currency settings.
- **Import JSON**: auto-detects a Paisa backup or a TallyUp backup. Preview shows account matching, warnings,
  valid / invalid / duplicate rows (tick a duplicate to import it anyway). One database transaction; any failure rolls back.
  It only ADDS: nothing existing is deleted or overwritten. (One exception: an empty existing account such as the
  starter Cash adopts a TallyUp backup's starting balance so a restore reproduces balances.)
- **Duplicates**: same id (Paisa uuid / TallyUp uid) -> same transaction with identical millisecond timestamp ->
  same day/amount/title/account against older rows that have no id (e.g. earlier CSV imports; "possible duplicate").
- **Paisa JSON mapping** (checked against ONE real backupVersion 3 file): type 0 expense, 1 income, 2 transfer
  (fromAccount -> toAccount); Paisa `bankName` becomes the account name and Paisa `name` the holder (Paisa account
  names collide, bank names don't); categories matched by name + type (same-name duplicates merge); `uuid` links
  everything. Not imported: tags, loans, budgets, goals, places, people, images, achievements, stored account
  `amount`, currencies/exchange rates, Paisa icons (colours are kept).
- **Database v4**: migration 3->4 adds nullable `transactions.externalId` plus an index. No data is touched.
- Export CSV fix: amounts are written as plain decimals (previously a large amount could be written as `1.0E7`).
- **Paisa CSV is still unverified**: no real Paisa CSV sample has been seen. Import CSV uses flexible column mapping.

## Phase 4 Part 1: dashboard, analytics, Money & Tools
**Status: written but NOT compiled or run.** The environment this was written in had no Kotlin compiler and no Android SDK,
so nothing below has been built, installed or tapped through. Run `./gradlew testDebugUnitTest assembleDebug` first and expect a
few small compile fixes (see "Risk areas").

- **No schema change.** Database stays at v4, no migration. Models/DAOs/Backup/CSV code are untouched, so import/export is unaffected.
  The only new stored value is the dashboard card order/visibility, kept in DataStore (`dashboard_layout`) with the other settings.
- **Home** (`ui/HomeScreen.kt`, `ui/DashboardCards.kt`): the existing hero card (now also Savings and savings rate) and the existing
  transaction rows are kept. New cards: Trend, Weekly, Last 30 days, Categories, Recurring & upcoming, Accounts, Net worth, Calendar heatmap,
  Places, Analytics. Tune icon opens a dialog to reorder and hide cards ("Reset" restores the default). Grid icon opens Money & Tools.
- **Analytics** (`ui/AnalyticsScreen.kt`, opened from the Reports tab, the dashboard cards or Money & Tools): range filter (7/30/90 days, 12 months,
  this year, custom), income vs expense by day/week/month/year, spending trend vs previous period, category distribution (tap a category to
  highlight), weekly vs last week, last 30 days vs the 30 before, account balance history, month calendar heatmap, upcoming recurring payments.
  Line charts: touch/drag for exact values. Bar charts: tap a bar.
- **Calculations** are all in `util/Analytics.kt` (pure Kotlin, no Android classes) and `util/DashboardLayout.kt`. Transfers are excluded from
  every income/expense figure; only account balance history includes them (they move balances). Nothing is estimated: empty days are real zeros,
  and a series with no data (previous month with no transactions, no upcoming recurring entries) is omitted rather than drawn flat.
- **Money & Tools** (`ui/ToolScreens.kt`): Categories, Recurring, Analytics, Assets (net worth by account) and Places (grouped by saved location;
  tap one to see its transactions) open real screens. Budgets, Loans, Goals, Bill Splitter, Labels, People and Spending Habits open a
  "Coming soon" screen because their data does not exist in the database yet. Their dashboard cards say "Coming soon" instead of showing fake zeros,
  and the Budget vs actual chart shows an explanation instead of a chart.
- Net worth = sum of positive account balances (assets) minus sum of negative balances (liabilities). Loans are not included yet.
- Tests (written, not yet run): `AnalyticsTest.kt`, `DashboardLayoutTest.kt`.

### Risk areas to check on first build
- `ui/Charts.kt` uses `rememberTextMeasurer` / `drawText` (Compose UI 1.7 via BOM 2024.09). It opts in to `ExperimentalTextApi`; if your toolchain reports that annotation as missing, delete the `@file:OptIn` line and its import.
- Some icons (`ShowChart`) may show deprecation warnings on newer icon libraries; they are warnings, not errors.
- The dashboard computes its figures on the main thread in `remember`. Fine for thousands of rows; move to a ViewModel flow on `Dispatchers.Default` if the Home screen ever feels slow on a very large history.
