# 项目结构与迁移说明

本文档记录 `xy_tpa_new` 在 1.0.4 阶段的结构：包布局、依赖方向、类职责、外部契约与版本差异。Fabric 26.2 已完成纯 Java 拆分：共享业务代码位于根工程 `core/`（包 `com.xiaoyu.xytpa.core`，不依赖 Minecraft/Fabric），`Fabric/XyTpa26.2/src/main/java` 只保留平台层；`Fabric/XyTpa26.3`、`Fabric/XyTpa26.4` 暂未拆分，仍各含完整源码。

> 本文档由作者整理，AI（DeepSeek）协助编写。

## 1. 包结构与依赖方向

```text
tpa/
  TpaModInitializer.java   模组入口：注册命令回调、事件监听并创建 TpaServices
  TpaServices.java         服务装配、旧数据迁移与服务器生命周期（启动/每 tick/停止）
  api/                     跨包接口、结果对象、回调与传送模式
    PlayerView              玩家视图接口（替代 IServerPlayer）
    TeleportService         传送接口（异步回调）
    TeleportCallback / TeleportMode / TeleportOptions / TeleportResult / TeleportFailure
    RequestService / RequestCreationResult / RequestPreferenceService / ReloadResult
    SaveCallback
    HomeService / LandmarkService / BackService
  adapter/                 平台适配层：ServerPlayerAdapter（ServerPlayer → PlayerView）
  command/                 命令层
    CommandRegistry         由入口装配并注册全部命令
    CommandArgs             命令参数名常量
    TpaCommand              /xytpa tpa、tpahere、tpaccept、tpreject 与请求控制
    HomeCommand             /home 及 /set home、/del home、/list homes 子命令构建
    LandmarkCommand         /landmark 及 /set landmark、/del landmark、/list landmarks 子命令构建
    BackCommand             /back、/backdeath、/deathback、/clearback
    GroupCommand            /set、/del、/list 分组根及 reload/save
  request/                 请求业务
    RequestServiceImpl      请求创建/冷却/上限/替换/过期/接受时锁定/偏好判定
    RequestExpiry           每 20 tick 检查一次过期并通知双方
    RequestPreferenceServiceImpl  接收开关与忽略列表
  home/                    HomeServiceImpl（家业务）
  landmark/                LandmarkServiceImpl（地标业务）
  teleport/                传送实现与返回点
    TeleportServiceImpl     实现 TeleportService：校验、倒计时、冷却、执行与回调
    TeleportPolicy          功能开关、维度限制、跨维度与战斗规则
    TeleportValidator       世界/坐标/玩家校验、坐标夹取与安全落点校验
    SafeLocationFinder      在目标附近寻找无岩浆、无碰撞且有支撑的落点
    TeleportCountdownService 管理传送倒计时、聊天栏逐秒提示与完成回调（无中途取消）
    BackServiceImpl         死亡点与传送前位置业务
  chat/                    聊天表现层
    Translations            加载语言资源与取模板
    ChatComponents          文本/颜色/分组
    ChatButtons             可点击按钮（接受/拒绝、填充 chip、直接执行 chip）
    ChatClickCommands       点击后执行的命令字符串
    Messages                消息发送、请求消息渐变前缀与 feedback
    RequestMessageBuilder   传送请求消息组件
  data/
    RequestStore            待处理请求内存表
    RequestPreferenceStore  请求偏好持久化
    HomeStore / LandmarkStore / DeathPointStore / BackPointStore
    model/                  Home、Landmark、DeathPoint、BackPoint、TpaRequest、PlayerRequestPreferences
    storage/                JsonStorage（原子写/坏文件备份）、AsyncSaver（异步落盘）、SaveTracker（脏标记/重试）
  config/
    TpaConfig               配置对象（字段名保持 JSON 键不变）
    ConfigLoader            加载/校验/保存/重载
  util/
    NameValidator           名称规范化与校验（原 Names）
  event/
    PlayerDeathListener     死亡事件转发（死亡点与清理 /back 快照）
    ServerLifecycleListener 启动/每 tick/停止事件转发
```

