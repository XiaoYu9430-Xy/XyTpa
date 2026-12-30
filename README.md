# XY TPA (xy_tpa)

A chat-first teleport mod for Minecraft: TPA requests, homes, shared landmarks, `/back` and death-point return. Supports Fabric 26.2 / 26.3 / 26.4 and NeoForge 1.21.1. The mod runs server-side; installing it on clients is optional.

## Features

- **Teleport requests** — `/xytpa tpa <player>` and `/xytpa tpahere <player>`, delivered with clickable accept/reject buttons in chat. `/xytpa tpaccept [ID]` and `/xytpa tpreject [ID]` work with or without an ID. Manage ignored players with `/xytpa ignore <player>`, `/xytpa unignore <player>` and `/xytpa ignorelist`.
- **Homes** — `/xytpa home [name]`, `/xytpa set home [name]`, `/xytpa del home <name>` and `/xytpa list homes`; 3 homes per player by default.
- **Landmarks** — `/xytpa landmark [name]`, `/xytpa set landmark <name>`, `/xytpa del landmark <name>` and `/xytpa list landmarks`; 10 landmarks per server by default. Setting or deleting a landmark requires OP level 4.
- **Return points** — `/xytpa back`, `/xytpa backdeath` (alias `/xytpa deathback`) and `/xytpa clearback`; death-point return is off by default.
- **Teleport rules** — configurable warm-up (3 seconds by default), cooldown, combat blocking, disabled dimensions and safe landing search. A pending teleport is cancelled on death, logout or respawn.
- **In-game configuration** — OP level 4 can use `/xytpa config help` and `/xytpa config <key> <value>` (applies immediately, rolls back on failure), plus `/xytpa set reload` and `/xytpa set save`.
- **Chat UI and localization** — `/xytpa`, home lists and landmark lists are clickable; player, home and landmark name tab completion is kept. English and Simplified Chinese are included and follow the client language.
- **Per-world data** — player data is saved under `<world>/tpamod/*.json`, so different worlds do not mix data.

## Downloads and versions

| Platform | Minecraft | File | Dependency |
|---|---|---|---|
| Fabric | 26.2 | `xy_tpa-1.0.6+26.2-fabric.jar` | Fabric API ≥ 0.161.0+26.2 |
| Fabric | 26.3 | `xy_tpa-1.0.6+26.3-fabric.jar` | Fabric API ≥ 0.166.2+26.3 |
| Fabric | 26.4 | `xy_tpa-1.0.6+26.4-fabric.jar` | Fabric API ≥ 0.169.2+26.4 |
| NeoForge | 1.21.1 | `xy_tpa-1.0.6+1.21.1-neoforge.jar` | NeoForge 21.1.249+ |

Fabric requires Fabric Loader 0.20.1+ and Java 25; NeoForge 1.21.1 requires Java 21.

## Build

The Fabric modules require JDK 25, and the NeoForge module requires JDK 21:

```bash
# Fabric 26.2 / 26.3 / 26.4
./gradlew build -Dorg.gradle.java.home=/path/to/jdk-25

# NeoForge 1.21.1 (separate Gradle project)
cd NeoForge/XyTpa1.21.1
./gradlew build -Dorg.gradle.java.home=/path/to/jdk-21
```

## Commands

All commands start with `/xytpa`; run `/xytpa` or `/xytpa help` to see the in-game help:

- Teleport: `/xytpa tpa <player>`, `/xytpa tpahere <player>`, `/xytpa tpaccept [ID]`, `/xytpa tpreject [ID]`
- Ignore: `/xytpa ignore <player>`, `/xytpa unignore <player>`, `/xytpa ignorelist`
- Homes: `/xytpa home [name]`, `/xytpa set home [name]`, `/xytpa del home <name>`, `/xytpa list homes`
- Landmarks: `/xytpa landmark [name]`, `/xytpa set landmark <name>`, `/xytpa del landmark <name>`, `/xytpa list landmarks` (OP4 for set/del)
- Return: `/xytpa back`, `/xytpa backdeath` (alias `/xytpa deathback`), `/xytpa clearback`
- Admin: `/xytpa set reload`, `/xytpa set save`, `/xytpa config <key> <value>`, `/xytpa config help` (OP4)

## Configuration and data

- Config file: `config/tpamod/tpa_config.json`. OP4 can change it in game with `/xytpa config <key> <value>`; changes apply automatically and are not saved if they fail.
- Player data: `<world>/tpamod/*.json`, saved per world.
- Defaults: 3 homes per player, 10 landmarks per server, 3-second teleport warm-up, 60-second request timeout; death-point return is off by default.
- Language: English and Simplified Chinese follow the client language; the request notification prefix defaults to `[XyTpa]` and is only shown on notifications sent to the target of a request.
- Clickable chat: help entries fill the command into chat when clicked; home and landmark names teleport when clicked.

## AI assistance

This mod was developed with the help of DeepSeek (AI). Code, documentation, and text were drafted with AI assistance, and the author reviewed and tested the result before release.

## License

Open source under the [MIT License](LICENSE). Source code: https://github.com/XiaoYu9430-Xy/XyTpa

Author: xiaoyu9430
