# F7 Boss Guide

A Fabric mod for Hypixel SkyBlock that tells you, for your class, where to be and what to do next in the Floor 7 and Master Mode 7 boss: which terminal, lever or device is yours, when to leap, when to swap gear, and which dragon is yours.

Status: **Milestone 2** (first guide). For your class, the mod shows your current step and the next ones in a HUD panel, puts a green box and a tall marker on your current terminal/lever/device (dim boxes on the next ones), pops a title + sound when your step changes, and reminds you of gear swaps. The full route covers every phase; P3 terminals are the most detailed.

## How the guide works

- Your class comes from the tab list (or `/f7guide class <name>`).
- Routes come from a **strat pack**: `assets/f7guide/strats/default.json` in the jar. To run your own strat, copy it to `config/f7guide-strat.json`, edit it, and run `/f7guide strat reload`.
- A step is done when its terminal/lever/device is completed (the mod marks the one nearest to whoever completed it), when you reach a spot, or for leaps and reminders when you get near your next target.
- If the guide gets stuck on a step, `/f7guide skip` moves on.
- Boxes and lines are depth tested: they never show through walls.

## Rules this mod follows

Hypixel bans mods that play for you. This mod is display only:

- It reads chat, ticks, the tab list and the world, and it draws on your screen. Nothing else.
- It never clicks terminals, leaps, swaps gear, opens menus, moves or rotates you, or sends packets.
- It never shows invisible entities or anything through walls that the game hides on purpose.
- No ghost blocks, no cancelling vanilla actions.

Any pull request that breaks one of these rules will not be merged.

## Testing on a practice server

Outside Hypixel the mod is off unless you turn on test mode. Practice servers may not have Hypixel's scoreboard, tab list or exact chat lines, so you can set things by hand:

| Command | What it does |
| --- | --- |
| `/f7guide` | Status: active, floor, class, phase, tick source, recording |
| `/f7guide testmode on` | Run on any server |
| `/f7guide class mage` (`auto` to undo) | Force your class |
| `/f7guide floor M7` (`auto` to undo) | Force the floor |
| `/f7guide phase p3 2` | Jump to a phase (`p1` `p2` `p3` `core` `p4` `p5` `none`), with a section for `p3` |
| `/f7guide sim <chat line>` | Pretend a chat line arrived, e.g. `/f7guide sim The gate has been destroyed!` |
| `/f7guide record on` / `off` | Save every chat line and your position to `.minecraft/f7guide/recordings/` |
| `/f7guide record auto on` | Record every boss run automatically |
| `/f7guide note <text>` | Add a note to the recording, e.g. `/f7guide note standing on S1 T2` |
| `/f7guide pos` | Your coordinates and the nearest known terminal/device/lever |
| `/f7guide reset` | Clear the boss state |
| `/f7guide hud on` / `off` | Show or hide the raw debug readout |
| `/f7guide guide on` / `off` | Show or hide the guide |
| `/f7guide line on` / `off` | Line from you to your target (off by default) |
| `/f7guide upcoming on` / `off` | Dim boxes on your next targets |
| `/f7guide alerts on` / `off` | Title + sound when your step changes |
| `/f7guide skip` | Skip the current step |
| `/f7guide strat reload` | Reload `config/f7guide-strat.json` |
| `/f7guide update` | Download the newest release and switch to it in game, no restart (see below) |
| `/f7guide update check` | Only say whether a newer version is out |

Settings are saved in `config/f7guide.json`. Recordings are plain text; send them over so the mod can be tuned to what a server actually sends.

## Updating in game

`/f7guide update` downloads the newest jar from this repo's [GitHub releases](../../releases), checks its size and SHA-256, and switches the running guide over to it on the spot. When you close the game, a small helper swaps the jar in your `mods` folder, so the next launch starts on the new version too. Nothing to delete or copy by hand.

How it works: the mod is split in two.

- The **loader** (`boot/` and the mixin) is what Fabric loads. It registers every event and command once and forwards them to the guide.
- The **guide** (everything else, including `core/`) is loaded from the downloaded jar in its own class loader and replaces the old one while you play. The boss phase carries over; anything else resets (best done outside a boss run).

Java can't replace code that's already wired into Minecraft, so a release that changes the loader itself (`boot/`, the mixins, the mixin config or `fabric.mod.json` apart from the version) is installed when you close the game and needs a restart. The command tells you when that's the case. Resources Minecraft loads itself (textures, lang files) also need a restart; the strat pack and data files don't.

Settings are in `config/f7guide-update.json`:

| Key | Default | What it does |
| --- | --- | --- |
| `repo` | `BlazePack/f7-boss-guide` | Where releases come from |
| `githubToken` | none | Only while the repo is private: a [fine-grained token](https://github.com/settings/personal-access-tokens/new) for this repo with read-only **Contents** access |
| `checkOnJoin` | `true` | Say in chat once per launch when a newer version is out |

The download log is in `.minecraft/f7guide/updates/install.log`.

### Publishing a release

On GitHub, open **Releases → Draft a new release**, type a new tag such as `v0.1.1` (higher than the last one), pick the branch to release as the target, and publish. The `release` workflow builds that branch with the version from the tag and attaches the jar a minute or two later; `/f7guide update` picks it up. Pushing a tag from git works too.

## Layout

| Path | What it is |
| --- | --- |
| `core/` | Pure Kotlin logic with no Minecraft dependency: chat triggers, boss phase state machine, timers. Unit tested. |
| `src/main/kotlin/.../boot/` | The loader: Fabric entry point, event forwarding, `/f7guide update`. Can't be swapped live; keep it small. |
| `src/main/kotlin/` | The Fabric mod: hooks Minecraft events into `core` and renders the HUD. Swappable live. |
| `src/main/resources/assets/f7guide/data/` | Static data such as Goldor terminal, device and lever coordinates. |

## Building

Requires JDK 25.

```
./gradlew build          # mod jar in build/libs/
./gradlew :core:test     # fast logic tests, no Minecraft needed
./gradlew runClient      # dev client
```

`runClient` uses [DevAuth](https://github.com/DJtheRedstoner/DevAuth) so you can join Hypixel with your own account from the dev client. The first launch prints a login link in the console.

## Credits

Chat trigger lines and coordinates were learned from [Odin](https://github.com/odtheking/Odin) (BSD-3-Clause) and [Skyblocker](https://github.com/SkyblockerMod/Skyblocker) (LGPL-3.0).