依赖规则：

- 平台层 `tpa.command` 依赖 `api`/`config`/`data.model` 与 core 的 `CommandArgs`/`ChatClickCommands`；装配与初始化只在平台层（`TpaModInitializer` + `TpaServices`），core 不做装配。
- core 内 `request`/`home`/`landmark`/`teleport` 可依赖 `data`、`config`、`util`，不得依赖 `chat`、`command`（含 `CommandArgs` 之外的命令实现）、`event`、`adapter`、`TpaServices` 或任何 MC/Fabric 类；消息只传 `tpamod.*` 翻译键。
- `data`、`config`、`util` 为底层，不向上依赖业务层。
- `chat` 负责消息组件、请求消息前缀与点击事件，不处理请求/传送；`landmark`、`home` 只做各自业务并通过 `TeleportService` 传送；`teleport` 统一完成传送，倒计时提示由 `TeleportCountdownService` 发送，传送结果通过 `TeleportCallback` 返回，由命令/业务层显示成功或失败原因。
- `event` 只把事件转发到 `TpaServices` 或 `BackService`，不放业务判断。
- 根包只负责平台装配和初始化：`TpaModInitializer` 创建并注入服务，不保留全局单例；core 不做装配。
- `tpa.home` 与 `tpa.adapter` 是相对最初建议清单新增的两个包：`home` 承载实际存在的家功能（与 `landmark` 平级）；`adapter` 是 Minecraft API 的平台适配边界，只做 `ServerPlayer` → `PlayerView` 转换，不承担版本分支、不放业务。

## 2. 生命周期与行为要点

- 启动：`TpaModInitializer` 创建配置目录、初始化 `TpaServices`（加载配置、加载语言、创建各 Store/Service、初始化请求消息前缀）。`SERVER_STARTED` 时解析 `<world>/tpamod/` 数据路径，迁移旧 `config/tpamod/` 中的家、地标、死亡点、传送前位置与请求偏好数据，重定位各 Store，并创建 `TeleportServiceImpl`。
- 每 tick：`END_SERVER_TICK` 转发到 `RequestExpiry` 与 `TeleportCountdownService`；请求过期扫描每 20 tick 一次，倒计时每 tick 递减并在聊天栏逐秒提示，到期执行传送回调。
- 停止：`SERVER_STOPPING` 批量提交家、地标、死亡点、传送前位置、请求偏好与配置的最终快照，等待异步写线程结束并检查是否仍有未保存数据，最后清理倒计时和请求缓存。
- 请求状态不单独存字段：`TpaRequest` 保存请求人、目标、时间戳、是否 `/tpahere` 与请求 ID，状态由“存在 / 锁定 / 被移除”表达。`/tpaccept` 调用 `RequestService.claimRequest` 原子移除请求并锁定，之后不能再拒绝、替换或过期；倒计时结束传送失败也不会恢复请求；只有接受前的请求会因拒绝、替换或过期移除，接受后不存在关联倒计时被取消的路径。
- 倒计时结束后 `TeleportServiceImpl` 按玩家 UUID 重新获取在线玩家，TPA 类传送还会按锚点玩家 UUID 重新读取其最新世界与位置；玩家离线或仍死亡时返回失败并释放 `ALREADY_TELEPORTING` 锁定。`TeleportOptions` 传递冷却归属 UUID 与实时锚点 UUID；玩家间传送冷却在开始时预占、失败或取消时释放，成功时在归属玩家上写入冷却。
- `/set`、`/del`、`/list` 三个根命令只由 `GroupCommand` 注册一次；`home`、`landmark` 等子命令由各命令类提供构建方法，`CommandRegistry` 统一装配。
- 配置重载 `/xytpa set reload` 先重载配置文件，更新请求消息前缀，再重载家与地标数据；部分失败时返回失败的数据及原因。`/xytpa set save` 批量异步保存五个数据 Store，等待写入队列结束并检查未保存标记，不再逐个同步阻塞。
- 数据变更在写入成功后才发送成功提示；失败时提示保存失败并保留脏标记，服务器每 200 tick 自动重试。服务层通过 `Consumer<Runnable>` 把保存回调调度回主线程。
- 旧数据迁移按文件写独立 marker（`.legacy-data-migrated-<file>`），配置加载失败时跳过迁移并保留旧路径回退。

