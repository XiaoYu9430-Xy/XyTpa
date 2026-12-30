# Fabric 26.2 纯 Java 可拆代码清单与拆分方案（按审查意见修正版）

> 范围：仅 `Fabric/XyTpa26.2`（Fabric mod，MC 26.2，Java 25，Loom 1.19.7，Fabric API 0.161.0+26.2）。
> 本轮只改文档，不改代码、不建工程、不改构建；NeoForge 与 Fabric 26.3/26.4 不碰。
> 对外约定保持不变：配置 19 个字段名、日志名 `xy_tpa`、语言键前缀 `tpamod.*`、数据目录与 `.tmp`/`.corrupt` 后缀、根命令 `/xytpa`。
> 审查报告末尾内容未完整传递，凡依赖该部分结论的条目在原位置直接标“待确认”。

---

## 一、修正后的可拆分清单

### 1.1 判定依据、总量与新工程命名

- 判定方式：对 70 个 `.java` 逐文件扫描 `net.minecraft` / `net.fabricmc` / `com.mojang` 导入，再对无 MC 导入的文件扫描隐藏全限定名；无 MC/Fabric 引用者为候选。
- 总量（Minecraft Mod/Plugin Engineer 编译探针验证）：候选集 **45 个文件 / 4176 行**（全项目 70 文件 / 7316 行）；以 `javac --release 21 -cp gson:slf4j` 单独编译，仅 2 个文件 3 处未解析符号：`DataPaths` 中引用 `TpaServices.CONFIG_DIR` 的两处，以及 `TeleportPolicy.isInCombat`；补 3 个 stub 后整集零错误编译（61 个 class）。
- 外部依赖边界：Gson 用户为 `ConfigLoader` 与 5 个 Store；SLF4J 用户为 `DataPaths`、`ConfigLoader`、5 个 Store、`AsyncSaver`、`JsonStorage`、`HomeServiceImpl`、`LandmarkServiceImpl`、`BackServiceImpl`。二者现未在 `build.gradle` 显式声明，靠 Loom 传递。
- 新工程目录：`xy_tpa_new/core`（与 `Fabric/`、`NeoForge/` 并列），Gradle 路径 `:core`，`java-library`。
- 模块/产物名：`xy-tpa-core`（产物 `xy-tpa-core-1.0.5.jar`）；group `com.xiaoyu.xy_tpa`；version `1.0.5`（纯 semver）。
- 统一包根：`com.xiaoyu.xytpa.core`（沿用上一轮建议，最终待确认）。专家备选：保留 `tpa.*`（零 import 改动、但 split package）；`com.xiaoyu.xy_tpa.core`。
- 按类别分子包（1:1 对应现有子包，便于机械改名）：

| 子包 | 类别 | 文件数 |
| --- | --- | --- |
| `api` | 纯接口、结果类型、枚举、值对象 | 15 |
| `config` | 配置 DTO、加载器、路径校验、路径解析与旧数据迁移 | 3 搬入 + 2 新址 |
| `data` | 内存/持久化 Store | 6 |
| `data.model` | 数据模型（Home/Landmark/DeathPoint/BackPoint/TpaRequest/PlayerRequestPreferences） | 6 |
| `data.storage` | 异步写、原子 JSON 存储、加载失败、保存回调/跟踪 | 5 |
| `request` | 请求与请求偏好业务实现 | 2 |
| `teleport` | 返回点业务实现、传送策略（整类搬入，isInCombat 除外） | 2 |
| `home` | 家业务实现 | 1 |
| `landmark` | 地标业务实现 | 1 |
| `util` | 时钟、名称校验 | 2 |
| `command` | 命令串契约常量（ChatClickCommands、CommandArgs） | 2 |

### 1.2 逐文件旧包名/类名 → 新包名/类名

#### `api`：旧 `tpa.api` → 新 `com.xiaoyu.xytpa.core.api`（15 个，整类搬）

| 旧包名.类名 | 新包名.类名 |
| --- | --- |
| `tpa.api.PlayerView` | `com.xiaoyu.xytpa.core.api.PlayerView` |
| `tpa.api.BackService` | `com.xiaoyu.xytpa.core.api.BackService` |
| `tpa.api.HomeService` | `com.xiaoyu.xytpa.core.api.HomeService` |
| `tpa.api.LandmarkService` | `com.xiaoyu.xytpa.core.api.LandmarkService` |
| `tpa.api.RequestService` | `com.xiaoyu.xytpa.core.api.RequestService` |
| `tpa.api.RequestPreferenceService` | `com.xiaoyu.xytpa.core.api.RequestPreferenceService` |
| `tpa.api.TeleportService` | `com.xiaoyu.xytpa.core.api.TeleportService` |
| `tpa.api.TeleportCallback` | `com.xiaoyu.xytpa.core.api.TeleportCallback` |
| `tpa.api.TeleportFailure` | `com.xiaoyu.xytpa.core.api.TeleportFailure` |
| `tpa.api.TeleportMode` | `com.xiaoyu.xytpa.core.api.TeleportMode` |
| `tpa.api.TeleportOptions` | `com.xiaoyu.xytpa.core.api.TeleportOptions` |
| `tpa.api.TeleportResult` | `com.xiaoyu.xytpa.core.api.TeleportResult` |
| `tpa.api.RequestCreationResult` | `com.xiaoyu.xytpa.core.api.RequestCreationResult` |
| `tpa.api.ReloadPlan` | `com.xiaoyu.xytpa.core.api.ReloadPlan` |
| `tpa.api.ReloadResult` | `com.xiaoyu.xytpa.core.api.ReloadResult` |

