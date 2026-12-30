## 1.0.6 (Fabric 26.2 / 26.3 / 26.4, NeoForge 1.21.1) — 2026-12-31

- Moved shared pure-Java gameplay logic into the `core` module; Fabric packages it as a nested jar, while NeoForge bundles it into the main mod jar.
- Version 1.0.6 is a refactoring release; gameplay behavior is unchanged.
- Versions: `1.0.6+26.2-fabric`, `1.0.6+26.3-fabric`, `1.0.6+26.4-fabric`, `1.0.6+1.21.1-neoforge`.

## 1.0.5 (Fabric 26.2 / 26.3 / 26.4, NeoForge 1.21.1) — 2026-12-26

- Switched the project to the MIT License (open source) and added the source code link to the documentation.
- No gameplay or behavior changes.
- Versions: `1.0.5+26.2-fabric`, `1.0.5+26.3-fabric`, `1.0.5+26.4-fabric`, `1.0.5+1.21.1-neoforge`.

## 1.0.4 (Fabric 26.2 / 26.3 / 26.4, NeoForge 1.21.1) — 2026-12-24

**Changes over 1.0.3 — use 1.0.4 or newer.**

- Fabric 26.2 / 26.3 / 26.4 now match NeoForge: single `/xytpa` command, `/xytpa config` with atomic reload and rollback, safe world switching/data relocation, save/reload reports, and pending-teleport cancellation on death/logout/respawn.
- `/xytpa` shows `/xytpa help`; `/xytpa config` shows `/xytpa config help`. Tab completion is removed at these positions and replaced by clickable chat help; player/home/landmark completion is kept.
- Fixed command arguments shown incorrectly in chat.
- Aligned language files, removed unused keys and unused code.
- Versions: `1.0.4+26.2-fabric`, `1.0.4+26.3-fabric`, `1.0.4+26.4-fabric`, `1.0.4+1.21.1-neoforge`.

Files: Fabric 26.2 / 26.3 / 26.4 need Fabric API ≥ 0.161.0+26.2 / 0.166.2+26.3 / 0.169.2+26.4; NeoForge 1.21.1 needs NeoForge 21.1.249+.

## 1.0.3 — 2026-12-21

Unified teleport flow, configurable requests and warm-up, safe landings, homes/landmarks/return points, and permission changes.