## 3. 类迁移/重命名映射

| 原包/类 | 新包/类 | 说明 |
| --- | --- | --- |
| `xy_tpa.Xy_tpa` | `tpa.TpaModInitializer` + `tpa.TpaServices` | 拆为入口与服务装配 |
| `api.IServerPlayer` | `tpa.api.PlayerView` | 接口重命名，方法名不变 |
| `api.ITeleportService` | `tpa.api.TeleportService` + `TeleportCallback` + `TeleportMode` + `TeleportOptions` + `TeleportResult` + `TeleportFailure` | 1.0.3 起改为异步回调，返回结果/失败原因，并包含冷却归属与实时锚点上下文 |
| `adapter.ServerPlayerAdapter` | `tpa.adapter.ServerPlayerAdapter` | 平台适配 |
| `adapter.TeleportServiceImpl` | `tpa.teleport.TeleportServiceImpl` + `TeleportValidator` + `TeleportPolicy` + `SafeLocationFinder` + `TeleportCountdownService` | 校验、策略、安全落点与倒计时拆分 |
| `commands.TPACommand` | `tpa.command.TpaCommand` | 请求消息构建移至 `chat.RequestMessageBuilder`；新增请求控制子命令 |
| `commands.HomeCommand` | `tpa.command.HomeCommand` | 提供 `/set home` 等子命令构建入口 |
| `commands.LandmarkCommand` | `tpa.command.LandmarkCommand` | 提供 `/set landmark` 等子命令构建入口 |
| `commands.BackCommand` | `tpa.command.BackCommand` | 逻辑按返回点规则更新 |
| `commands.GroupCommand` | `tpa.command.GroupCommand` | 根命令只注册一次；新增 `CommandRegistry`（平台）；`CommandArgs` 与 `ChatClickCommands` 归 core 的 `com.xiaoyu.xytpa.core.command` |
| `config.HomeConfig` | `tpa.config.TpaConfig` + `tpa.config.ConfigLoader` | 配置读写拆分 |
| `data.DeathPoint` | `tpa.data.model.DeathPoint` | 字段不变 |
| `data.HomeData` | `tpa.data.model.Home` | 字段不变 |
| `data.LandmarkData` | `tpa.data.model.Landmark` | 字段不变 |
| `data.Position` | `tpa.data.model.BackPoint` | 字段不变 |
| `data.TeleportRequest` | `tpa.data.model.TpaRequest` + `tpa.data.RequestStore` | 无状态字段 |
| `manager.BackManager` | `tpa.teleport.BackServiceImpl` + `tpa.api.BackService` + `DeathPointStore` / `BackPointStore` | 业务与存储拆分 |
| `manager.HomeManager` | `tpa.home.HomeServiceImpl` + `tpa.api.HomeService` + `HomeStore` | 业务与存储拆分 |
| `manager.LandmarkManager` | `tpa.landmark.LandmarkServiceImpl` + `tpa.api.LandmarkService` + `LandmarkStore` | 业务与存储拆分 |
| `manager.TeleportManager` | `tpa.request.RequestServiceImpl` + `tpa.api.RequestService` + `RequestExpiry` | 请求业务与过期清理 |
| `storage.AsyncSaver` | `tpa.data.storage.AsyncSaver` | 逻辑不变 |
| `storage.SafeJson` | `tpa.data.storage.JsonStorage` | 逻辑不变 |
| `util.Msg` | `tpa.chat.Messages`、`ChatComponents`、`ChatButtons`、`ChatClickCommands`、`Translations`、`RequestMessageBuilder` | 聊天表现拆分 |
| `util.Names` | `tpa.util.NameValidator` | 名称校验逻辑不变 |
| — | `tpa.event.PlayerDeathListener`、`ServerLifecycleListener` | 从入口拆出的事件转发 |
| — | `tpa.api.RequestCreationResult`、`RequestPreferenceService`、`ReloadResult`、`SaveCallback`；`tpa.data.RequestPreferenceStore`、`PlayerRequestPreferences`、`SaveTracker` | 1.0.3 请求上限/冷却结果与接收开关、忽略列表，以及数据重载明确结果与保存回调/重试 |

