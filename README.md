# F7 Boss Guide

A Fabric mod for Hypixel SkyBlock that tells you, for your class, where to be and what to do next in the Floor 7 and Master Mode 7 boss: which terminal, lever or device is yours, when to leap, when to swap gear, and which dragon is yours.

Status: **Milestone 2** (first guide). For your class, the mod shows your current step and the next ones in a HUD panel, puts a green box and a tall marker on your current terminal/lever/device (dim boxes on the next ones), pops a title + sound when your step changes, and reminds you of gear swaps. The full route covers every phase; P3 terminals are the most detailed.

## How the guide works

- Your class comes from the tab list (or `/f7guide class <name>`).
- Routes come from a **strat pack**: `assets/f7guide/strats/default.json` in the jar. To run your own strat, copy it to `config/f7guide-strat.json`, edit it, and run `/f7guide strat reload`.
- A step is done when its terminal/lever/device is completed (the mod marks the one nearest to whoever completed it), when you reach a spot, or for leaps and reminders when you get near your next target.
- If the guide gets stuck on a step, `/f7guide skip` moves on.
- Boxes are depth tested: they never show through walls.

## M7 gear checker

`/f7guide` (or `/f7guide gear`) opens a screen that shows, class by class, the gear, pets, talismans, loadouts and pet rules you need for M7, and ticks off what you already have. It's meant for newer players working out what to buy next.

