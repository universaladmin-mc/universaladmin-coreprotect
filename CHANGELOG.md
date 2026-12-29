# Changelog

Format follows [Keep a Changelog](https://keepachangelog.com/).

## [1.0.2] - 2026-12-30

### Fixed

- Whoever has a lookup or the preview of a rollback open and loses the
  permission for it can no longer go on using it: the menu closes with the next
  click or update (UniversalAdmin 2.5 or newer).

## [1.0.1] - 2026-12-30

### Fixed

- The button that gives up what other players built, or contents, was too narrow
  for its text, and the game moved it back and forth. It is short now; the
  numbers are in the question above it.
- "What happened there?" behind "More" on the page of a report asked which report
  was meant even if there is only one.

## [1.0.0] - 2026-12-29

First release. Needs UniversalAdmin 2.4 or newer and CoreProtect 25.0 or
newer.

### Added

- "What did they do?" on a player's profile and `/admin blocks <player>`:
  blocks broken and placed, creatures killed, containers opened and items
  taken or put in, newest first, with filters for kind, time and place. The
  same thing done several times within a minute is one line. A click
  teleports there.
- "What happened there?" on the page of a report, and `/admin blocks here`:
  who did what around a place.
- Rollbacks and restores of blocks: a form, always a preview with the numbers,
  a confirmation that repeats them, a second question if something would be lost
  for good - what other players did there since, or what is in containers and
  frames, on armor stands, on signs and the like -, limits for time, radius and
  size, one at a time, and a button to take it back - also after a restart, and
  also one that stopped in the middle. Every one is in the audit log, unless the
  server crashes meanwhile.
- A line in the chat after a ban for griefing, to look up what the player did.
- Permissions of their own for looking, for what is in containers, for
  teleporting, for rollbacks and for rollbacks without a player.
- English and German texts.
