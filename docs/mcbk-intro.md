[h1=介绍]

XyTpa 是一个聊天栏传送模组：TPA 请求、家、全服地标、返回与死亡点。纯服务端逻辑，客户端可选安装。当前版本 1.0.5，支持 Fabric 26.2 / 26.3 / 26.4 与 NeoForge 1.21.1。

[h2=功能]

* 传送请求：/xytpa tpa <玩家>、/xytpa tpahere <玩家>，请求以聊天栏可点击的接受/拒绝按钮送达；/xytpa tpaccept [ID]、/xytpa tpreject [ID] 可带或不带 ID。忽略玩家：/xytpa ignore <玩家>、/xytpa unignore <玩家>、/xytpa ignorelist。
* 家：/xytpa home [名称]、/xytpa set home [名称]、/xytpa del home <名称>、/xytpa list homes；默认每人 3 个家。
* 地标：/xytpa landmark [名称]、/xytpa set landmark <名称>、/xytpa del landmark <名称>、/xytpa list landmarks；默认全服 10 个，创建/删除需要 OP 等级 4。
* 返回点：/xytpa back、/xytpa backdeath（别名 /xytpa deathback）、/xytpa clearback；死亡点返回默认关闭。
* 传送规则：可配置倒计时（默认 3 秒）、冷却、战斗拦截、禁用维度与安全落点搜索；死亡、退出或重生会取消待执行的传送。
* 游戏内配置：OP4 可用 /xytpa config help 与 /xytpa config <配置项> <值>（立即生效，失败回滚），以及 /xytpa set reload、/xytpa set save。
* 聊天栏与本地化：/xytpa、家列表与地标列表可点击；保留玩家、家、地标名称 Tab 补全；内置英文与简体中文，跟随客户端语言。
* 数据按存档保存：玩家数据保存在存档目录的 tpamod/*.json。

[h2=常用命令]

* 传送：/xytpa tpa <玩家>、/xytpa tpahere <玩家>、/xytpa tpaccept [ID]、/xytpa tpreject [ID]
* 忽略：/xytpa ignore <玩家>、/xytpa unignore <玩家>、/xytpa ignorelist
* 家：/xytpa home [名称]、/xytpa set home [名称]、/xytpa del home <名称>、/xytpa list homes
* 地标：/xytpa landmark [名称]、/xytpa set landmark <名称>、/xytpa del landmark <名称>、/xytpa list landmarks（创建/删除需要 OP4）
* 返回：/xytpa back、/xytpa backdeath（别名 /xytpa deathback）、/xytpa clearback
* 管理：/xytpa set reload、/xytpa set save、/xytpa config <配置项> <值>、/xytpa config help（OP4）

[h2=配置与数据]

* 配置：config/tpamod/tpa_config.json；OP4 可用 /xytpa config <配置项> <值> 修改并自动重载，失败时不修改。
* 数据：存档目录下 tpamod/*.json，按存档保存。
* 默认：每人 3 个家、全服 10 个地标、倒计时 3 秒、请求 60 秒有效；死亡点返回默认关闭。

[h2=安装]

* Fabric：放入对应版本的模组与 Fabric API，需要 Fabric Loader 0.20.1+ 与 Java 25。
* NeoForge：放入 1.21.1 对应模组，需要 NeoForge 21.1.249+ 与 Java 21。

[h2=AI 协助说明]

本模组在 DeepSeek（AI）的帮助下完成，代码、文档与文案均由 AI 协助起草，并由作者审查与测试。

[h2=开源协议]

本模组以 MIT 协议开源，源码：https://github.com/XiaoYu9430-Xy/XyTpa

作者：xiaoyu9430