注：`RequestService` 的 javadoc 中 `{@link RequestExpiry}` 指向平台类，搬后为悬空链接，需删或改。

#### `data.model`：旧 `tpa.data.model` → 新 `com.xiaoyu.xytpa.core.data.model`（6 个，整类搬）

| 旧包名.类名 | 新包名.类名 |
| --- | --- |
| `tpa.data.model.Home` | `com.xiaoyu.xytpa.core.data.model.Home` |
| `tpa.data.model.Landmark` | `com.xiaoyu.xytpa.core.data.model.Landmark` |
| `tpa.data.model.DeathPoint` | `com.xiaoyu.xytpa.core.data.model.DeathPoint` |
| `tpa.data.model.BackPoint` | `com.xiaoyu.xytpa.core.data.model.BackPoint` |
| `tpa.data.model.TpaRequest` | `com.xiaoyu.xytpa.core.data.model.TpaRequest` |
| `tpa.data.model.PlayerRequestPreferences` | `com.xiaoyu.xytpa.core.data.model.PlayerRequestPreferences` |

注：保持 public final 字段 + 构造器，不要改 record（`Home.createdAt` 等靠 Gson 反射填充）。

#### `data.storage`：旧 `tpa.data.storage` → 新 `com.xiaoyu.xytpa.core.data.storage`（5 个，整类搬）

| 旧包名.类名 | 新包名.类名 | 方法要点 |
| --- | --- | --- |
| `tpa.data.storage.AsyncSaver` | `com.xiaoyu.xytpa.core.data.storage.AsyncSaver` | `submit` / `submitAndWait` / `flush` / `beginBudget` / `clearBudget` / `flushUntilDone` |
| `tpa.data.storage.JsonStorage` | `com.xiaoyu.xytpa.core.data.storage.JsonStorage` | `writeAtomic` / `readString` / `backupCorrupt` / `pruneCorruptBackups` |
| `tpa.data.storage.LoadFailure` | `com.xiaoyu.xytpa.core.data.storage.LoadFailure` | 枚举 5 值 |
| `tpa.data.storage.SaveCallback` | `com.xiaoyu.xytpa.core.data.storage.SaveCallback` | 函数式接口 |
| `tpa.data.storage.SaveTracker` | `com.xiaoyu.xytpa.core.data.storage.SaveTracker` | `begin` / `markDirty` / `isDirty` / `hasPending` / `reset` 与内部 `SaveAttempt` |

#### `data`：旧 `tpa.data` → 新 `com.xiaoyu.xytpa.core.data`（6 个，整类搬）

| 旧包名.类名 | 新包名.类名 |
| --- | --- |
| `tpa.data.RequestStore` | `com.xiaoyu.xytpa.core.data.RequestStore` |
| `tpa.data.HomeStore` | `com.xiaoyu.xytpa.core.data.HomeStore` |
| `tpa.data.LandmarkStore` | `com.xiaoyu.xytpa.core.data.LandmarkStore` |
| `tpa.data.BackPointStore` | `com.xiaoyu.xytpa.core.data.BackPointStore` |
| `tpa.data.DeathPointStore` | `com.xiaoyu.xytpa.core.data.DeathPointStore` |
| `tpa.data.RequestPreferenceStore` | `com.xiaoyu.xytpa.core.data.RequestPreferenceStore` |

#### `config`：旧 `tpa.config` → 新 `com.xiaoyu.xytpa.core.config`（3 搬入 + 2 新址）

