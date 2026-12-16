# Phase 4 Part 2: Money & Tools

STATUS: written but NOT compiled or run. The authoring environment had no Kotlin compiler, Android SDK
or network, so `./gradlew assembleDebug` and `./gradlew test` still have to be run on a machine that has them.
Only two static scripts were run (see "Checks that were run").

## Money model (how nothing is counted twice)
* Loans, repayments, bill money fronted by me, and settlements are NOT transactions. Each writes at most one
  `balance_moves` row (unique on source + sourceId). Account balance = starting balance + transactions + moves.
  They therefore never appear in income, expense, budget or habit totals.
* A bill's own share (when I paid from an account) is one ordinary expense transaction linked to the bill.
  The rest I fronted is a move; settlements bring it back. Net effect on the account = my share only.
* Goal contributions/withdrawals only earmark money: no transaction, no move, no balance change.
  A linked account limits how much can be earmarked (balance minus money already earmarked there).
* Net worth = account balances + manual items + outstanding loans. Goals are not added. A manual item named like
  an account is refused.
* Recurring posting is idempotent: unique index (recurringId, recurringDue) + INSERT IGNORE, in one transaction;
  runs on app start and every time the app returns to the foreground.

## Database
Version 5. `MIGRATION_4_5` only adds: 15 tables, 2 nullable columns on transactions, 1 defaulted + 1 nullable
column on recurring, 1 unique index, and a "Me" person. `scripts` not needed; verified statically by
`tools/check_schema.py` (entities vs DDL) – Room still validates the schema at first launch.

## Backup
Format version 2 = version 1 + optional `extras` (people, budgets, loans, repayments, goals, goal entries, bills,
shares, settlements, labels, tags, assets, values; records link by uid). Version 1 files still import. Moves are
rebuilt on import, never stored. Re-importing the same file adds nothing (uid match). CSV export/import unchanged.