## 4. 外部契约

- `fabric.mod.json`：mod id `xy_tpa`、版本字符串（`${version}`，26.2 为 `1.0.4+26.2-fabric`，26.3 为 `1.0.4+26.3-fabric`，26.4 为 `1.0.4+26.4-fabric`）、名称/描述/许可证、依赖 `fabricloader >=0.20.1`、`minecraft ~26.2/~26.3/~26.4`、`java >=25`、`fabric-api >=0.161.0+26.2` / `>=0.166.2+26.3` / `>=0.169.2+26.4`、`environment "*"`、`assets/xy_tpa/` 资源路径、`entrypoint` 为 `tpa.TpaModInitializer`。
- 命令：唯一根命令 `/xytpa`，子命令 `tpa`、`tpahere`、`tpaccept`、`tpreject`、`on`、`off`、`ignore`、`unignore`、`ignorelist`、`help`、`home`、`set home`、`del home`、`list homes`、`landmark`、`list landmarks`、`set landmark`、`del landmark`、`back`、`backdeath`、`deathback`、`clearback`、`set reload`、`set save`、`config`；地标管理与 reload/save/config 均为 `PermissionLevel.OWNERS`（等级 4）。
- 配置：路径 `config/tpamod/tpa_config.json`，共 19 个字段；保留 `maxHomesPerPlayer`、`allowCrossWorld`、`maxLandmarks`、`homesDataPath`、`landmarksDataPath` 五个旧字段名，新增 `requestTimeoutSeconds`、`maxPendingRequestsPerRequester`、`maxPendingRequestsPerTarget`、`requestCooldownSeconds`、`teleportWarmupSeconds`、`teleportCooldownSeconds`、`blockTeleportInCombat`、`tpaEnabled`、`homeEnabled`、`landmarkEnabled`、`backEnabled`、`backdeathEnabled`、`disabledDimensions`、`chatPrefix`；旧配置缺字段时用默认值，显式值原样保留。1.0.3 起 `teleportCooldownSeconds` 默认 5 秒，只作用于 `/xytpa tpa` 与 `/xytpa tpahere` 成功后的发起者（`/xytpa tpahere` 为邀请者），不自动改写旧值。
- 数据：`<world>/tpamod/` 下的 `homes.json`、`landmarks.json`、`death_points.json`、`pre_teleports.json`、`request_preferences.json`；既有 JSON 字段名保持不变；临时文件使用唯一文件名并以 `.tmp` 结尾，坏文件使用 `.corrupt` 后缀。
- 语言资源：`/assets/xy_tpa/lang/en_us.json`、`zh_cn.json`（1.0.3 各 128 个键），键前缀 `tpamod.*`；1.0.3 新增倒计时、冷却剩余秒数、传送失败原因、请求设置、帮助分组、重载部分失败与原因等键，并更新 `/back`、地标权限与冷却提示。
- 其他：`xy_tpa` 日志名、产物名 `xy_tpa-1.0.4+26.2-fabric.jar` / `xy_tpa-1.0.4+26.3-fabric.jar` / `xy_tpa-1.0.4+26.4-fabric.jar`；构建使用 Loom 1.19.7、Java 25、Gradle wrapper 9.9.2（官方分发包地址）。