| 旧包名.类名 | 新包名.类名 | 备注 |
| --- | --- | --- |
| `tpa.config.TpaConfig` | `com.xiaoyu.xytpa.core.config.TpaConfig` | 19 个 public 字段名不变 |
| `tpa.config.ConfigLoader` | `com.xiaoyu.xytpa.core.config.ConfigLoader` | 原方法全部保留 |
| `tpa.config.DataPaths` | `com.xiaoyu.xytpa.core.config.DataPaths` | 先解耦 `TpaServices.CONFIG_DIR`（见 2.2 第 1 步） |
| 新址：`tpa.TpaServices` 的 `resolveDataPath` | `com.xiaoyu.xytpa.core.config.DataPathResolver.resolve` | 见 1.4 遗漏 1 |
| 新址：`tpa.TpaServices` 的 `legacyOrDefault` / `isCustomPath` / `describeRelocationFailure` | `com.xiaoyu.xytpa.core.config.DataPathResolver` 同名方法 | 见 1.4 遗漏 1 |
| 新址：`tpa.TpaServices` 的 `migrateLegacy` 与 `MigrationOutcome` | `com.xiaoyu.xytpa.core.config.LegacyDataMigrator.migrateLegacy` 与嵌套 `MigrationOutcome` | 见 1.4 遗漏 1 |

#### `request`：旧 `tpa.request` → 新 `com.xiaoyu.xytpa.core.request`（2 个，整类搬）

| 旧包名.类名 | 新包名.类名 | 方法要点 |
| --- | --- | --- |
| `tpa.request.RequestServiceImpl` | `com.xiaoyu.xytpa.core.request.RequestServiceImpl` | `createRequest` / `getRemainingRequestCooldownSeconds` / `countRequestsByRequester` / `getRequest` / `getLatestRequestForTarget` / `removeRequest` / `claimRequest` / `hasPendingRequests` / `cleanupExpiredRequests` / `clear` / `clearRequesterState` |
| `tpa.request.RequestPreferenceServiceImpl` | `com.xiaoyu.xytpa.core.request.RequestPreferenceServiceImpl` | `relocate` / `loadFailure` / `isIgnored` / `ignore` / `unignore` / `findIgnoredByName` / `getIgnoredPlayers` / `save` / `saveAsync` / `hasUnsavedData` / `retrySaveIfDirty` / `saveNow` |

#### `teleport`：旧 `tpa.teleport` → 新 `com.xiaoyu.xytpa.core.teleport`（2 个）

| 旧包名.类名 | 新包名.类名 | 备注 |
| --- | --- | --- |
| `tpa.teleport.BackServiceImpl` | `com.xiaoyu.xytpa.core.teleport.BackServiceImpl` | 构造已注入 `Consumer<Runnable>` 与 `Function<UUID,PlayerView>`，整类纯 |
| `tpa.teleport.TeleportPolicy` | `com.xiaoyu.xytpa.core.teleport.TeleportPolicy` | 整类进 core；仅 `isInCombat(ServerPlayer, MinecraftServer)` 留平台侧（移入 `TeleportServiceImpl` 或平台 `adapter.CombatCheck`） |

#### `home`、`landmark`：旧 `tpa.home`、`tpa.landmark` → 新 `...core.home`、`...core.landmark`

| 旧包名.类名 | 新包名.类名 |
| --- | --- |
| `tpa.home.HomeServiceImpl` | `com.xiaoyu.xytpa.core.home.HomeServiceImpl` |
| `tpa.landmark.LandmarkServiceImpl` | `com.xiaoyu.xytpa.core.landmark.LandmarkServiceImpl` |

#### `util`：旧 `tpa.util` → 新 `com.xiaoyu.xytpa.core.util`（2 个，整类搬）

| 旧包名.类名 | 新包名.类名 |
| --- | --- |
| `tpa.util.MonotonicClock` | `com.xiaoyu.xytpa.core.util.MonotonicClock` |
| `tpa.util.NameValidator` | `com.xiaoyu.xytpa.core.util.NameValidator` |

#### `command` 串契约：旧 `tpa.chat` / `tpa.command` → 新 `com.xiaoyu.xytpa.core.command`（2 个）

| 旧包名.类名 | 新包名.类名 | 备注 |
| --- | --- | --- |
| `tpa.chat.ChatClickCommands` | `com.xiaoyu.xytpa.core.command.ChatClickCommands` | 4 个返回命令串的静态方法：`tpAccept` / `tpReject` / `home` / `landmark` |
| `tpa.command.CommandArgs` | `com.xiaoyu.xytpa.core.command.CommandArgs` | 纯常量：`player` / `name` / `requestId` / `key` / `value`；见 1.3 误判 C |

#### 明确不拆（保留在 `Fabric/XyTpa26.2`）

- `tpa.adapter.*`、`tpa.TpaModInitializer`、`tpa.TpaServices`（整类下沉 6 个纯成员后的平台装配部分）
- `tpa.command.*` 除 `CommandArgs` 外的全部命令实现
- `tpa.event.*`
- `tpa.chat.*` 除 `ChatClickCommands` 外的展示层（`Messages` / `ChatComponents` / `ChatButtons` / `RequestMessageBuilder` / `Translations`；`Translations` 是否拆见 1.5）
- `tpa.request.RequestExpiry`
- `tpa.teleport.*` 除 `BackServiceImpl` 与 `TeleportPolicy` 外的平台实现（`TeleportServiceImpl` / `TeleportValidator` / `SafeLocationFinder` / `TeleportCountdownService`）
- `TeleportPolicy.isInCombat`

