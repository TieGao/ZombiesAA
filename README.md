# ZombiesAA

English | [简体中文](README_CN.md)

> This plugin is also a recreation of the **Zombies** minigame on Hypixel — an unofficial, modern-version reimplementation, purely for fun.

A server-side plugin recreating Hypixel's **Zombies: Alien Arcadium** as a playable Paper/Purpur minigame — worlds, rounds, mobs, weapons, perks, shops and power-ups — built with vanilla items, sounds and particles. The shared lobby, party system, session leases and lobby snapshots are provided by **ArcadeCore**; ZombiesAA owns matchmaking and the game runtime. No resource pack or client mod is required.

---

## Supported Versions

| Item | Value |
|---|---|
| Servers | Paper / Purpur **26.1.1 – 26.4.1** |
| Runtime Java | Java 25 |
| Plugin bytecode | Java 25 (major 69) |
| `api-version` | `26.1` |
| Required dependency | **ArcadeCore 1.0.0+** (`depend: [ArcadeCore]`) |

Minimum supported version is **26.1.1**; older servers reject the plugin with `Unsupported API version`. 26.1.x servers cannot read worlds saved by 26.2+, so use world data that the target server can load.

---

## Installation

1. Install **ArcadeCore 1.0.0+** in `plugins/` first. ArcadeCore owns the shared lobby world(s), lobby protection/buffs/HUD/items, `/party` and `/pc`, global join/quit routing, player leases and lobby snapshots.
2. Download `ZombiesAA-1.0.0.jar` (and optionally `ZombiesAACompanion-1.0.0.jar`) from [Releases](https://github.com/TieGao/ZombiesAA/releases) and place them in `plugins/`; restart the server.
3. First start creates `plugins/ZombiesAA/config.yml`. Configure shared lobby spawns in `plugins/ArcadeCore/config.yml`.
4. Prepare your own arena worlds (no map data is bundled): ZombiesAA only loads arena worlds such as `ZombiesAA` from its `worlds` section. A legacy `worlds.lobby` / `main: true` entry is ignored because ArcadeCore owns every lobby world — see [Maps & configuration](#maps--configuration).

No data pack or resource pack is required: the plugin clears the vanilla hurt-invulnerability window before every weapon/skill hit, so same-tick Zapper bounces and burst hits all land in full.

---

## Features

- **Full Alien Arcadium loop**: shared ArcadeCore party/lobby flow, COUNTDOWN → RUNNING → GAME OVER, 105 rounds on `aa`, block restoration, Core-owned lobby snapshots and the in-game rejoin loadout.
- **Mobs**: 31 kinds — regular zombies, Alien, Eye Hunter, ranged / charged / explosive specials, Iron Golem, Giants, cube mobs and the R102–105 finale — with per-round health, speed, armour, weapons and special rules.
- **Weapons**: 10 AA families / 27 forms, plus map-only families (Sniper, Rocket Launcher, Elder Gun, Zombie Soaker, Blow Dart, Nail Gun, Rail Gun, Black Hole Gun, Bowler/Baller), with upgrades, crits, shared reload / ammo rules and the Ultimate Machine.
- **Progression & economy**: gold drops, 7 armour tiers, 6 Bumper Cars perks including the Ultimate Perk, Lucky Chest, Power-Ups, Team Machine, Ammo Refill, Armour Shop, and their holograms.
- **Game setup**: Official / Enhanced gameplay presets, map-scoped Enhanced switches (including the two independent Prison Black Hole Gun remake-only options: hit gold and straight trajectory), and EZ / Normal / RIP difficulty choice in the preparation phase (the leader and team-size rules apply).
- **Bilingual**: English and Simplified Chinese text selected from the player's client locale.
- **Live-game comfort**: `/rejoin`, `/forcejoin`, `/skipround`, inventory guards, practice targets, the guide book, revive holograms and an admin `/zombies debug ...` toolkit. Party commands are provided by ArcadeCore (`/party join zombies [map]`).

---

## Commands & Permissions

| Command | Description | Permission |
|---|---|---|
| `/zombies <worlds\|tp\|spawn\|start\|stop\|status\|reload\|gui\|forcejoin\|leave\|skip\|debug ...>` | Multi-world, map and game administration (`leave [player]` returns to lobby) | `zombies.admin` |
| `/forcestart` (`/fs`) | Skip the countdown and start the current game | `zombies.admin` |
| `/rejoin` | Rejoin the active game after disconnecting | `zombies.play` |
| `/forcejoin [player]` | Join / rejoin: preparation replaces 1 AI per human; RUNNING ignores maxPlayers and never displaces AI | `zombies.play` |
| `/zleave` | Leave to the lobby; a session with zero active humans automatically despawns all AI companions | `zombies.play` |
| `/skipround [round]` | Skip the current round or jump to a round | `zombies.play` |
| `/zgui [player]` (`/zg`, `/zmenu`) | Admin quick item / perk / weapon container | `zombies.admin` |
| `/hidetutorials` | Toggle the preparation-phase guide book | `zombies.play` |
| `/zombiesmark <add\|block\|list\|remove\|tp\|clear\|reload>` (`/zm`, `/zmark`) | Mark map points while authoring a map | `zombies.admin` |

Permissions: `zombies.admin` (default: op), `zombies.play` (default: true).

`/party` (alias `/p`) and `/pc` are **ArcadeCore** commands. Players start Zombies through `/party join zombies [map]`, a lobby selector/NPC, or an admin `/zombies start <map> [player...]`. A party leader starts the whole party; a solo player starts alone. `requestJoin` validates permissions (`zombies.play` for every member), party leadership, map/world readiness, single-session state and capacity before atomically acquiring ArcadeCore leases.

---

## Maps & Configuration

The repository contains **no map data**. The bundled map definition `maps/aa.yml` (inside the jar) is calibrated for a specific Alien Arcadium capture: door, window, machine, spawn and round-table coordinates. Using another map requires recalibrating these points (or contributing a new map definition).

- **Map assets are archived separately**: the four arena snapshots (`aa` / `prison` / `deadend` / `badblood`, stored as `外星游乐园.zip`, `Zombies Prison2-1797518433266.zip`, `ZombiesDeadEndWorld.zip` and `Zombies Bad Blood 1.2.zip`) are not distributed with this repository; they are archived in the private repository [TieGao/ArcadeCore-Maps](https://github.com/TieGao/ArcadeCore-Maps) for local development and compatibility testing only. All Hypixel map assets remain the intellectual property of Hypixel and its rights holders. The Dead End template world comes from the Lama06 Zombies-Plugin release world and is not an official Hypixel capture. Neither this project's nor ArcadeCore's MIT license applies to these map assets.
- Shared lobby world(s), spawns, protection, HUD/items and lobby snapshots: owned by **ArcadeCore** (`plugins/ArcadeCore/config.yml`). ZombiesAA no longer loads or modifies the lobby world, and it no longer gives lobby buffs or a lobby hotbar.
- Arena worlds are existing worlds loaded by ZombiesAA; see the `worlds` section of `plugins/ZombiesAA/config.yml` (the default config contains `aa`, `prison`, `deadend`, `badblood` only). Set `enabled: false` for worlds you do not want to load. Legacy `lobby` / `main` entries are skipped with a log line.
- The plugin only loads existing arena worlds; it never generates replacement maps.

---

## Build

Requires **JDK 25**, Maven 3.9.x, Paper API `26.2.build.135-stable`, and the ArcadeCore API jar at `../ArcadeCore/dist/ArcadeCore-1.0.0.jar` (declared as a compile-time `system` dependency, never shaded):

```bash
mvn -DskipTests package     # -> target/ZombiesAA-1.0.0.jar
```

## No selftests (permanent policy)

All selftests have been removed (`src/test/`, `/zombies selftest`, and the offline test scripts).
**Do not add any selftest, self-test suite, or test-only code to this repository in the future.**
Verification is performed by running the plugin on a real Paper server and checking behaviour manually.

---

## License

Distributed under the **MIT License**. See [LICENSE](LICENSE).

---

## AI companion extension

An optional server-side AI companion add-on lives in its own repository:
[TieGao/ZombiesAACompanion](https://github.com/TieGao/ZombiesAACompanion).
It adds up to three server-side companions (LOW / MID / HIGH / EXTREME tiers, 17 independently toggleable abilities, per-player shop holograms) through the `io.github.zombiesaa.api` extension point in this plugin.
