# Study calendar on the Progress screen

## Status

Implemented, waiting for the owner to look at the pictures.

## Context & goals

- Trigger: lion737 asked for a calendar on the Progress screen (Discussion #81, 2026-12-08).
- Goals: see at a glance which days of a month had study and how much, look at one day, look back at earlier months.
- Non-goals: counting Practice reviews (only a word's last review is stored, so that needs a new kind of saved data),
  reminders, exports, any change to what is saved, backed up or synced.

## User-visible behavior & invariants

- Before: "Month" on Progress was a row of 31 thin bars that could not be tapped, for the current month only, and the
  screen opened on "Week".
- After: "Month" is a calendar and the screen opens on it. Week, Year and All keep their bars.
  - A day is colored by how much of the daily goal it covers: under half, half or more, all of it (15 minutes counts as
    the goal when none is set). A day with no time has a plain number. No day is marked as missed.
  - The line under the calendar gives the month's days and time. A tap on a day shows that day's date and time there,
    and its languages in the list below. A second tap, or another month, goes back to the month.
  - The arrows go from the current month back to the month of the first saved day, no further.
  - Days before the first saved day and days to come are faint and can't be tapped: the app knows nothing about them.
- Data: only `daily_time` in `immersion.db`, which has kept every day since the Progress screen first shipped. Nothing
  new is saved or sent, and no permission is added.
- Days are the phone's local dates at the time of watching. After a flight west a saved day can be "tomorrow"; it stays
  visible. `today` is asked again whenever the app comes back to the front.
- Accessibility: each known day is a button that reads its full date, its time and whether it is picked. Rows are at least
  48 dp high. Text contrast is at least 4.5:1 for every theme and accent color.

## Plan

1. `data/StudyCalendar.kt`: the month's days, levels and range, without Android.
2. `ui/StudyCalendar.kt`: the calendar. `ui/ProgressScreen.kt`: show it for Month, open on Month.
3. Strings in the nine languages.

## Acceptance criteria

- [x] Month layout is right for each first day of the week, a leap year, and a change of month and year.
- [x] Unknown days are told apart from days without study.
- [x] Colors are readable and distinct in every theme and accent color.
- [ ] Tapping, going back in months, large text on a narrow phone, dark and light themes pass on the CI emulator.
- [ ] The owner has seen the pictures.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `StudyCalendarTest`, `ImmersionStatsTest`, `AppColorThemeTest` | CI |
| CI / device tests | `StudyCalendarUiTest`, `ProgressScreenTest` | CI emulator |
| Manual | Open Progress, tap a few days, go back a month | Owner's phone |

## Release intent

`release:patch`: it changes the app.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: see the pull request.