### 1.3 三处误判：原结论 → 新结论 → 理由

#### 误判 A（高，方向性）：对 `TeleportPolicy` 做“挑纯方法搬”

- **原结论**：只把 `isFeatureEnabled` / `isDimensionDisabled` / `failureMessageKey` 三个纯方法搬进 core，`isInCombat` 留在原类或接口化。
- **新结论**：**整类** `tpa.teleport.TeleportPolicy` 搬进 core（`com.xiaoyu.xytpa.core.teleport.TeleportPolicy`）；只把 `isInCombat(ServerPlayer, MinecraftServer)` 这 8 行移到平台侧（`TeleportServiceImpl` 私有方法或 `adapter.CombatCheck`）。
- **理由**：该类共 66 行 4 个方法，唯一 MC 面积就是 `isInCombat`；整类搬后 5 个调用点（`BackServiceImpl` 的两处、`HomeServiceImpl`、`LandmarkServiceImpl`、`command/TpaCommand` 各一处）只改 import，无需为 3 个纯方法再拆接口。`isInCombat` 调用者只有 `TeleportServiceImpl` 两处，移走无外部影响。跨平台可见性目前只有“文件跨平台字节相同”的侧面证据，NeoForge 侧本轮不碰、留待后续实测（待确认）。

#### 误判 B（中）：`HomeServiceImpl` / `LandmarkServiceImpl` “需先解耦 `TeleportPolicy.isInCombat`”

- **原结论**：这两个业务类要拆，需先解耦 `isInCombat`。
- **新结论**：**不需要**解耦 `isInCombat`。两类的传送策略依赖只有 `TeleportPolicy.failureMessageKey(TeleportFailure)`，是纯方法；实际前置只有 `DataPaths`（`resolveTarget` 中的解析与保留文件校验）。
- **理由**：全项目 `isInCombat` 仅在 `TeleportPolicy` 定义、在 `TeleportServiceImpl` 调用，共 3 处；两类只调用 `failureMessageKey`。其余依赖（`AsyncSaver.flush`、已注入的 `mainThreadExecutor`）要么纯、要么已接口化。

#### 误判 C（中）：`command/*` 全部不可拆

- **原结论**：`tpa.command` 包所有类都绑定 MC/Brigadier，不可拆。
- **新结论**：漏了 `tpa.command.CommandArgs`（13 行，0 import，纯常量 `player` / `name` / `requestId` / `key` / `value`），可拆，与 `tpa.chat.ChatClickCommands` 一起放进 core 的 `command` 子包。
- **理由**：二者共同构成“命令串/命令参数契约”（`/xytpa` 子命令的参数名与点击命令文本），拆出后 mod 侧命令实现与 core 纯业务对同一契约；`CommandArgs` 属命令语法，不放 `util`。

### 1.4 四处遗漏（旧位置 → 新位置）

#### 遗漏 1：`TpaServices` 中 6 个纯成员被整类否定（高价值）

- **旧位置**：`tpa.TpaServices` 类中的 6 个 `private static` 成员——方法 `resolveDataPath(String, Path, Path, String)`、`legacyOrDefault(String, Path)`、`isCustomPath(String)`、`describeRelocationFailure(String, Path, LoadFailure)`、`migrateLegacy(String, Path, boolean)`，以及嵌套 `record MigrationOutcome(Path path)`。
- **新位置**：
  - `com.xiaoyu.xytpa.core.config.DataPathResolver.resolve(...)`（原 `resolveDataPath`）
  - `com.xiaoyu.xytpa.core.config.DataPathResolver.legacyOrDefault(...)`
  - `com.xiaoyu.xytpa.core.config.DataPathResolver.isCustomPath(...)`
  - `com.xiaoyu.xytpa.core.config.DataPathResolver.describeRelocationFailure(...)`（或独立 `RelocationFailureText`）
  - `com.xiaoyu.xytpa.core.config.LegacyDataMigrator.migrateLegacy(Path configDir, ...)`
  - `com.xiaoyu.xytpa.core.config.LegacyDataMigrator.MigrationOutcome`
- **理由**：只依赖 `Files` / `Path` / `JsonStorage` / `LoadFailure`，唯一耦合是静态 `CONFIG_DIR` 与 `MIGRATION_MARKER_PREFIX`。这是“旧数据迁移 + 路径回退 + 失败原因文案”，做错会丢玩家数据，目前无测试。

#### 遗漏 2：`resolveDataPath` 与两处 `resolveTarget` 三份近似复制