- Pick a class on the left (or ↑/↓). Click its ☆, or "Set favorite" next to the class name, to make it your **favorite**: the checker opens on it from then on. You can still look at the other classes without changing your favorite. (`/f7guide gear mage` opens a class directly.)
- Every upgrade is a chip coloured by tier: 🟢 starter, 🟡 major, 🟠 minor, 🔴 max tangible damage, ⚫ exorbitant. Filled = you have it. Hover any chip or line for details. Click a tier card at the top to see only that tier, or flip "Missing only" to hide what's done. Tabs: Gear, Loadouts, Pet Rules (keys 1, 2, 3).
- Things that can't be read from items (beacon, attributes, enrichments) are ticked by clicking the card, or the level chip for ones with levels.
- **How it knows what you have:** like profile viewers (SkyCrypt, NEU's `/pv`), it reads your whole profile from the Hypixel API: inventory, armor, equipment, accessory bag, ender chest, backpacks, vault, quiver, pets, Catacombs level and Magical Power. Since SkyBlock 0.26 the wardrobe, Equipment Wardrobe and your saved loadouts live in the profile's `loadout` section (read the way SkyCrypt does), so the Loadouts tab compares the recommended Clear / Relic / P3 setups with your closest real loadout, piece by piece. Opening `/loadout`, `/wardrobe` or `/eq` also fills them in. Turn on **Inventory API** in SkyBlock (SkyBlock Menu → Settings → API Settings), or the containers come back empty. Hypixel only saves your profile every few minutes, so very recent changes can lag; the inventory and armor you're holding are also read live, and storage menus you open are remembered as a fallback. The "API" line at the bottom left shows the status; click it to reload.
- **API access:** Hypixel's [API policy](https://developer.hypixel.net/policies) doesn't allow public mods to ask players for keys or to ship a key, so the mod talks to its own small server that holds a production key (like NEU, Skyblocker and Odin do). That server lives in [`proxy/`](proxy/README.md): a Cloudflare Worker that confirms who you are with Mojang's login check and only ever returns your own profile, at `https://m7guide.dev/`. Nothing to set up as a player. For development only, the author can put their own development key in `apiKey` in `config/f7guide.json` to go straight to Hypixel; `apiUrl` overrides where requests go.
- Remembered items are kept in `config/f7guide-items.json`; `/f7guide gear forget` clears them.
- Only Healer has a list so far. The other classes show "coming soon".

### Editing a class list

Lists live in `src/main/resources/assets/f7guide/gear/<class>.json`. To try changes without rebuilding, copy one to `config/f7guide/gear/<class>.json`, edit it and run `/f7guide gear reload`.

A list has `sections` (each with `entries` and optional `notes`), `loadouts`, `loadoutNotes`, `petRules` and `petRuleNotes`. An entry is one of:

| `kind` | What it checks | Fields |
| --- | --- | --- |
| `item` (default) | You own one of these SkyBlock item ids | `ids`, or `idSuffix` (e.g. `"_ROD"` for any rod), `checks` |
| `pet` | You own this pet | `pet` (petInfo type, e.g. `BLACK_CAT`), `checks` |
| `stat` | A number reaches each step | `stat` (`MAGICAL_POWER`, `CATACOMBS`), `steps` with `min` |
| `ladder` | Higher items replace lower ones (Master Skull T5/T6/T7) | `steps`, each with `ids` |
| `manual` | Ticked by hand | `tier`, or `steps` with `label` |
| `info` | Text only (loadout slots like "Power Stone: Buttery") | `label` |

Every entry can have `label`, `tier`, `note`, `icon` (a vanilla item id such as `bow`), `optional`. `tier` is one of `STARTER`, `MAJOR`, `MINOR`, `MAX`, `EXORBITANT`.

A check is `{ "type": ..., "label": ..., "steps": [ { "min": 6, "tier": "STARTER" }, { "min": 7, "tier": "MINOR" } ] }` (several levels) or `{ "type": ..., "tier": ... }` (yes/no). Types: `stars`, `enchant` (`value`/`values`: enchant ids like `power`, `ultimate_legion`), `no_enchant`, `reforge` (`values`), `gems` (`value`: gem type, steps `min` `"FLAWLESS"`/`"PERFECT"`), `id_prefix` (`STARRED_` = fragged), `int_at_least` (a custom data number like `item_tier`), `no_flag` (a custom data key that must be absent, like `stats_book`), `pet_level`, `pet_item`, `pet_rarity`. Upgrades without a tier count with the item.

## Rules this mod follows

Hypixel bans mods that play for you. This mod is display only:

- It reads chat, ticks, the tab list, the world and the items in menus you open yourself, and it draws on your screen. Nothing else.
- It never clicks terminals, leaps, swaps gear, opens menus, moves or rotates you, or sends packets.
- It never shows invisible entities or anything through walls that the game hides on purpose.
- No ghost blocks, no cancelling vanilla actions.

Any pull request that breaks one of these rules will not be merged.

## Testing on a practice server

Outside Hypixel the mod is off unless you turn on test mode. Practice servers may not have Hypixel's scoreboard, tab list or exact chat lines, so you can set things by hand:

| Command | What it does |
| --- | --- |
| `/f7guide` | Open the M7 gear checker |
| `/f7guide status` | Status: active, floor, class, phase, tick source, recording |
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
| `/f7guide holduntil leaps` / `crystals` | When a "stand here" step ends (healer in Maxor): the second Spirit Leap onto you, or both crystals placed for the second time |
| `/f7guide upcoming on` / `off` | Dim boxes on your next targets |
| `/f7guide alerts on` / `off` | Title + sound when your step changes |
| `/f7guide skip` | Skip the current step |
| `/f7guide strat reload` | Reload `config/f7guide-strat.json` |
| `/f7guide gear` | Open the M7 gear checker (`/f7guide gear healer` for a class) |
| `/f7guide gear reload` | Reload the class lists (picks up `config/f7guide/gear/*.json`) |
| `/f7guide gear refresh` | Reload your profile from the Hypixel API |
| `/f7guide gear forget` | Forget every remembered item |
| `/f7guide dungeonhud on\|off` | Show or hide the in-dungeon card with your floor and selected class (on by default) |
| `/f7guide dungeonhud move` | Move that card: click it, move the mouse, click to drop (arrow keys nudge, R resets) |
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
| `src/main/resources/assets/f7guide/gear/` | Gear checker lists, one per class. |

## Building

Requires JDK 25.

```
./gradlew build          # mod jar in build/libs/
./gradlew :core:test     # fast logic tests, no Minecraft needed
./gradlew runClient      # dev client
```

`runClient` uses [DevAuth](https://github.com/DJtheRedstoner/DevAuth) so you can join Hypixel with your own account from the dev client. The first launch prints a login link in the console.

## Credits

Chat trigger lines, coordinates and SkyBlock item fields (stars, gems, petInfo, menu titles) were learned from [Odin](https://github.com/odtheking/Odin) (BSD-3-Clause) and [Skyblocker](https://github.com/SkyblockerMod/Skyblocker) (LGPL-3.0).

The GUI's smooth rounded shapes (shaders in `assets/f7guide/shaders/`, `boot/UiPipelines.kt`, `ui/Rounded.kt`) are adapted from Odin's rounded-rect renderer under the BSD-3-Clause license; see [licenses/Odin-BSD-3-Clause.txt](licenses/Odin-BSD-3-Clause.txt).
