# XY TPA — NeoForge 1.21.1

聊天栏传送模组：TPA、家、地标、返回与死亡点。

- 版本：`1.0.5+1.21.1-neoforge`
- 产物：`build/libs/xy_tpa-1.0.5+1.21.1-neoforge.jar`
- 依赖：Minecraft 1.21.1、NeoForge 21.1.249+、Java 21
- 入口：`tpa.XyTpa`

## 功能

- 传送请求：`/xytpa tpa <玩家>`、`/xytpa tpahere <玩家>`，聊天栏可点击接受/拒绝；`/xytpa ignore` / `unignore` / `ignorelist` 管理忽略列表。
- 家：`/xytpa home`、`set home`、`del home`、`list homes`（默认每人 3 个）。
- 地标：`/xytpa landmark`、`set landmark`、`del landmark`、`list landmarks`（默认全服 10 个，创建/删除需 OP4）。
- 返回点：`/xytpa back`、`/xytpa backdeath`（别名 `deathback`）、`/xytpa clearback`；死亡点返回默认关闭。
- 传送规则：可配置倒计时（默认 3 秒）、冷却、战斗拦截、禁用维度与安全落点搜索；死亡、退出或重生会取消待执行的传送。
- 游戏内配置：OP4 可用 `/xytpa config <配置项> <值>`（立即生效，失败回滚）、`/xytpa set reload`、`/xytpa set save`。
- 聊天栏与本地化：帮助与列表可点击，保留名称 Tab 补全；内置英文与简体中文，跟随客户端语言。
- 按存档保存：玩家数据存于 `<存档>/tpamod/*.json`。

AI 协助说明：本模组在 DeepSeek（AI）的帮助下完成，代码、文档与文案均由 AI 协助起草，并由作者审查与测试。

开源协议：MIT License（见仓库根目录 [LICENSE](../../LICENSE)）；源码：https://github.com/XiaoYu9430-Xy/XyTpa

## 构建

```bash
./gradlew build -Dorg.gradle.java.home=/path/to/jdk-21
```

功能与命令见根 [README.md](../../README.md)。
