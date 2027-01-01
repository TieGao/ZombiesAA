# ZombiesAA

[English](README.md) | 简体中文

> 本插件亦在还原 Hypixel 上的 **Zombies** 小游戏，为非官方高版本复刻，纯属娱乐。

用原版物品、音效和粒子，把 Hypixel 的 **Zombies: Alien Arcadium** 做成可在 Paper/Purpur 上运行的插件玩法：世界、回合、怪物、武器、Perk、商店与 Power-Up。共享大厅、组队、玩家会话租约与大厅快照由 **ArcadeCore** 提供；ZombiesAA 负责匹配与对局运行时。**不需要资源包或客户端 Mod**。

---

## 支持版本

| 项目 | 值 |
|---|---|
| 服务端 | Paper / Purpur **26.1.1 ～ 26.4.1** |
| 运行 Java | Java 25 |
| 插件字节码 | Java 25（major 69） |
| `api-version` | `26.1` |
| 必需依赖 | **ArcadeCore 1.0.0+**（`depend: [ArcadeCore]`） |

最低支持版本为 **26.1.1**；更旧的服务器会以 `Unsupported API version` 拒绝加载。26.1.x 服务器无法读取 26.2+ 保存的世界，请使用目标服务器能读的世界数据。

---

## 安装

1. 先在 `plugins/` 安装 **ArcadeCore 1.0.0+**。共享大厅世界、大厅保护/效果/HUD/物品、`/party` 与 `/pc`、全局进服/退服路由、玩家租约与大厅快照均由 ArcadeCore 负责。
2. 从 [Releases](https://github.com/TieGao/ZombiesAA/releases) 下载 `ZombiesAA-1.0.0.jar`（可选 `ZombiesAACompanion-1.0.0.jar`），放入 `plugins/` 并重启。
3. 首次启动会生成 `plugins/ZombiesAA/config.yml`；共享大厅出生点请在 `plugins/ArcadeCore/config.yml` 配置。
4. 自行准备竞技场世界（仓库不含地图数据）：ZombiesAA 只从 `worlds` 段加载 `ZombiesAA` 等竞技场世界。旧的 `worlds.lobby` / `main: true` 条目会被忽略（日志会提示），因为所有大厅世界都归 ArcadeCore 所有。详见 [地图与配置](#地图与配置)。

无需额外安装数据包或资源包：插件在每次武器/技能命中前清除原版受伤无敌窗口，同 tick 电击枪连弹与连发命中均可全额落地。

---

## 主要玩法

- **完整 Alien Arcadium 流程**：ArcadeCore 共享组队与大厅流程、COUNTDOWN → RUNNING → GAME OVER、`aa` 的 105 回合、方块恢复、Core 大厅快照与局内 `/rejoin` 装备恢复。
- **怪物**：31 种——普通僵尸、Alien、Eye Hunter、远程/蓄力/爆炸型特殊怪、Iron Golem、Giant、立方体怪与 R102–105 终局——均有逐回合生命、速度、护甲、武器与特殊规则。
- **武器**：AA 10 个家族 / 27 种形态，另有三图专属家族（Sniper、Rocket Launcher、Elder Gun、Zombie Soaker、Blow Dart、Nail Gun、Rail Gun、Black Hole Gun、Bowler/Baller），含升级、暴击、统一换弹/弹药规则与 Ultimate Machine。
- **成长与经济**：金币掉落、7 阶护甲、6 种 Bumper Cars Perk（含 Ultimate Perk）、Lucky Chest、Power-Up、Team Machine、Ammo Refill、Armour Shop 及其全息字。
- **对局设置**：准备阶段的 Official / Enhanced 玩法预设、按地图限定的 Enhanced 选项（如仅 Prison 的两个独立黑洞枪 remake-only 开关：命中金币、直线弹道）与 EZ / Normal / RIP 难度选择（遵循队长与人数规则）。
- **双语**：根据玩家客户端语言自动使用英文或简体中文。
- **对局便利**：`/rejoin`、`/forcejoin`、`/skipround`、物品栏保护、练习靶、指南书、倒地救援悬浮字，以及管理员 `/zombies debug ...` 工具集。组队命令由 ArcadeCore 提供（`/party join zombies [地图]`）。

---

[AA 怪物伤害表与验证方法](AA_DAMAGE.md)

## 命令与权限

| 命令 | 说明 | 权限 |
|---|---|---|
| `/zombies <worlds\|tp\|spawn\|start\|stop\|status\|reload\|gui\|forcejoin\|leave\|skip\|debug ...>` | 多世界、地图与对局管理（`leave [player]` 返回大厅） | `zombies.admin` |
| `/forcestart`（`/fs`） | 跳过倒计时，立即开始当前对局 | `zombies.admin` |
| `/rejoin` | 掉线后重新加入进行中的对局 | `zombies.play` |
| `/forcejoin [player]` | 加入对局 / 退出后重新加入：准备阶段顶掉 1 个 AI；开局后无视人数上限直接进且不顶 AI | `zombies.play` |
| `/zleave` | 离开当前对局返回大厅；对局内没有任何真人时自动清掉全部 AI 陪玩 | `zombies.play` |
| `/skipround [round]` | 跳过当前回合或跳到指定回合 | `zombies.play` |
| `/zgui [player]`（`/zg`、`/zmenu`） | 管理员快捷物品 / Perk / 武器菜单 | `zombies.admin` |
| `/hidetutorials` | 开关准备阶段的指南书 | `zombies.play` |
| `/zombiesmark <add\|block\|list\|remove\|tp\|clear\|reload>`（`/zm`、`/zmark`） | 制图时标记地图点位 | `zombies.admin` |

权限：`zombies.admin`（默认：op）、`zombies.play`（默认：true）。

`/party`（别名 `/p`）与 `/pc` 由 **ArcadeCore** 提供。玩家通过 `/party join zombies [地图]`、大厅选择器/NPC 或管理员 `/zombies start <地图> [玩家…]` 进入 Zombies。队长带整队，单人则单人开始。`requestJoin` 在原子获取 ArcadeCore 租约前校验：全员 `zombies.play` 权限、队长身份、地图/世界就绪、单局状态与人数上限。

---

## 地图与配置

仓库**不包含任何地图数据**。jar 内置的 `maps/aa.yml` 是按某份 Alien Arcadium 抓包校准的——门、窗、机器、出生点和回合刷怪坐标都绑定该地图。换用其它地图时需要重新校准这些点位（或贡献新的地图定义）。

- **地图资产单独归档**：四张竞技场地图快照（`aa` / `prison` / `deadend` / `badblood`，对应文件 `外星游乐园.zip`、`Zombies Prison2-1797518433266.zip`、`ZombiesDeadEndWorld.zip`、`Zombies Bad Blood 1.2.zip`）不随本仓库分发，统一存放在私有仓库 [TieGao/ArcadeCore-Maps](https://github.com/TieGao/ArcadeCore-Maps)（仅用于本地开发与兼容性验证）。所有 Hypixel 地图资产的知识产权归 Hypixel 及其权利人所有；Dead End 模板世界来自 Lama06 Zombies-Plugin 的 release world，并非 Hypixel 官方抓包。本项目与 ArcadeCore 的 MIT 许可证均不适用于上述地图资产。
- 共享大厅世界、出生点、保护、HUD/物品与大厅快照：归 **ArcadeCore** 所有（`plugins/ArcadeCore/config.yml`）。ZombiesAA 不再加载/修改大厅世界，也不再给大厅效果或大厅快捷物品。
- 竞技场世界由 ZombiesAA 加载**已有世界**；见 `plugins/ZombiesAA/config.yml` 的 `worlds` 段（默认只包含 `aa`、`prison`、`deadend`、`badblood`）。不需要加载的世界设为 `enabled: false`。旧的 `lobby` / `main` 条目会被跳过并记录日志。
- 插件只加载已有竞技场世界，不会自动生成替代地图。

---

## 构建

需要 **JDK 25**、Maven 3.9.x、Paper API `26.2.build.135-stable`，以及位于 `../ArcadeCore/dist/ArcadeCore-1.0.0.jar` 的 ArcadeCore API jar（编译期 `system` 依赖，不会被打进 ZombiesAA jar）：

```bash
mvn -DskipTests package     # 生成 target/ZombiesAA-1.0.0.jar
```

## 不再添加 selftest（长期约定）

所有 selftest 已彻底移除（`src/test/`、`/zombies selftest` 以及离线自测脚本）。
**以后不再新增任何 selftest、离线自测套件或仅供自测的代码。**
验证一律通过真实 Paper 服务器实测与人工复核完成。

---

## 协议

本项目采用 **MIT** 协议，详见 [LICENSE](LICENSE)。

---

## AI 陪玩扩展

可选的服务器 AI 陪玩插件位于独立仓库：[TieGao/ZombiesAACompanion](https://github.com/TieGao/ZombiesAACompanion)。
它通过本插件的 `io.github.zombiesaa.api` 扩展点加入最多 3 个服务器陪玩（LOW / MID / HIGH / EXTREME 四档、17 项能力独立开关、逐玩家商店悬浮字等）。
