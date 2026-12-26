# XY TPA

Chat-first teleport mod for Minecraft: TPA requests, homes, shared landmarks, `/back` and death-point return. Server-side only; client installation is optional. Fabric 26.2 / 26.3 / 26.4 and NeoForge 1.21.1 are supported.

## Summary (CurseForge field)

Chat-first teleport mod for Fabric 26.x and NeoForge 1.21.1: TPA, homes, shared landmarks, /back, death-point return, and in-game configuration.

## Features

- **Teleport requests** — `/xytpa tpa <player>` and `/xytpa tpahere <player>`, with clickable accept/reject buttons in chat. `/xytpa tpaccept [ID]` and `/xytpa tpreject [ID]` work with or without an ID. Ignore players with `/xytpa ignore <player>`, `/xytpa unignore <player>` and `/xytpa ignorelist`.
- **Homes** — `/xytpa home [name]`, `/xytpa set home [name]`, `/xytpa del home <name>` and `/xytpa list homes`; 3 homes per player by default.
- **Landmarks** — `/xytpa landmark [name]`, `/xytpa set landmark <name>`, `/xytpa del landmark <name>` and `/xytpa list landmarks`; 10 landmarks by default. Setting or deleting a landmark requires OP level 4.
- **Return points** — `/xytpa back`, `/xytpa backdeath` (alias `/xytpa deathback`) and `/xytpa clearback`; death-point return is off by default.
- **Teleport rules** — configurable warm-up (3 seconds by default), cooldown, combat blocking, disabled dimensions and safe landing search. A pending teleport is cancelled on death, logout or respawn.
- **In-game configuration** — OP level 4 can use `/xytpa config help` and `/xytpa config <key> <value>` (applies immediately, rolls back on failure), plus `/xytpa set reload` and `/xytpa set save`.
- **Chat UI and localization** — `/xytpa`, home lists and landmark lists are clickable; player, home and landmark name tab completion is kept. English and Simplified Chinese are included and follow the client language.
- **Per-world data** — player data is saved under `<world>/tpamod/*.json`.

## Downloads

| Platform | Minecraft | File | Dependency |
|---|---|---|---|
| Fabric | 26.2 | `xy_tpa-1.0.4+26.2-fabric.jar` | Fabric API ≥ 0.161.0+26.2 |
| Fabric | 26.3 | `xy_tpa-1.0.4+26.3-fabric.jar` | Fabric API ≥ 0.166.2+26.3 |
| Fabric | 26.4 | `xy_tpa-1.0.4+26.4-fabric.jar` | Fabric API ≥ 0.169.2+26.4 |
| NeoForge | 1.21.1 | `xy_tpa-1.0.4+1.21.1-neoforge.jar` | NeoForge 21.1.249+ |

Fabric uses Loader 0.20.1+ and Java 25; NeoForge 1.21.1 uses Java 21.

## Commands

All commands use `/xytpa`:

- `/xytpa tpa <player>`, `/xytpa tpahere <player>`, `/xytpa tpaccept [id]`, `/xytpa tpreject [id]`
- `/xytpa ignore <player>`, `/xytpa unignore <player>`, `/xytpa ignorelist`
- `/xytpa home [name]`, `/xytpa set home [name]`, `/xytpa del home <name>`, `/xytpa list homes`
- `/xytpa landmark [name]`, `/xytpa set landmark <name>`, `/xytpa del landmark <name>`, `/xytpa list landmarks` (OP4 for set/del)
- `/xytpa back`, `/xytpa backdeath` (alias `/xytpa deathback`), `/xytpa clearback`
- `/xytpa set reload`, `/xytpa set save`, `/xytpa config <key> <value>`, `/xytpa config help` (OP4)

## Data and install

- Config: `config/tpamod/tpa_config.json`; edit in game with `/xytpa config <key> <value>` (OP4), failed changes are not saved.
- Player data: `<world>/tpamod/*.json`, saved per world.
- Defaults: 3 homes, 10 landmarks, 3-second teleport warm-up, 60-second request timeout; death-point return is off by default.
- English and Simplified Chinese follow the client language.

## AI assistance

This mod was developed with the help of DeepSeek (AI). Code, documentation, and text were drafted with AI assistance, and the author reviewed and tested the result before release.

Author: xiaoyu9430