- **旧位置**：`tpa.TpaServices` 的 `resolveDataPath`；`tpa.home.HomeServiceImpl` 的私有 `resolveTarget`；`tpa.landmark.LandmarkServiceImpl` 的私有 `resolveTarget`。
- **新位置**：合并为一个 `com.xiaoyu.xytpa.core.config.DataPathResolver.resolve(...)`，由 `TpaServices`、`HomeServiceImpl`、`LandmarkServiceImpl` 共用。
- **理由**：三份都在做“解析 + 保留文件/白名单校验 + 非法/越界告警 + 回退默认”。合并后 `DataPaths` 改签名涉及 13 处调用点：`TpaServices` 两处、`ConfigCommand` 七处、`HomeServiceImpl` 两处、`LandmarkServiceImpl` 两处。告警日志与回退语义保持不变。

#### 遗漏 3：`docs/architecture.md` 的说法与拆分冲突（文档项，不搬代码）

- **旧位置**：`docs/architecture.md` 的“依赖规则”条目、“5. 版本差异”的 Java 源码条目、“6. 一致性检查”的各条目。
- **新位置**：不搬代码；改为“core / 平台层”两层描述，逐条改法见第三节。

#### 遗漏 4：日志名契约核验（正面结论，不搬代码）

- **旧位置**：13 个 MC-free 文件中的 `LoggerFactory.getLogger("xy_tpa")` 硬编码。
- **新位置**：搬入 core 后保持字面量 `"xy_tpa"` 不变（不改注入、不改名）。
- **理由**：日志名是 `architecture.md` §4 的外部约定；硬编码字面量不随包名变化；无需为此加注入。

### 1.5 条件候选（专家交叉结论）

- `tpa.teleport.TeleportCountdownService`：**不列 core**。真正阻塞是引用 `tpa.chat.Messages` 与玩家查找/`server.tell`；纯逻辑只有阶段判定与秒数取整（约 8-15 行）。要测可在 core 另抽约 15 行 `CountdownClock` / `CountdownPhase`。
- `tpa.chat.Translations`：**待确认**。两位专家存在分歧——Minecraft Mod/Plugin Engineer：把 `tr(ServerPlayer, ...)` 改为 `tr(String language, ...)` 后可拆，lang 资源随 core；Code Reviewer：不进 core，业务层传 `tpamod.*` 键、翻译发生在平台 `ServerPlayerAdapter`，属展示层且依赖 `/assets/xy_tpa/lang/*.json` 与 `player.clientInformation().language()`。本轮按“不进 core”记录，待确认。

---

## 二、更新后的拆分方案

### 2.1 新工程位置、命名与构建配置

- 目录 `xy_tpa_new/core/`（与 `Fabric/`、`NeoForge/` 同级；不放 `Fabric/`，也不另起脱离仓库的独立 Gradle 工程）。
- 根 `settings.gradle` 增加 `include 'core'`（放在 3 个 `include 'Fabric:...'` 之前）。
- `java-library`（不套 Loom，不依赖 MC/Fabric）；`group = com.xiaoyu.xy_tpa`，`base.archivesName = xy_tpa-core`，`version = 1.0.5`（纯 semver）。
- 自带 `repositories { mavenCentral() }`（现有 Fabric 模块都没有 repositories 块，靠 Loom 注入）。
- Java 级别建议 `options.release = 21`（纯源码只用 record 与 switch 表达式，21 编译通过，平台 25 可用；后续 NeoForge 兼容 21）——待确认。
- 依赖：`compileOnly` Gson、SLF4J（版本对齐 MC 26.2 运行时）；`testImplementation` JUnit Jupiter 5.11.4（本机缓存已有，可离线）；`test { useJUnitPlatform() }`。
- 包根 `com.xiaoyu.xytpa.core`，子包见 1.1。

### 2.2 拆分步骤（每步可独立编译）

1. **解 `DataPaths` 对 `TpaServices.CONFIG_DIR` 的依赖**（真 blocker：`TpaServices.CONFIG_DIR` 是 `FabricLoader.getInstance().getConfigDir()` 的 static final，裸 JVM 引用会触发类初始化 `NoClassDefFoundError`）：配置目录改为参数传入，改 13 处调用点；跑 `:Fabric:XyTpa26.2:build`。
2. **`TeleportPolicy` 整类准备**：把 `isInCombat` 移入 `TeleportServiceImpl`（两个调用点），其余 3 个方法随整类入 core；5 个调用点只改 import。
3. **建 `core` 模块**：搬 `api` / `config`（含 `DataPathResolver`、`LegacyDataMigrator`）/ `data`（含 `model`、`storage`）/ `util`。
4. **搬业务实现**：`request`、`teleport`（`BackServiceImpl`、`TeleportPolicy`）、`home`、`landmark`、命令串契约（`ChatClickCommands`、`CommandArgs`）；删除 `RequestService` 中对 `RequestExpiry` 的悬空 javadoc 链接。
5. **平台模块接线**：Fabric 模块加 `include(project(':core'))` 与 `compileOnly project(':core')`（是否同时需要 `implementation` 实测确认，见 4.1）；删除已搬走的 45 个文件；保留平台层 25 个文件。
6. **补单测**（收益最高）：`LegacyDataMigrator.migrateLegacy`、`ConfigLoader` 的边界钳制、`DataPaths.resolve` 优先级、`JsonStorage` 原子写/.corrupt、`HomeServiceImpl` / `LandmarkServiceImpl` 保存路径（`AsyncSaver` 预算注入见 4.2）。
7. **构建 + 运行冒烟**：`:Fabric:XyTpa26.2:build` → `unzip -l` 检查 `META-INF/jars/` → `runServer` 检查无 `NoClassDefFoundError`、命令与数据路径行为不变。
8. **同步文档**：按第三节修改 `docs/architecture.md`。

