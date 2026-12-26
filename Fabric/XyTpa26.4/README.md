# XY TPA — Fabric 26.4

聊天栏传送模组：TPA、家、地标、返回与死亡点。

- 版本：`1.0.5+26.4-fabric`
- 产物：`build/libs/xy_tpa-1.0.5+26.4-fabric.jar`
- 依赖：Fabric Loader 0.20.1+，Fabric API ≥ 0.169.2+26.4，Java 25
- 入口：`tpa.TpaModInitializer`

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

开源协议：MIT License（见根目录 [LICENSE](../../LICENSE)）；源码：https://github.com/XiaoYu9430-Xy/XyTpa

## 构建

```bash
./gradlew :Fabric:XyTpa26.4:build -Dorg.gradle.java.home=/path/to/jdk-25
```

功能与命令见根 [README.md](../../README.md)。
