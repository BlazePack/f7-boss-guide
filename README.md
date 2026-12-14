# F7 Boss Guide

A Fabric mod for Hypixel SkyBlock that tells you, for your class, where to be and what to do next in the Floor 7 and Master Mode 7 boss: which terminal, lever or device is yours, when to leap, when to swap gear, and which dragon is yours.

Status: **Milestone 1** (knowing where we are). The mod detects boss phases, Goldor sections, your floor and class, counts server ticks, and can record runs. The guide itself comes in the next milestones.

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
| `/f7guide hud on` / `off` | Show or hide the debug readout |

Settings are saved in `config/f7guide.json`. Recordings are plain text; send them over so the mod can be tuned to what a server actually sends.

## Layout

| Path | What it is |
| --- | --- |
| `core/` | Pure Kotlin logic with no Minecraft dependency: chat triggers, boss phase state machine, timers. Unit tested. |
| `src/main/kotlin/` | The Fabric mod: hooks Minecraft events into `core` and renders the HUD. |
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
