# F7 Boss Guide

A Fabric mod for Hypixel SkyBlock that tells you, for your class, where to be and what to do next in the Floor 7 and Master Mode 7 boss: which terminal, lever or device is yours, when to leap, when to swap gear, and which dragon is yours.

Status: **Milestone 0** (project setup). The mod detects boss phases and Goldor sections and shows a debug readout. The guide itself comes in the next milestones.

## Rules this mod follows

Hypixel bans mods that play for you. This mod is display only:

- It reads chat, ticks, the tab list and the world, and it draws on your screen. Nothing else.
- It never clicks terminals, leaps, swaps gear, opens menus, moves or rotates you, or sends packets.
- It never shows invisible entities or anything through walls that the game hides on purpose.
- No ghost blocks, no cancelling vanilla actions.

Any pull request that breaks one of these rules will not be merged.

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
