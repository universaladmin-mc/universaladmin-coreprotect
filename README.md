# UniversalAdmin CoreProtect

[![Build](https://github.com/universaladmin-mc/universaladmin-coreprotect/actions/workflows/build.yml/badge.svg)](https://github.com/universaladmin-mc/universaladmin-coreprotect/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)

[CoreProtect](https://www.coreprotect.net/) in the menus of UniversalAdmin:
who broke, placed, opened or took what, from a player's profile or from the
place of a report - and rollbacks that always show a preview first and can be
taken back with a click.

An official extension for [UniversalAdmin](https://github.com/universaladmin-mc/UniversalAdmin),
the free all-in-one admin plugin for Paper.

| Needs | Versions |
|---|---|
| Paper | 1.21.7 - 1.21.11 and 26.1.1 - 26.4.1, on Java 21 or newer |
| UniversalAdmin | 2.4.0 or newer |
| CoreProtect | 25.0 or newer (its API version 13), with `api-enabled: true` in its `config.yml`, which is the default |

Which Minecraft versions CoreProtect itself runs on is up to CoreProtect, and
a new Minecraft version usually needs a new CoreProtect: 25.0 starts on up to
26.3, but not on 26.4 yet. Without CoreProtect, with an older one, with its
API switched off or while it deletes old entries, the menus stay and say what
is the matter.

## What it does

- **"What did they do?"** on a player's profile: blocks broken and placed,
  creatures killed, containers opened, items taken out and put in, newest
  first. The same thing done several times within a minute is one line
  ("64x Stone broken"). Filters for the kind, the time and the place
  (everywhere, around you, anywhere else); a click teleports you there, a
  right click shows what else happened around it.
- **"What happened there?"** on the page of a report: who did what around the
  place where the report was made, reaching back at least a day before it.
  Not only what the reported player did - often it was somebody else.
- **`/admin blocks here [radius] [time]`**: the same for where you stand.
- **Roll back and restore** with a form for player, time and radius:
  - First a preview: how many blocks come back and vanish, of which kinds, in
    which area and between which heights, how many chunks are not loaded, and
    how many of these blocks somebody else has changed since.
  - Then a confirmation that repeats these numbers. Without having seen a
    preview nobody can start one, and a preview is good for ten minutes.
  - One at a time on the whole server, with limits for time, radius and size.
  - Afterwards a button takes it back: a restore of exactly the same
    selection. The menu keeps the last 27, also after a restart.
  - The audit log gets who did it, about whom, where and the numbers.
- **After a ban for griefing**, whoever banned gets a line in the chat to look
  up what the player did or to fill in a rollback. Nothing happens on its own.

Rollbacks here are about blocks only - CoreProtect's API does not offer the
contents of containers. A rolled back chest comes back empty; the preview has
a button that puts CoreProtect's own command for the items into your chat.
Chat messages, commands and the texts of signs are in CoreProtect's log too,
but are never shown here.

Lookups run in the background and never hold up the server. One that takes
too long is given up, and so is one whose menu you close. If CoreProtect's
database is busy, the menu says that it did not answer - never that nothing
happened. A rollback changes the world on the server's main thread, as with
CoreProtect's own command: a very large one can be felt for a moment.
`coreprotect.rollback.max-entries` is the limit for that.

## Commands

| Command | |
|---|---|
| `/admin blocks` | the menu: look up, roll back, and take back earlier rollbacks |
| `/admin blocks <player> [time]` | what a player did, e.g. `/admin blocks Nick 3d`; also `#tnt`, `#fire`, ... |
| `/admin blocks here [radius] [time]` | what happened around you |
| `/admin blocks rollback [player]`, `restore [player]` | the form for it |
| `/admin blocks undo [number]` | the preview of taking back a rollback, by default the last one |

## Permissions

All of them are for operators only until you give them out.

| Permission | |
|---|---|
| `universaladmin.coreprotect.lookup` | see broken and placed blocks and kills |
| `universaladmin.coreprotect.containers` | also see opened containers and items taken out or put in |
| `universaladmin.coreprotect.teleport` | teleport to an entry |
| `universaladmin.coreprotect.rollback` | roll back and restore what one player did |
| `universaladmin.coreprotect.rollback.everybody` | the same without naming a player, for causes such as `#tnt`, and for players only CoreProtect remembers |

Staff ranks count here too: whoever may not act against somebody cannot roll
back their blocks either.

## Settings

In-game under `/admin` → Settings → coreprotect, or in UniversalAdmin's
`config.yml`:

| Setting | Default | |
|---|---|---|
| `coreprotect.lookup.radius` | `10` | how far a lookup around a place reaches at first, in blocks to each side |
| `coreprotect.lookup.time-limit` | `20s` | a lookup that takes longer is given up |
| `coreprotect.lookup.entries` | `1000` | how many entries are read at once; older ones follow with a click |
| `coreprotect.rollback.max-time` | `7d` | how far back a rollback or restore may go |
| `coreprotect.rollback.max-radius` | `50` | how far it may reach, in blocks to each side |
| `coreprotect.rollback.max-entries` | `20000` | how many entries of the log it may be about |
| `coreprotect.after-ban.offer` | `true` | offer a lookup after a ban for griefing |
| `coreprotect.after-ban.words` | `grief`, `vandal`, `destroy`, `zerstör` | a ban is for griefing if its reason contains one of these |

The texts are in English and German, in the language of each player's game,
and can be changed in UniversalAdmin's own `lang/en_US.yml` and `de_DE.yml`.

## Installation

Put the jar from the [releases](https://github.com/universaladmin-mc/universaladmin-coreprotect/releases)
next to UniversalAdmin and CoreProtect in `plugins/` and restart the server.
UniversalAdmin's update check covers this extension too.

**Bugs and ideas:** [UniversalAdmin's issues](https://github.com/universaladmin-mc/UniversalAdmin/issues)

## Building

```bash
./gradlew build   # build/libs/universaladmin-coreprotect-<version>.jar
```

It compiles against the UniversalAdmin release named in `gradle.properties`
(from Modrinth's Maven repository); `-PuniversaladminJar=<path>` builds
against a local UniversalAdmin build instead. The build also checks the jar
against the oldest and newest supported Paper and UniversalAdmin and against
CoreProtect (`binaryCompatibility`). Releases: bump `version` in
`build.gradle.kts`, add a `CHANGELOG.md` section, tag `v<version>` - the
release workflow publishes to GitHub.

## License

[GNU GPL v3.0 or later](LICENSE). CoreProtect is a separate plugin with a
license of its own; nothing of it is in this jar.