本轮只出文档：上述 1-8 步均未执行；`core` 目录未创建；Fabric 26.2 现有编译与功能不变。

---

## 三、需要跟着改的项目文档说法清单

仅列与三处误判、四处遗漏直接相关的说法。

| 文档与位置 | 现有说法 | 为什么对不上 | 改成什么 |
| --- | --- | --- | --- |
| `docs/architecture.md` §1“依赖规则”第 2 条 | “`request`、`home`、`landmark`、`teleport` 实现 `api` 接口，可依赖 `data`、`config`、`util`、`chat`” | core 禁止依赖 `chat` 等平台包；与误判 B、C 及遗漏 3 直接相关 | 改为“core 内 `request`/`home`/`landmark`/`teleport` 可依赖 `data`、`config`、`util`，不得依赖 `chat`、`command`（含 `CommandArgs` 之外的命令实现）、`event`、`adapter`、`TpaServices` 或任何 MC/Fabric 类；消息只传 `tpamod.*` 翻译键” |
| `docs/architecture.md` §1“依赖规则”第 1 条、第 5 条 | “`command` 依赖 `api` 接口、`chat`、`config` 与 `data.model`…；根包负责装配和初始化：`TpaModInitializer` 创建并注入服务” | 拆分后装配只在平台层；`CommandArgs` 进 core 后 `command` 包跨两层 | 改为“平台层 `tpa.command` 依赖 `api`/`config`/`data.model` 与 core 的 `CommandArgs`/`ChatClickCommands`；装配与初始化只在平台层（`TpaModInitializer` + `TpaServices`），core 不做装配” |
| `docs/architecture.md` §1“依赖规则”第 7 条 | “如未来出现 26.2/26.3 API 差异，差异只允许进入 `tpa.adapter` 的平台适配实现” | 拆分后新增 core 层，需同时约束纯 Java 层；与误判 A 的 `isInCombat` 迁移直接相关 | 改为“API 差异只允许进入平台层（`tpa.adapter` 或留在 Fabric 模块的平台实现），不得进入 `core`” |
| `docs/architecture.md` §3“类迁移/重命名映射”中 `GroupCommand` 行 | “根命令只注册一次；新增 `CommandRegistry`、`CommandArgs`” | `CommandArgs` 拆入 core 的 `command` 子包，映射行未体现 | 改为“新增 `CommandRegistry`（平台）；`CommandArgs` 与 `ChatClickCommands` 归 core 的 `com.xiaoyu.xytpa.core.command`” |
| `docs/architecture.md` §5“版本差异” Java 源码条目 | “三个 Fabric 模块（26.2 / 26.3 / 26.4）完全一致，无版本分支、无 `VersionAdapter` 类” | 拆分后纯 Java 源码在 `core`，模块只剩平台层；与遗漏 3 直接相关 | 改为“共享纯 Java 源码由 `:core` 提供；三个 Fabric 模块仅保留平台层，平台层源码彼此一致，无版本分支、无 `VersionAdapter`” |
| `docs/architecture.md` §6“一致性检查”各条 | “三个 Fabric 模块 `src/main/java` 目录一致”“各模块分别为三个 `build` 编译通过”“项目没有自动化测试” | 拆分后模块 `src/main/java` 只含平台层，需新增 core 的检查项；引入 core 单测后“没有自动化测试”失效 | 改为“三个 Fabric 模块平台层目录一致；`core` 独立编译并通过单元测试；各模块 `build` 编译通过；项目具备 core 单元测试（平台层仍以编译+构建验证为主）” |
| `docs/architecture.md` §4“外部契约”日志名条目 | “`xy_tpa` 日志名” | 与遗漏 4 相关：13 个纯文件硬编码日志名，拆出后保持字面量不变 | 不需要改；拆分时保持 `LoggerFactory.getLogger("xy_tpa")` 字面量 |
| `docs/architecture.md` §4“外部契约”配置/数据/命令条目 | 19 个配置字段名、`<world>/tpamod/` 数据文件、`.tmp`/`.corrupt`、根命令 `/xytpa`、entrypoint `tpa.TpaModInitializer` | 属必须保持的契约；若最终决定改入口包名需同步 | 保持原样；仅当入口改包时同步 `fabric.mod.json` 的 `entrypoints.main` 与本文 |
| `docs/建议.md` | 未核对 | 审查报告未覆盖，无法确认是否含与拆分冲突的说法 | **待确认**：拆分前人工核对 |

