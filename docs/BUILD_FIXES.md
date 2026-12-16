# Build fixes on top of the icon_library version

Two real Kotlin compile errors (they existed in BOTH the icon_library and quick_expense zips):

1. `util/CsvImport.kt` ~line 247: `continue` inside a `run { }` lambda ("break continue in inline lambdas is
   experimental" on Kotlin 2.0.20). Rewritten as a plain `if` + `continue`. Behaviour unchanged.
2. `util/ToolRules.kt` ~line 349-350 (`settlementMove`): `BalanceMove(...)` was called positionally, which shifted every
   argument by one (first parameter is `id`). Now uses named arguments. Behaviour is what the code intended.

Checked here (Kotlin 2.0.20 compiler + JUnit, outside Android):
* pure layer (models, util, backup, CSV, ledger, icon index, quick-entry rules): compiles, all 121 unit tests pass
* DAOs / repository / migrations: compile against stubbed Room; migration 5->6 matches the entities
* no duplicate top-level declarations, no broken project imports, every @resource / R.x reference exists

NOT checked here (no Android SDK / Compose in the sandbox): all Compose UI, Activities, services, receivers.
Run `./gradlew assembleDebug` and `./gradlew testDebugUnitTest` on your machine.
