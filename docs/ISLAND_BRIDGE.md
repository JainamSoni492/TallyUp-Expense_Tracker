# Dynamic island bridge (Expressive Cutout -> this app)

STATUS: written, NOT compiled or run (no Kotlin compiler / Android SDK in the authoring environment).

`quick/QuickTxnProvider.kt` is a content provider (authority `<applicationId>.quicktxn`, i.e.
`com.example.tallyup.quicktxn`) used by the Expressive Cutout island app's "Transaction" shortcut.

* `snapshot`: live accounts + categories + last used choices + currency symbol. Nothing is copied, so a category
  added or renamed here shows in the island the next time its form opens (and again at the name/category steps).
* `save`: one transaction through `QuickSaver` (same path as Quick Expense). Date is "now", no location.
  The token makes a retry harmless.
* No table is exposed. Only the package in `ALLOWED_CALLERS` (`com.ekoehler.expressivecutout`) may call;
  if you change the island's applicationId, change it there too.
* Works on a locked screen once the phone was unlocked after boot (the database lives in credential-encrypted storage).

## Transfer and pending (added)

All calls need a unique `token` per entry (reuse it on retry). `amount` is a Double, ids are Long.

* `transfer`: `token`, `amount`, `fromAccountId`, `toAccountId`, optional `title`.
* `save` (expense/income): optionally add `pendingName` (String) and `pendingAmount` (Double, less than `amount`).
  Leave both out when the user skips the step.
* `pending` (on its own): `token`, `amount`, `pendingName`, `toGive` (Boolean), `accountId`.
* `snapshot` now returns `features` (String array) so the island can show only what is supported.

## Location and category order (added)
* `save` now adds a location by itself (see PRIVACY_AND_LOCATION.md). The island sends nothing extra.
* `snapshot` returns categories most-used first.
