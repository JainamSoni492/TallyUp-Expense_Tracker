# Icon library

STATUS: written, NOT compiled or run in the authoring environment (no Kotlin compiler/Android SDK). Run
`./gradlew assembleDebug` and `./gradlew test`. The asset generator and the search rules were checked offline (see below).

## What is bundled
Pictogrammers Material Design Icons (MDI): 7,285 icons after removing 162 brand logos, stored in ONE asset,
`app/src/main/assets/icons/mdi.tsv` (2.1 MB; about 0.6 MB compressed in the APK). No new Gradle dependency.
Licence: Apache 2.0 (Pictogrammers Free License, copied to `assets/icons/LICENSE-MDI.txt`). Source: the MDI SVGs
that ship inside the `mkdocs-material` 9.7.6 Python package (the only copy reachable offline here).
Why MDI and not Google Material Symbols: Symbols are a variable font (not plain vector paths), cannot be fetched
offline here, and MDI is the collection Paisa uses. Filled/outline styles exist as separate icons (`-outline`).

## Stored keys (database / backups)
* Original keys (`restaurant`, `cart`, ... 28) are unchanged and still draw the same Material vectors.
* New icons are `mdi:<name>` (e.g. `mdi:bank-transfer`).
* Blank, unknown or removed keys draw the generic category icon. Nothing is rewritten on upgrade.
* DB v6 only adds `iconKey` to people, labels and asset_items (with defaults); JSON backups carry the key as an optional field.

## Using it
`IconPicker(selected, tint, onSelect)` (ui/IconPickerUi.kt) is the single picker. Accounts, categories, goals, labels,
people and assets use it. To show an icon anywhere: `AppIcons.get(key)`.

## Adding or refreshing icons
`python3 tools/icons/build_icon_asset.py <dir-with-mdi-svgs>` regenerates the asset (brand filter, groups,
synonyms, Popular list; it fails if a Popular icon is missing).
