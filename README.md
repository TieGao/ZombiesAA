# ZombiesAA

Paper 26.2 的 Hypixel Zombies（Alien Arcadium）复刻插件。当前版本是 **0.1.0-SNAPSHOT**，处于早期可玩阶段，不是完整复刻。

## 当前内容

- 多世界、`/zombies` 管理与 `/party` 组队
- 一局 AA 的最小闭环：倒计时 → RUNNING → R1–R3 占位刷怪 → 清场 / 倒地 / 清理恢复
- Knife（铁剑）
- 三把基础枪，使用原版物品＋原版音效/粒子，无资源包：
  - Pistol：木锄，6 伤害，10/300 发，0.5 s 射速，1.5 s 换弹，命中 +10 G
  - Rifle：石锄，6 伤害，32/288 发，0.2 s 射速，1.5 s 换弹，命中 +7 G
  - Shotgun：铁锄，4.5×10 弹丸的锥形 AOE（18° 半角、24 格，10 弹丸分配给锥内僵尸；3 格内贴脸放宽角度），5/65 发，1.4 s 射速，1.5 s 换弹，每弹丸命中 +8 G
- 右键每次点击一枪（当前未实现长按连发）；左键随时换弹；每把枪独立的弹匣/备弹/shoot cd/换弹计时；仅弹匣打到 0 发时自动换弹；无后坐力/抬头/减速
- 大厅（ArcadeLobby 主世界，非对局玩家）：永久饱和、速度 I、永久无敌、允许飞行（allowFlight，双击空格）；离开大厅/开局自动移除
- 命中即给金币（不再额外给击杀奖励）；暴击、护甲、金弹、商店/补弹、升级、Lucky Chest 尚未实现
- 临时测试配发：开局直接给 Knife + Pistol + Rifle + Shotgun（槽位 0–3）；正式 AA 需通过武器店购买，尚未实现
- 地图 `maps/aa.yml` 的出生点、门、窗、刷怪点是临时夹具，不是官方 AA 点位

数值来源与冲突、验收状态见上级工作区文档（`../docs/M3基础三枪实现.md`、`../HANDOFF.md`、`../README.md`）；这些文件目前不在本仓库内。

仓库：本地 `plugin/.git`（`main`），远程 `origin` = <https://github.com/TieGao/ZombiesAA>（私有）。目前远程只含插件源码、测试、pom 与本 README，不含工作区 docs/scripts/verify。

## 构建

要求：

- JDK 25（`maven.compiler.release=25`）
- Maven 3.9.x
- Paper API `26.2.build.135-stable`（pom 已声明 PaperMC 仓库）

```powershell
mvn -DskipTests compile
# 或使用工作区脚本（含离线 Maven 与打包/部署）：
pwsh -NoProfile -File ..\scripts\build-plugin.ps1
```

离线环境首次构建前需已有 Maven 本地仓库缓存。

## 自测

统一 runner（编译 `plugin/src/test/java` 全部源码后按套件运行；旧的 `test-*.ps1` 都是它的兼容包装）：

```powershell
pwsh -NoProfile -File ..\scripts\test.ps1                 # 全部纯逻辑套件
pwsh -NoProfile -File ..\scripts\test.ps1 -Suite core     # core / weapon / component / round / zombie / map
pwsh -NoProfile -File ..\scripts\test.ps1 -List           # 查看套件与包含的测试类
```

服务端运行时自测：管理员在测试服执行 `/zombies selftest`（需要没有进行中的对局）。其实现位于
`src/test/java/io/github/zombiesaa/selftest/runtime/RuntimeSelfTest.java`；`build-plugin.ps1` 会把该诊断类
编译进 `target/classes`，因此部署包内仍可使用该命令。

## 主要包结构

```
io.github.zombiesaa
├─ command/    /zombies 与快捷菜单命令
├─ components/ 商店/Perk/PowerUp/Lucky Chest/Revive/Team 等组件
├─ dev/        DebugCommands、RuntimeSelfTestBridge（开发/验收专用）
├─ game/       对局状态机、GameSession/GamePlayer、回合与战斗规则
├─ hud/        侧栏/行动栏/Tab/悬浮 HUD
├─ i18n/       中英文本
├─ lobby/      大厅常驻效果
├─ map/        aa.yml 加载、地图定义、窗/门/机器规则
├─ mark/       标记工具
├─ party/      组队
├─ weapon/     武器数值/状态/行为/特效
├─ zombie/     僵尸种类、刷怪与 AI 规则
└─ ZombiesAAPlugin.java / WorldManager.java
```

测试源码与被测域对齐：

```
src/test/java/io/github/zombiesaa
├─ command/ components/ game/ i18n/ map/ party/ weapon/ zombie/
└─ selftest/runtime/RuntimeSelfTest.java   # /zombies selftest 的实现
```

## 说明

- 这是非官方复刻项目，与 Hypixel 无关。
- 参考社区资料与开源复刻插件（如 Lama06/Zombies-Plugin）仅作机制参考；AA 数值来自社区整理，可能与其他 Wiki 口径有冲突。
- 目前没有 `LICENSE` 文件；在添加明确许可证前，默认保留所有权利。
