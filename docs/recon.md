# Recon map: Paisa (Android expense manager)

Sources used (public only): its-foss article (2024-06), Microsoft Store listing text,
AlternativeTo entry, Product Hunt launch page. Not read: the GitHub README, the Play listing
screenshots, the app itself. Screens below are therefore INFERRED from public descriptions.
For closer parity, send screenshots from your own phone.

Core loop: add an income/expense with a name, a category and an account, then see it on the
home screen, in a list and in a category graph.

## Screens
| ID | screen | purpose |
| --- | --- | --- |
| S01 | Home | account cards, month summary, recent transactions |
| S02 | Transactions | list filtered daily / weekly / monthly / yearly, search |
| S03 | Overview | category graph for a period |
| S04 | Add / edit transaction | name, amount, category, account, date, note |
| S05 | Accounts | add, edit, delete |
| S06 | Categories | add, edit, delete, custom icon |
| S07 | Recurring | EMIs, subscriptions that post automatically |
| S08 | Settings | theme, currency, export |

## Flows
- F01 Add expense: S01 -> S04 -> save -> S01
- F02 Review month: S02 (month filter) -> S03
- F03 Set up an account: S08 -> S05
- F04 Set up a recurring bill: S08 -> S07

## Inferred data model
Account(name, type, balance), Category(name, icon, colour, income|expense),
Transaction(name, amount, type, category, account, date), Recurring(... frequency, next date).
Confidence: medium.

## Out of scope / not cloned
Its logo, icon art, copy, and brand colours. Cloud sync and bank links (none seen in public docs).
Size: M (a few weeks for the original; this port is a minimal first pass).