---

## 四、动手前必须验证的疑点清单

### 4.1 新工程代码怎么进 mod 包（重点）

**背景事实**（来自审查）：Fabric loader 0.20.1 的 `ModDiscoverer.computeJarStream()` 会忽略无 `fabric.mod.json` 的嵌套 jar；Loom 1.19.7 的 `NestableJarGenerationTask.makeNestableJar()` 会为纯库 jar 自动生成最小 `fabric.mod.json`（`fabric-loom:generated: true`），`JarNester` 写入 `META-INF/jars/` 并自动追加父 fmj 的 `jars` 数组；`include` 为 `transitive=false`（core 的 gson/slf4j 不会被打进 jar）。

两条做法对比：

| 维度 | 做法 A：Loom `include(project(':core'))`（Jar-in-Jar） | 做法 B：构建期把 core 类合并进 mod jar（shadow/repack） |
| --- | --- | --- |
| 产物形态 | 主 mod jar 内嵌 `META-INF/jars/xy-tpa-core-1.0.5.jar`，是独立嵌套 mod | 单个 jar，core 的 class 直接合并 |
| fmj 要求 | core 需有 fmj：Loom 自动生成，或手写最小 fmj；父 fmj 不要手写 `jars` | 无 fmj 要求，不依赖 loader 语义 |
| class/资源可见性 | 按 Fabric API 嵌套 jar 互见推断可行，**尚未实测**；若 `Translations` 进 core 还需实测嵌套 jar 资源读取 | 类/资源天然同 jar，最稳 |
| 本机离线可用性 | 无需额外插件，Loom 原生支持 | shadow 插件未在本机缓存，离线不可用；需自写 repack 或联网 |
| dev/prod 一致性 | dev 运行对 include 走 nestable jar 逻辑，需实测 IDEA run 配置 | 手工合并需同时适配 dev 构建 |
| 依赖传递 | core 的 gson/slf4j 需 `compileOnly`，运行期由 MC/loader 提供 | 同左，且需防重复打包依赖 |
| 推荐 | **推荐**：改动最小、Loom 原生 | 备选/回退：仅当 A 的嵌套类可见性实测失败时考虑 |

**推荐做法 A**：`include(project(':core'))`，模块内加 `compileOnly project(':core')`（是否还需 `implementation` 实测确认，避免 classpath 重复），core 的 fmj 可用 Loom 自动生成或手写最小版；不手写父 fmj `jars`。

**动手前必须先测**：

1. `:Fabric:XyTpa26.2:build` 是否通过；`unzip -l` 查看 mod jar 中是否出现 `META-INF/jars/xy-tpa-core-1.0.5.jar`。
2. `runServer`（或 dev client）启动无 `NoClassDefFoundError` / `ClassNotFoundException`，主 mod 入口能加载 core 包内类（如 `BackServiceImpl`）。
3. 嵌套 jar 的 classloader 可见性：主 mod 直接引用 core 类；若 core 含资源（仅当 `Translations` 进 core，待确认），`getResourceAsStream` 在开发/生产环境能否读到。
4. `include` + `compileOnly`/`implementation` 组合是否产生 classpath 或 fmj 重复告警；core 用纯 semver `1.0.5` 避免 Loom 版本告警。
5. `runServer` 下命令面、配置 19 字段、数据路径迁移行为无回归。

> 待确认：审查报告尾部被截断，上述 Loom 自动生成 fmj 的细节来自已收到部分与 Minecraft Mod/Plugin Engineer 报告，最终以实测 `unzip -l` 与 `runServer` 结果为准。

### 4.2 其他必须验证/待确认项

