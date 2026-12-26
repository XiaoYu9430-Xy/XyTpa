# XyTpa

XyTpa is a chat-first teleport mod for multiplayer Minecraft **26.2, 26.3 and 26.4** (Fabric). Teleport requests, homes, shared landmarks, return points and death-point return all work through one `/xytpa` command. The server does the work, so installing the mod on clients is optional.

**Old versions:** files for Minecraft versions below 26.x that are still listed on this page are outdated, have known issues, and are **not recommended**. Please use the 1.0.5 builds for 26.2, 26.3 and 26.4.

## Features

- **Teleport requests** — `/xytpa tpa <player>` and `/xytpa tpahere <player>`, with clickable accept/reject buttons in chat. `/xytpa tpaccept [ID]` and `/xytpa tpreject [ID]` work with or without an ID. Ignore players with `/xytpa ignore <player>`, `/xytpa unignore <player>` and `/xytpa ignorelist`.
- **Homes** — `/xytpa home [name]`, `/xytpa set home [name]`, `/xytpa del home <name>` and `/xytpa list homes`; 3 homes per player by default.
- **Landmarks** — `/xytpa landmark [name]`, `/xytpa set landmark <name>`, `/xytpa del landmark <name>` and `/xytpa list landmarks`; 10 landmarks by default. Setting or deleting a landmark requires OP level 4.
- **Return points** — `/xytpa back`, `/xytpa backdeath` (alias `/xytpa deathback`) and `/xytpa clearback`; death-point return is off by default.
- **Teleport rules** — configurable warm-up (3 seconds by default), cooldown, combat blocking, disabled dimensions and safe landing search. A pending teleport is cancelled on death, logout or respawn.
- **In-game configuration** — OP level 4 can use `/xytpa config help` and `/xytpa config <key> <value>` (applies immediately, rolls back on failure), plus `/xytpa set reload` and `/xytpa set save`.
- **Chat UI and localization** — `/xytpa`, home lists and landmark lists are clickable; player, home and landmark name tab completion is kept. English and Simplified Chinese are included and follow the client language.

## Downloads

| Minecraft | Loader | File | Requires |
| --- | --- | --- | --- |
| 26.2 | Fabric | `xy_tpa-1.0.5+26.2-fabric.jar` | Fabric API ≥ 0.161.0+26.2, Fabric Loader ≥ 0.20.1, Java 25 |
| 26.3 | Fabric | `xy_tpa-1.0.5+26.3-fabric.jar` | Fabric API ≥ 0.166.2+26.3, Fabric Loader ≥ 0.20.1, Java 25 |
| 26.4 | Fabric | `xy_tpa-1.0.5+26.4-fabric.jar` | Fabric API ≥ 0.169.2+26.4, Fabric Loader ≥ 0.20.1, Java 25 |

## Installation

1. Install Fabric Loader 0.20.1+ and the matching Fabric API.
2. Put the XyTpa jar for your Minecraft version into the server's `mods/` folder (or your client's for singleplayer/LAN).
3. Start the server. Settings are saved in `config/tpamod/tpa_config.json`; player data is stored per world in `<world>/tpamod/*.json`.

## AI assistance

This mod was developed with the help of DeepSeek (AI). Code, documentation, and text were drafted with AI assistance, and the author reviewed and tested the result before release.

## License

Open source under the MIT License. Source code: https://github.com/XiaoYu9430-Xy/XyTpa

XyTpa adds no blocks or items.
