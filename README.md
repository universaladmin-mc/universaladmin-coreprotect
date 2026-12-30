<img src="assets/icon.png" alt="UniversalAdmin CoreProtect" width="96" align="right">

# UniversalAdmin CoreProtect

[![Build](https://github.com/universaladmin-mc/universaladmin-coreprotect/actions/workflows/build.yml/badge.svg)](https://github.com/universaladmin-mc/universaladmin-coreprotect/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/universaladmin-mc/universaladmin-coreprotect?label=release)](https://github.com/universaladmin-mc/universaladmin-coreprotect/releases/latest)

The block log of [CoreProtect](https://www.coreprotect.net/) in
UniversalAdmin's menu: who broke, placed, opened or took what, from a player's
profile or from the place of a report - and rollbacks that always show a
preview first and can be taken back with a click.

An official extension for
[UniversalAdmin](https://github.com/universaladmin-mc/UniversalAdmin), the free
all-in-one admin plugin for Paper.

## What it does

- **"What did they do?" on a player's profile:** blocks broken and placed,
  creatures killed, containers opened, items taken out and put in, newest
  first, with filters for the kind, the time and the place.
- **"What happened there?" on the page of a report:** who did what around the
  place where the report was made, reaching back at least a day before it. Not
  only what the reported player did - often it was somebody else.
- **Roll back and restore:** with a form for player, time and radius, a
  preview, a confirmation that repeats its numbers, and a button that takes it
  back. The audit log gets who did it, about whom, where and the numbers.
- **After a ban for griefing:** whoever banned gets a line in the chat to look
  up what the player did or to fill in a rollback. Nothing happens on its own.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1 |
| Java | the one your Paper version needs (21 or newer) |
| UniversalAdmin | 2.4 or newer |
| CoreProtect | 25.0 or newer, in a version for your Paper, with `api-enabled: true` in its `config.yml`, which is the default |

Tried with CoreProtect 25.0 on Paper 1.21.11 and 26.3, on each with DuckDB, its
default for a new installation, and with SQLite, and on 1.21.7 with SQLite.
MySQL and ClickHouse should work the same, since everything goes through
CoreProtect's API, but are not tested. CoreProtect 25.0 does not start on 26.4
yet. Spigot, CraftBukkit and Folia are not supported.

## Installation

1. Put `universaladmin-coreprotect-<version>.jar` from the
   [releases](https://github.com/universaladmin-mc/universaladmin-coreprotect/releases)
   next to UniversalAdmin and CoreProtect into `plugins/`.
2. Restart the server. `/admin modules` lists the extension.

There is nothing to set up. UniversalAdmin looks for new versions of the
extension along with its own.

## Lookups

A click on an entry teleports you there, a right click shows what else happened
around it. The same thing done several times within a minute is one line ("64x
Stone broken"). `/admin blocks here` shows the same for where you stand.

Lookups run in the background and never hold up the server. One that takes too
long is given up, and so is one whose menu you close. If CoreProtect's database
is busy, the menu says that it did not answer - never that nothing happened.

## Rollbacks

1. **The preview** says how many blocks come back and vanish, of which kinds, in
   which area and between which heights, how many chunks are not loaded, and how
   many of these blocks other players have changed since. CoreProtect goes by
   the entries alone: what is rolled back already is set once more, and the
   preview says how much that is. If all of it is, there is nothing to change.
2. **The confirmation** repeats these numbers. Without having seen a preview
   nobody can start one, and a preview is good for ten minutes. If more has
   happened there by then, nothing is changed and you get the new numbers.
3. **A second question** follows if something would be lost for good: what other
   players have built or changed on these blocks since, and contents, whoever put
   them there. Contents are what is in a container, a frame, a lectern, a hive or
   a cauldron, on an armor stand or on a sign. It says how many blocks and how
   many places. In chunks that are not loaded nobody looks; places there are
   counted separately, as there may be contents. None of this comes back when you
   take the rollback back.
4. **The way back** is a restore of exactly the same selection, also if the
   player has another name by then. **Block log** in `/admin` keeps the last 27,
   also after a restart, and also one that stopped in the middle because of
   CoreProtect or because the server went down. If that was itself a way back,
   take it back first, then the rollback before it.

Every one is in the audit log with its numbers, also one that stopped in the
middle. Only if the server crashes or is killed meanwhile, the entry is missing
there; the block log menu still has it.

Only one runs at a time on the whole server. It changes the world on the main
thread, as with CoreProtect's own command: a very large one can be felt for a
moment. `coreprotect.rollback.max-entries` is the limit for that.

## Commands

| Command | What it does |
|---|---|
| `/admin blocks` | Opens the menu: look up, roll back, and take back earlier rollbacks |
| `/admin blocks <player> [time]` | What a player did, e.g. `/admin blocks Nick 3d`; also `#tnt`, `#fire`, ... |
| `/admin blocks here [radius] [time]` | What happened around you |
| `/admin blocks rollback [player]` | The form for a rollback |
| `/admin blocks restore [player]` | The form for a restore |
| `/admin blocks undo [number]` | The preview of taking back a rollback, by default the last one |

They work in the game, not on the console. `/co` stays CoreProtect's.

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `universaladmin.coreprotect.lookup` | operators | Seeing broken and placed blocks and kills |
| `universaladmin.coreprotect.containers` | operators | Also seeing opened containers and items taken out or put in |
| `universaladmin.coreprotect.teleport` | operators | Teleporting to an entry |
| `universaladmin.coreprotect.rollback` | operators | Rolling back and restoring what one player did |
| `universaladmin.coreprotect.rollback.everybody` | operators | With the one above: the same without naming a player, for causes such as `#tnt`, and for players only CoreProtect remembers. Without it these buttons are grey |

With UniversalAdmin 2.6 or newer the
[staff ranks](https://universaladmin-mc.github.io/UniversalAdmin/user/team/#in-the-extensions)
bring them along: helpers look up blocks and kills, moderators also look into
containers and teleport, admins also roll back what one player did, owners have
all of them. On an updated server that starts once `ranks.rights-version` is
`"2.6"`. Before that, give them out with your permission plugin.

The ranks count for rollbacks, too: whoever may not act against somebody cannot
roll back their blocks either.

A lookup shows everything the log has, with name, time and coordinates: also
what vanished staff did, and also to those who may not teleport there. Give
`universaladmin.coreprotect.lookup` only to staff who may know that.

## Settings

In-game under `/admin` → **Settings** → coreprotect, or in UniversalAdmin's
`config.yml`:

| Setting | Default | Meaning |
|---|---|---|
| `coreprotect.lookup.radius` | `10` | How far a lookup around a place reaches at first, in blocks to each side |
| `coreprotect.lookup.time-limit` | `20s` | A lookup that takes longer is given up |
| `coreprotect.lookup.entries` | `1000` | How many entries are read at once; older ones follow with a click |
| `coreprotect.rollback.max-time` | `7d` | How far back a rollback or restore may go |
| `coreprotect.rollback.max-radius` | `50` | How far it may reach, in blocks to each side |
| `coreprotect.rollback.max-entries` | `20000` | How many entries of the log it may be about |
| `coreprotect.after-ban.offer` | `true` | Offer a lookup after a ban for griefing |
| `coreprotect.after-ban.words` | `grief`, `vandal`, `destroy`, `zerstör` | A ban is for griefing if its reason contains one of these |

The texts are in English and German, in the language of each player's game, and
can be changed in UniversalAdmin's own `lang/en_US.yml` and `de_DE.yml`.

## Good to know

- **Blocks only:** CoreProtect's API does not offer the contents of containers
  for a rollback. Chests, frames and armor stands come back empty; the preview
  has a button that puts CoreProtect's own command for the items into your chat.
- **When contents are lost:** as soon as what they are in vanishes. CoreProtect
  does the entries one by one, so this also goes for a chest that is there again
  at the end, and for the other half of a double chest. What is back already and
  is only set once more keeps its contents if it is a container, an armor stand,
  a campfire or a sign. Frames are replaced by empty ones, and lecterns,
  jukeboxes, chiseled bookshelves, cauldrons, composters, respawn anchors and
  hives with honey go back to what the log says. The preview counts all of this,
  and rather too much than too little: the text of a sign may come back.
- **What goes along:** a door, a bed or a tall plant comes back with its other
  half, over whatever is there now. And CoreProtect does not know which side a
  frame hung on: all frames and paintings in the same spot go along. Both are
  counted, too.
- **What is not counted:** settings such as the delay of a repeater, the name
  and pose of an armor stand, and what only hangs on a block that vanishes: a
  frame falls off as an item, a sign stays in the air.
- **The last second:** CoreProtect writes its log with a short delay. A block
  that somebody places in the second before your last yes may be missing in the
  numbers, and is overwritten all the same.
- **Left out on purpose:** chat messages, commands and the texts of signs are in
  CoreProtect's log, too, but are never shown here.
- **Nicks:** CoreProtect knows players by the name everybody saw at that moment.
  What somebody did under a nick of UniversalAdmin is listed under the nick, not
  under their own name: look up both. While somebody wears a nick, whoever may
  see through nicks gets both at once.
- **Without CoreProtect,** with an older one, with its API switched off or while
  it deletes old entries, the menus stay and say what is the matter.

## Support

- Documentation:
  [UniversalAdmin CoreProtect](https://universaladmin-mc.github.io/UniversalAdmin/extensions/coreprotect/)
- Bugs and ideas:
  [issues of UniversalAdmin](https://github.com/universaladmin-mc/UniversalAdmin/issues),
  the one place for all extensions

## Building

```bash
./gradlew build   # build/libs/universaladmin-coreprotect-<version>.jar
```

It compiles against the UniversalAdmin release named in `gradle.properties`
(from Modrinth's Maven repository); `-PuniversaladminJar=<path>` builds against
a local UniversalAdmin build instead. The build also checks the jar against the
oldest and newest supported Paper and UniversalAdmin and against CoreProtect
(`binaryCompatibility`). Releases: bump `version` in `build.gradle.kts`, add a
`CHANGELOG.md` section, tag `v<version>` - the release workflow publishes to
GitHub.

## License

[GNU GPL v3.0 or later](LICENSE). CoreProtect is a separate plugin with a
license of its own; nothing of it is in this jar.
