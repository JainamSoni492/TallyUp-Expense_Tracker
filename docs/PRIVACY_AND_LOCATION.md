# Automatic location, usage-ordered categories, fingerprint privacy mode

STATUS: written, NOT compiled or run (no Android SDK in the authoring environment). Run `./gradlew assembleDebug test`.

## Automatic location
* New transaction in the app: the place is looked up on its own. If location permission was never given, it is asked once.
  If you still saved without a place (and did not remove one on purpose), "where you are now" is added at save time.
* Island / notification "Type it" / quick-expense screen: `util/AutoPlace` finds the place with no UI.
  Name order: your saved place within 100 m (works offline) -> area name from OpenStreetMap -> temporary "lat, lon" label.
* Offline: the entry is saved at once with the temporary label. `util/PlaceRefiner` renames it to the real area name when
  the app opens and whenever the phone gets a network again (only the temporary label is ever replaced).
* No fresh GPS fix (indoors, background): the newest cached fix, or the last one TallyUp saw (up to 30 min old), is used.
* Android may refuse location reads to an app in the background. For the island, set TallyUp's location permission to
  "Allow all the time" (Settings > Apps > TallyUp > Permissions > Location). Without it the cached fix is used.

## Island categories in the order you use them
`QuickTxnProvider.snapshot` sorts categories by uses in the last 90 days, then all-time uses, then most recent use.
The island's wizard keeps that order (its own "recent" re-sort was removed).

## Fingerprint-unlock privacy mode (Settings > Privacy, off by default)
No lock screen of its own and no prompt. Whatever unlocked the PHONE decides what the app shows:
* phone unlocked with your fingerprint -> your real data
* unlocked with PIN / pattern / password (or no fingerprint unlock recently) -> a separate demo database
  (`tallyup_demo.db`): one Cash account, an income of 50 and three small expenses (edit `data/DemoData.kt`).

How: Android does not tell apps how the phone was unlocked, so `security/UnlockDetector` uses a keystore key that
only works within 60 s of a strong-biometric unlock. A fingerprint unlock makes the key usable; a PIN unlock does not.
* A receiver tests the key at the moment of unlock and remembers the answer until the screen turns off, so opening
  the app later still works, as long as TallyUp's process was alive. If it was not, the app tests when opened, which is
  right only within 60 s of the unlock.
* Needs Android 11+ and a screen lock. Face unlock counts only if the phone rates it as strong.
* The Privacy switch is not drawn while the demo shows. Island, quick entry and the notification always use real data.
* This depends on the phone maker's keystore; test it on your phone (unlock by PIN -> demo, by finger -> real).
