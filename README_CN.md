# ZombiesAA

[English](README.md) | 简体中文

> 灵感来自 Hypixel 已下线的 **Zombies** 小游戏（*Alien Arcadium*）。本项目是独立的、非官方的 Paper/Purpur 复刻，与 Hypixel 无关，也不复制其代码或资源。

用原版物品、音效和粒子，把 Hypixel 的 **Zombies: Alien Arcadium** 做成可在 Paper/Purpur 上运行的插件玩法：世界、回合、怪物、武器、Perk、商店、Power-Up 与组队。**不需要资源包或客户端 Mod**。

---

## 支持版本

| 项目 | 值 |
|---|---|
| 服务端 | Paper / Purpur **26.1.1 ～ 26.4.1** |
| 运行 Java | Java 25 |
| 插件字节码 | Java 25（major 69） |
| `api-version` | `26.1` |

最低支持版本为 **26.1.1**；更旧的服务器会以 `Unsupported API version` 拒绝加载。26.1.x 服务器无法读取 26.2+ 保存的世界，请使用目标服务器能读的世界数据。

---

## 安装

1. 从 [Releases](https://github.com/TieGao/ZombiesAA/releases) 下载 `ZombiesAA-0.1.0.jar`。
2. 放入服务端 `plugins/` 目录并重启。
3. 首次启动会生成 `plugins/ZombiesAA/config.yml`。
4. 自行准备世界（仓库不含地图数据）：`level-name=ArcadeLobby` 作为大厅主世界，并提供 `ZombiesAA` 世界及对应地图点位，详见 [地图与配置](#地图与配置)。
5. *（可选）* 把 jar 内的 `datapacks/zombiesaa_weapon_damage` 解压到主世界的 `datapacks/` 目录（例如 `ArcadeLobby/datapacks/`）。它注册自定义伤害类型 `zombiesaa:weapon`（无视原版受伤冷却）；未安装时武器命中会安全回退。

---

## 主要玩法

- **完整 Alien Arcadium 流程**：大厅排队与组队、COUNTDOWN → RUNNING → GAME OVER、`aa` 的 105 回合、方块恢复、玩家快照与重连。
- **怪物**：31 种——普通僵尸、Alien、Eye Hunter、远程/蓄力/爆炸型特殊怪、Iron Golem、Giant、立方体怪与 R102–105 终局——均有逐回合生命、速度、护甲、武器与特殊规则。
- **武器**：10 个家族 / 27 种形态（近战、枪械、Flamethrower、Gold Digger、Puncher、Zapper、Rainbow Rifle、Double Barrel Shotgun），含升级、暴击、统一换弹/弹药规则与 Ultimate Machine。
- **成长与经济**：金币掉落、7 阶护甲、6 种 Bumper Cars Perk（含 Ultimate Perk）、Lucky Chest、Power-Up、Team Machine、Ammo Refill、Armour Shop 及其全息字。
- **对局设置**：准备阶段的 Official / Enhanced 玩法预设与 EZ / Normal / RIP 难度选择（遵循队长与人数规则）。
- **双语**：根据玩家客户端语言自动使用英文或简体中文。
- **对局便利**：`/rejoin`、`/forcejoin`、`/skipround`、`/party`、物品栏保护、练习靶、指南书、倒地救援悬浮字，以及管理员 `/zombies debug ...` 工具集。

---

[AA 怪物伤害表与验证方法](AA_DAMAGE.md)

## 命令与权限

| 命令 | 说明 | 权限 |
|---|---|---|
| `/zombies <worlds\|tp\|spawn\|start\|stop\|status\|reload\|gui\|forcejoin\|skip\|debug ...>` | 多世界、地图与对局管理 | `zombies.admin` |
| `/forcestart`（`/fs`） | 跳过倒计时，立即开始当前对局 | `zombies.admin` |
| `/rejoin` | 掉线后重新加入进行中的对局 | `zombies.play` |
| `/forcejoin [player]` | 对局中途加入 / 退出后重新加入 | `zombies.play` |
| `/skipround [round]` | 跳过当前回合或跳到指定回合 | `zombies.play` |
| `/party <invite\|accept\|leave\|kick\|list\|disband\|join <map>>`（`/p`） | 队伍管理 | `zombies.play` |
| `/zgui [player]`（`/zg`、`/zmenu`） | 管理员快捷物品 / Perk / 武器菜单 | `zombies.admin` |
| `/hidetutorials` | 开关准备阶段的指南书 | `zombies.play` |
| `/zombiesmark <add\|block\|list\|remove\|tp\|clear\|reload>`（`/zm`、`/zmark`） | 制图时标记地图点位 | `zombies.admin` |

权限：`zombies.admin`（默认：op）、`zombies.play`（默认：true）。

---

## 地图与配置

仓库**不包含任何地图数据**。jar 内置的 `maps/aa.yml` 是按某份 Alien Arcadium 抓包校准的——门、窗、机器、出生点和回合刷怪坐标都绑定该地图。换用其它地图时需要重新校准这些点位（或贡献新的地图定义）。

- 主世界：`level-name=ArcadeLobby`。
- 游戏世界由插件加载**已有世界**；见 `plugins/ZombiesAA/config.yml` 的 `worlds` 段。不需要加载的世界设为 `enabled: false`。
- 插件只加载已有世界，不会自动生成替代地图。

---

## 构建

需要 **JDK 25**、Maven 3.9.x 与 Paper API `26.2.build.135-stable`：

```bash
mvn -DskipTests package     # 生成 target/ZombiesAA-0.1.0.jar
```

源码级检查位于 `src/test/java`，不会被打进 release jar。

---

## 协议

本项目采用 **MIT** 协议，详见 [LICENSE](LICENSE)。
