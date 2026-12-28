# Settings backup, sharing and first launch

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Invariants

### Settings backup and sharing

- Fullscreen text size (owner pick 2026-12-09, [spec](../../specs/2026-12-09-fullscreen-text-size.md)): `fullscreen_font_scale` sizes only the fullscreen overlay; while unset it follows Text size (`font_scale`).
- Text size defaults to 120% (`DEFAULT_FONT_SCALE`, owner request 2026-12-13, [spec](../../specs/2026-12-13-default-text-size-and-phone-language.md)): only a saved `font_scale` or `fullscreen_font_scale` is kept, so never write the default into preferences.
- Backup & sharing (owner pick 2026-11-10, [spec](../../specs/archive/2026-11-11-backup-and-setup-sharing.md)): every key in `dual_sub_preferences` and `ai_assistant` has a scope and type in `SETTING_SPECS` (`data/SettingsTransfer.kt`): SHARE (look and study, travels in shared setup links), BACKUP (personal, Anki apps, every AI choice) or NEVER (the AI custom address, full access, sign-ins, phone state). Add each new setting there, read it through a `*_PREFERENCE` constant, and keep anything that uses an API key out of SHARE; `BackupSharingTest` fails otherwise. Values from a backup file or link are type- and range-checked; unknown keys are skipped.

- [Backup choices](../../specs/2026-12-28-backup-restore-parts.md) apply on both save and restore. Progress controls the daily goal, including when a file has no study days. Version 1 still stores it as `daily_goal_minutes` in app preferences. Practice includes known words, ignored words and stories even without saved cards.

- Music (owner request 2026-12-18, [spec](../../specs/2026-12-18-my-transcripts.md)): `suggest_song_lyrics` (default true, so an install that never saw it keeps offering lyrics) and `my_transcripts` (default false) are SHARE settings; the transcripts themselves live in `files/my-transcripts/`, not in preferences, and stay out of app backups and Android cloud backups; a phone-to-phone transfer keeps them, so a new phone does not lose them (owner, 2026-12-28).

### First launch

- First-launch flow is `LanguageSetupScreen` → `GuideScreen` (its last page is the daily goal, `DailyGoalPage`) → main experience; `setupStep` / `SetupFlow` (`ui/SetupSteps.kt`) pick the step and slide each one in. Skip on an earlier guide page jumps to the goal page; someone who finished the guide but not the goal sees only the goal page. Preserve the guide migration behavior: if `guide_completed` is absent, users who already completed onboarding are treated as guide-complete, while brand-new users see the guide. Do not simplify this to `getBoolean("guide_completed", false)` or existing users will see the guide after upgrading. Preserve vocabulary, review scheduling, backup/import compatibility, and retained legacy clip files.
- "Your native language" starts on the phone's language (`phoneNativeLanguage`, `ui/PhoneLanguage.kt`; the first of the phone's languages the app translates to, else English) and can be changed; Skip saves what the field shows as `target_language`. "What you're learning" starts on English when the native language isn't English (`suggestedLearningLanguage`) until the user picks one. An install past first launch with no saved `target_language` keeps the old Vietnamese default (`initialTargetLanguage`), and Reset all settings writes the phone's language (owner request 2026-12-13, [spec](../../specs/2026-12-13-default-text-size-and-phone-language.md)).
- `CloudWelcome`, `CloudAccountButton` and `CloudReminder` are [neutral account hooks](../../specs/2026-12-22-account-hooks.md): no-op stubs in both flavors here. Keep their calls and signatures, because the private Play build fills them in. `CloudWelcome` runs before language setup and must return `false` in the stubs.