| # | 事项 | 说明 | 验证/决策 |
| --- | --- | --- | --- |
| 1 | `DataPaths` 类初始化 blocker | `DataPaths` 两处读 `TpaServices.CONFIG_DIR`；`TpaServices.CONFIG_DIR` 为 `FabricLoader` 的 static final；core 单测裸 JVM 触发类初始化即 `NoClassDefFoundError` | 拆前完成 2.2 第 1 步；验证 core 单测不加载 `TpaServices` |
| 2 | Java 级别 21 还是 25 | Fabric 模块 `options.release=25`；纯源码无 22+ 语法 | 建议 core 用 `release=21`（待确认）；实测 Loom 模块依赖 21 字节码无问题 |
| 3 | Gson/SLF4J 版本对齐 | 现状未显式声明，靠 Loom 传递 | 用 `:Fabric:XyTpa26.2:dependencies` 或 `runServer` 打印 `Gson.class.getPackage().getImplementationVersion()` 对齐；core 写 `compileOnly`；避免重复打包 |
| 4 | 模型不要改 record | `Home.createdAt` 等不在构造参数，靠 public final 字段反射填充 | 保持现有类结构；不因拆分改 record |
| 5 | `AsyncSaver` 静态池与 `ThreadLocal` 预算 | 全项目无 `shutdown()`；单测共享写线程与预算；预算由平台 `GroupCommand`、`ConfigCommand` 的 `beginBudget`/`clearBudget` 设置，core 侧 7 处调用读它 | 建议抽 `SaveQueue` 接口注入（平台实现），或至少加测试可重置入口；同时改平台侧 `GroupCommand`、`ConfigCommand`、`TpaServices` 的对应调用（范围待确认） |
| 6 | `Translations` 是否进 core（专家分歧） | 依赖 `/assets/xy_tpa/lang/*.json` 与 `player.clientInformation().language()` | **待确认**：本轮按不进 core 记录；若进 core 需同时搬 lang 资源并实测嵌套 jar 资源读取 |
| 7 | `TeleportValidator` 契约泄漏 | `TeleportValidator` 把 `PlayerView` 强转为 `ServerPlayerAdapter`，`Validated` 首个分量也是 `ServerPlayerAdapter`；`TeleportFailure.PLAYER_NOT_ADAPTER` 定义在 core api 却语义指向平台类 | 拆分后 core 单测不能 mock `PlayerView` 直接喂真实 `TeleportService`，须 mock `TeleportService`；是否改名/接口化待确认 |
| 8 | `RequestServiceImpl` 的 `lastRequestAt` 非线程安全 | 普通 `HashMap`，仅 `clear` 与 `computeIfPresent` 访问；依赖“只在主线程访问”的隐式约束 | 搬入 core 后把该约束写进类注释并补单测；本轮不改行为 |
| 9 | `RequestServiceImpl` 悬空 javadoc | `{@link RequestExpiry}` 指向平台类，是 MC-free 文件中唯一悬空链接 | 搬前删/改链接 |
| 10 | 时钟语义 | 落盘字段用 wall-clock（`Home`/`Landmark`/`DeathPoint` 构造中的 `System.currentTimeMillis()`）；`MonotonicClock` 仅用于内存态 `TpaRequest`/`RequestServiceImpl` | 保持不混用；在 core javadoc 写明“持久化字段不得使用 `MonotonicClock`” |
| 11 | 平台差异范围 | 审查确认 Fabric 26.2/26.3/26.4 的 `src/main/java` 逐字节相同；与 NeoForge 1.21.1 对比仅 11 个文件 + 2 个入口名不同 | 本轮只动 Fabric 26.2 拆分方案；其他版本复用留待后续，不纳入本轮 |
| 12 | 文档同步 | 第三节列出的 `architecture.md` 说法 | 拆分 PR 内同步修改；`docs/建议.md` 待人工核对（待确认） |

---

## 五、专家交叉复核结论摘要

- **Code Reviewer**：清单方向正确、需修正后执行；70 个 `.java` 全量扫描无 MC import 的 43 个文件无隐藏 MC 引用；Fabric 26.2 与 NeoForge 1.21.1 逐文件 diff 仅 13 处差异且全在 MC-bound 文件，45 个纯文件逐字节相同，拆分边界即事实共享边界。确认 3 处误判、4 处遗漏；最高风险是 core 产物如何进 mod jar（`include` 对无 fmj 嵌套 jar 的行为需实测）。
- **Minecraft Mod/Plugin Engineer**：编译探针在 `javac --release 21 -cp gson:slf4j` 下验证候选集 45 文件 / 4176 行，仅 3 处未解析符号（`DataPaths` 两处、`TeleportPolicy.isInCombat`），补 stub 后零错误编译；确认 `DataPaths` 真 blocker、`Home/Landmark` 不依赖 `isInCombat`、漏 `CommandArgs` 与 `TpaServices` 6 个纯成员；给出 Loom 自动补 fmj、`include` 非传递、`repositories{mavenCentral}`、JUnit 5.11.4 离线可用、shadow 未缓存等落地细节；建议 `core` 用 `release=21`。
- **共同结论**：`TeleportCountdownService` 不值得列 core；`Translations` 存在分歧（待确认）。
- **本轮未做**：未改任何代码、未建 `core` 工程、未执行构建；Fabric 26.2 现状编译与功能保持不变。审查报告末尾被截断，依赖未传递部分的内容已标“待确认”。