## 5. 版本差异

- Java 源码：共享纯 Java 源码由 `:core` 提供；三个 Fabric 模块仅保留平台层，平台层源码彼此一致，无版本分支、无 `VersionAdapter`。
- 资源：`fabric.mod.json` 的 `"minecraft"` 约束（`~26.2` / `~26.3`）与 `fabric-api` 最低版本不同。
- 构建：`Fabric/XyTpa26.2/build.gradle` 使用 MC 26.2 / Fabric API 0.161.0+26.2 / 版本 1.0.4+26.2-fabric；`Fabric/XyTpa26.3/build.gradle` 使用 MC 26.3 / Fabric API 0.166.2+26.3 / 版本 1.0.4+26.3-fabric；`Fabric/XyTpa26.4/build.gradle` 使用 MC 26.4 / Fabric API 0.169.2+26.4 / 版本 1.0.4+26.4-fabric。其余依赖、loom 1.19.7、Java 25 设置一致。
- 行为差异：1.0.3 相比 1.0.2 新增按发起人/目标的请求上限、可配置请求有效时间与发送冷却、请求接收开关与忽略列表；接受请求时立即消耗并锁定，之后不能拒绝、替换或过期，传送失败也不恢复；所有传送统一为异步流程，支持功能开关、目标维度黑名单、全局跨维度设置、战斗拦截、安全落点、聊天栏逐秒倒计时与玩家间传送冷却；倒计时不因移动/受伤/死亡/离线中途取消，结束时按 UUID 重取玩家、TPA 类重取对方最新位置；玩家间传送冷却默认 5 秒，仅作用于 `/xytpa tpa` 与 `/xytpa tpahere`，记在发起请求者身上（`/xytpa tpahere` 为邀请者）；地标创建/删除与 `/xytpa set reload`、`/xytpa set save` 需要 OP 等级 4；`/xytpa back` 成功后清除返回点，死亡清除快照，`/xytpa backdeath` 默认关闭；家/地标列表点击直接传送，帮助页分为普通玩家与 OP4 两组，帮助项点击填入命令；请求消息前缀为浅蓝到紫色渐变且仅用于请求通知，其他消息不带前缀；保存成功提示延后到实际写入成功，失败每 200 tick 自动重试，`/xytpa set save` 与关服批量提交，`/xytpa set reload` 报告部分失败的数据与原因；默认家上限由 5 调整为 3。
- 如未来出现 26.2/26.3 API 差异，差异只允许进入平台层（`tpa.adapter` 或留在 Fabric 模块的平台实现），不得进入 `core`。

## 6. 一致性检查

- 三个 Fabric 模块平台层目录一致；`core` 独立编译并通过单元测试；各模块 `build` 编译通过；项目具备 core 单元测试（平台层仍以编译+构建验证为主）。
- 三个 Fabric 模块 `fabric.mod.json` 仅 `minecraft` 与 `fabric-api` 约束不同；`build.gradle` 仅 MC/Fabric API 版本与 artifact 版本锚点不同。
- 各模块分别为 `:Fabric:XyTpa26.2:build`、`:Fabric:XyTpa26.3:build`、`:Fabric:XyTpa26.4:build` 编译通过（Gradle 使用 JDK 25）。
- 1.0.4 为本次发布版本，Fabric 三个模块版本号为 1.0.4+26.2-fabric / 1.0.4+26.3-fabric / 1.0.4+26.4-fabric，NeoForge 模块为 1.0.4+1.21.1-neoforge；相对 1.0.3，Fabric 端补齐了 NeoForge 已实现的命令面、原子重载、世界切换数据安全与保存回报修复，版本号加入平台后缀。
- 1.0.4 完成 Fabric 26.2/26.3/26.4 与 NeoForge 1.21.1 的编译与构建验证；core 已具备单元测试（平台层以编译+构建验证为主）。
