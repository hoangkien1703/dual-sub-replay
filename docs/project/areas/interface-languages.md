# Interface languages

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Component boundaries

- `ui/AppLanguage.kt` holds the interface languages and applies the chosen one: Android 13+
  keeps it with `LocaleManager` (also shown in system settings through `res/xml/locales_config.xml`),
  older versions keep it in app preferences and apply it in `MainActivity.attachBaseContext` and
  for view model messages. `ui/AppLanguagePicker.kt` is the drawer button. Text lives in
  `res/values*/strings_<area>.xml`, one translated copy per offered language.

## Invariants

- User-visible text lives in `app/src/main/res/values/strings_<area>.xml` (English, the default) with the same file in every translated `values-*` folder; never add a UI string literal in Kotlin. The offered interface languages are `APP_LANGUAGES` in `ui/AppLanguage.kt` and `res/xml/locales_config.xml`; with no saved choice the app follows the device. `AppLanguageTest` and lint `MissingTranslation` fail when a language lacks a string or a placeholder differs. Diagnostic exception text in `data/` and `translation/` stays English. See the [interface languages spec](../../specs/archive/2026-10-02-app-interface-languages.md).
