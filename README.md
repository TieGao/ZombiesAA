# ZombiesAA

Paper 26.2 的 Hypixel Zombies（Alien Arcadium，AA）复刻插件。当前版本是 **0.1.0-SNAPSHOT**，仍在持续做玩法与数值校准，不是完整官方复刻，也与 Hypixel 无关。

远程仓库：[TieGao/ZombiesAA](https://github.com/TieGao/ZombiesAA)（public）。本仓库只包含插件源码、测试、`pom.xml` 与本说明；工作区里的 `scripts/`、`docs/`、`verify/` 不随仓库发布。

## 与官方的区别

官方 Zombies 是 Hypixel 服务器上的小游戏；本项目是一个可自行搭服运行的 **Paper 26.2 服务端插件**。玩家用原版客户端进服即可，武器/怪物/UI 全部由服务端用原版物品、音效、粒子和计分板/全息字实现，**不依赖资源包或客户端 Mod**。因此除了“尽量还原官方玩法”之外，还加入了一批官方没有的服务端便利功能；所有未经证实的数值与行为都显式标 `[remake]`。

- **准备阶段 GUI 游戏设置（官方没有）**：`COUNTDOWN` 阶段热键栏正中（第 5 格）发放“游戏设置”物品（比较器），右键打开 45 格菜单，可一键切换 **Official / Enhanced** 预设、单独开关 8 项玩法规则，并在支持的地图上选择 EZ / Normal / RIP；修改对全队立即生效，第 1 回合开始（含 `/forcestart`）自动锁定并移除入口。
- **Official / Enhanced 双预设**：默认 Official（贴近官方：50% 剑格挡后计护甲、电击枪同目标单次弹射、霰弹枪逐弹丸独立射线、双倍金币/木匠每回合各一次、暴击 1.5×、终极 Perk 关闭）；Enhanced 为增强档（100% 格挡且护甲叠加、电击枪重复弹射、霰弹枪锥内自瞄、Power-Up 可重复掉落、暴击 2.0×、终极 Perk 开启）。单项改动后显示“自定义”，每局重新开始都从 Official + Normal 出发。
- **ULTIMATE PERK（官方没有）**：Bumper Cars 售货机第六项，5 阶，需集齐 4/4 钻石套解锁；死亡 / 整队 Full Revive 后保留；费用与伤害加成按当前未退出对局的人数实时缩放（4 人满级总计 95K、单人满级总计 380K，与原版 Extra Health 满级 388.5K 同量级）。它与官方对应的武器升级站（Ultimate Machine，1,500 G/阶）是两个独立系统。
- **官方难度 EZ / Normal / RIP**：与玩法开关正交，所有已知地图（含 AA）都显示并可选。**EZ**（原 Normal）把世界难度设为 Easy，玩家常驻抗性提升 I（20% 减伤）；脱战恢复 III、受伤降为 II；AA 删除原 71-100 回合，把 101-105 移到 71-75，最高只能到 75。**Normal**（原 HARD）是世界难度 Normal 的默认档，脱战恢复 III、受伤降为 I，AA 走完整 105 回合。**RIP** 世界难度 Hard（原版对非玩家怪物伤害 ×1.5，不再叠加额外全局倍率），永久 Buff 与 Normal 相同，并启用僵尸猪人半血激怒、Eye Hunter 走位、Creeper 高伤中心与 Old One 钻石斧等机制。Normal 为默认难度；切换到 Normal/RIP 仍需开局至少 3 人同队且只有队长/host 可切换，选完后掉到不足 3 人保留当前难度并锁定；EZ 不受人数限制。当前仅 AA 有完整玩法表，其余地图的数值表仍待接入。
- **工程化能力（官方没有）**：多世界（ArcadeLobby 主世界 + AA 等额外世界）、`/zombies` 与 `/party` 管理命令、管理员 `/zombies debug ...` 验收命令、`/zombies selftest` 运行时自测、中英双语文本、纯 Java 自测套件。
- **还原边界**：105 回合数据来自社区整理（NamuWiki、zombiesutils 模组数据）与实机调参，不是 Hypixel 官方公布数据；怪物 AI、Boss/特殊机制、终局行为仍在按实机反馈微调。本仓库只含插件源码，**不含地图存档**（需自行下载/准备，见下），也不含 Hypixel 的材质或资源包。

## 地图准备（仓库不含地图）

本仓库**不包含任何地图存档**，请自行从合法来源下载/准备，并放到服务端世界目录下：

| 目录名 | 用途 | 来源要求 |
|---|---|---|
| `ArcadeLobby` | 主世界 / 大厅，`server.properties` 的 `level-name=ArcadeLobby` | 需自行准备；也可换成自己的大厅世界并同步改 `config.yml` |
| `ZombiesAA` | AA 对局世界 | 需自行准备 AA 地图存档 |
| `ZombiesPrison` / `ZombiesDeadEnd` / `ZombiesBadBlood` | 其它基准世界 | 可选；不需要就在 [`config.yml`](./src/main/resources/config.yml) 的 `worlds` 段把对应项设为 `enabled: false` |

- 插件只从服务端目录**加载已有世界**，不会自动生成替代地图；缺少 `level.dat`（或 Paper 迁移后的 `dimensions/minecraft/<世界名>/`）的世界会被跳过并打印警告。
- [`maps/aa.yml`](./src/main/resources/maps/aa.yml) 里的出生点、门、窗、机器与巨人刷新点坐标基于特定 AA 存档。**换用其它地图存档时必须重新校准这些点位**，否则门/窗/机器和刷怪点会错位。
- 本项目不拥有 Hypixel 地图、材质、文本的版权，也不随仓库分发这些内容；请自行判断你所获取地图存档的使用权限。

## 当前内容

- `/zombies`、`/party` 等大厅/对局命令；`maps/aa.yml` 已包含 **105 回合**的刷怪表、地图窗口、门、机器与固定巨人生成点。
- 31 种 `ZombieKind`（含 `earthworm` 召唤物）；每回合 HP、攻击、移速、防具、主手和特殊机制按回合计算。
- 10 个武器家族共 **27 种形态**：Knife、Pistol、Rifle、Shotgun、Flamethrower、Gold Digger、The Puncher、Zombie Zapper、Rainbow Rifle、Double Barrel Shotgun。使用原版物品/音效/粒子，不依赖资源包。
- 暴击由弹丸自身（含散布后的）发射方向判定；命中金币固定 1.5 倍，伤害可由会话设置选择官方 1.5 倍或 Enhanced 2.0 倍；暴击无视护甲是独立开关，两种预设默认都开启。
- 七阶护甲：皮革套 → 金套 → 铁套 → 钻石靴 → 钻石头盔 → 钻石护腿 → **钻石胸甲**（4/4 齐全）。
- **Bumper Cars 增益自动售货机**：速度、冰冻子弹、快速射击、快速复活、额外生命，以及本仓库新增的 **ULTIMATE PERK**。玩家同时最多持有 3 种不同 Perk；第 4 种会打开替换菜单，分阶 Perk 可在原槽位继续升级。
- **Ultimate Machine 仍是武器升级站**（主手武器升一阶，1,500 G/阶），与新的 ULTIMATE PERK 是两个独立系统。
- Lucky Chest、技能（治疗 / 电击棒）、Power-Up、Team Machine、弹药补给、护甲商店等组件均已接入。
- 特殊怪机制：远程齐射、投掷物、爆炸、窗口破坏、分裂、Boss、终局和固定刷新等；数值与行为仍在按实机反馈微调。

## 2026-12-22 ~ 2026-12-23 最新改动

### 战斗平衡

- 玩家默认直伤倍率已**回退为 1.0×**（此前临时加入的 2.0× 基础增伤已移除）。非暴击、无 ULTIMATE PERK 时严格使用 `WeaponType` 面板值；实机公式为：`基础数值 × 暴击伤害倍率(1.5/2.0) × (1 + ULTIMATE PERK 加成)`。金币、暴击判定和护甲规则仍独立计算。
- Knife 的盾式格挡组件（90°、0.5 减伤）仍保留。官方档先应用格挡再对剩余伤害计算护甲；Enhanced 档保留旧行为，护甲按格挡前完整伤害计算，高护甲时两段减伤叠加可达到完全免伤。
- **The Old One**：普通形态攻击从 3.0 提升到 **9.0**（×3）；R102–R105 的持纸长者从 1.0 提升到 **3.0**（同样 ×3）。
- **Clown**：基础攻击系数 3.0 → **2.0**（单球伤害约降低 33%，R13 中心 3.0、R92 中心 8.0）。小丑爆炸不再重置玩家无敌帧，原来的共享爆破逻辑未改动；同一个无敌窗口内只按原版规则结算最高的那次爆炸，不再被多只小丑同帧叠加秒杀。
- **Charged Creeper**：EZ/Normal 的爆炸伤害统一 **×3**（中心 18 → 54，边缘 6 → 18，均再按护甲与当次世界难度结算）。RIP 使用专用的高伤中心表（护甲/困难难度结算前中心 200、边缘 60；困难 ×1.5 后再计全套钻石 80% 减伤，中心仍造成 60 点，足以秒杀 40–60 血的钻石套玩家）。点燃引信后移动速度属性归零且停止寻路，但**不免疫击退**：点燃后的每次命中仍由引信接管（不扣血，避免提前击杀打断动画），但会按攻击者方向施加水平击退，因此高攻速武器可以持续把它推开；引信不会被重置或延长。
- 自动售货机/技能/调试购买路径共用同一套价格与解锁校验。

### 准备阶段游戏设置

- 开局 `COUNTDOWN` 阶段热键栏正中（第 5 格 / `HotbarLayout.CENTER_SLOT`）提供“游戏设置”物品，右键打开 45 格菜单；第 1 回合开始（含 `/forcestart`）时自动锁定、关闭菜单并移除入口。
- 默认预设为 **Official（官方）**，可一键切到 **Enhanced（当前行为）**；单项修改后显示“自定义”。全队共享同一份会话规则，新一局重新从 Official + Normal 开始。
- 九个开关及预设：

| 选项 | Official | Enhanced |
|---|---:|---:|
| 剑格挡 100%（护甲叠加） | 关（50% 格挡后计护甲） | 开 |
| 电击枪重复弹射（同目标 2/3 次） | 关（同目标 1 次） | 开 |
| 霰弹枪自瞄（锥内选目标分弹） | 关（逐弹丸独立射线） | 开 |
| 双倍金币/木匠单回合多次随机掉落 | 关（每回合各 1 次） | 开 |
| 电击枪自瞄（25° 兜底） | 关 | 关 |
| 终极 Perk 系统 | 关（售货机显示屏障） | 开 |
| 暴击伤害 2.0×（关闭即官方 1.5×） | 关（1.5×） | 开（2.0×） |
| 暴击无视护甲 | 开 | 开 |
| 显示幸运箱剩余次数（有限次数宝箱，辅助 mod 风格） | 关（含 AA 无限抽取均不提示） | 开 |

- 数据模型拆成两个正交维度：`GameplayOptions`（九项布尔值 + 预设）和 `GameDifficulty`（`EZ` / `NORMAL` / `RIP`，默认 `NORMAL`；旧 id `hard`/`easy` 仍作输入别名）。`MapDifficultyRules` 负责地图特化：`aa`、`deadend`、`badblood`、`prison` 都显示 EZ / Normal / RIP（AA 的旧隐藏规则已被 2026-12-23 合订反馈覆盖），`Normal`/`RIP` 由队长在开局至少 3 人时选择，队长身份和开局人数在 `startGame` 记录；队伍在准备阶段降到不足 3 人时 `GameSession` 锁定当前难度。设置菜单仍为 45 格并显示难度行。

### 2026-12-23 合订规则

- **Space Blaster 外观**：普通 Space Blaster 补上 3/4 白色皮革套装（胸 + 腿 + 靴，`#F2F2F2`，保留 Space Core 头与铁马铠枪）；Mini Space Blaster 仍是 baby + 3/4 铁甲，两者不混淆。
- **生命恢复**：恢复按“脱战计时器”升降级——连续 3 秒未受到真实伤害（且未着火/中毒/凋零）升到恢复 III（amplifier 2）；期间受伤立即降级并重置计时。EZ 受伤后只降到恢复 II（amp 1）且常驻抗性 I（amp 0＝20% 减伤），Normal/RIP 受伤后降到恢复 I（amp 0）。不再给 EZ 抗性 II。
- **僵尸猪人**：EZ/Normal 永远不激怒（不获得原版愤怒移速），仍以普通僵尸速度追人攻击；RIP 在生命 ≤ 50% 时激怒，使用原版 `ZombifiedPiglin` 自带的愤怒属性加成，不额外叠加插件速度。
- **Eye Hunter**：EZ/Normal 在 15 格内视线无阻挡且满足攻击条件时，对 `MOVEMENT_SPEED` 加 `-100%` 的 `add_multiplied_total` 属性修饰器（Bukkit `MULTIPLY_SCALAR_1`），禁止移动；视线丢失则移除并恢复寻路接近。RIP 不启用此定身，保留原版 1.9+ 移动/走位并继续由插件箭矢调度开火。
- **Magma Cube / Slime / Magma Blob**：移除“卡在方块/屋顶后传送到街道”的运行时保护；移动、分裂或上台阶导致卡墙时保持原位，即使会窒息也不传送（官服行为）。生成点校验与分裂结算保持原有实现。
- **The Old One**：仅在 RIP 下，每次生成有 6.66% 概率把默认钻石剑换成钻石斧；R102–105 的持纸长者仍保持 PAPER。
- **Knife**：格挡时被斧头禁用的时长由盾牌 5 秒改为 1.5 秒（`disable_cooldown_scale = 0.3`），所有难度通用。
- **结算文案（2026-12-23）**：胜利与失败的结算副标题统一为「你坚持到了第 N 回合！」（英文 `You survived to round N!`），不再使用「你打到了第 N 回合！」；失败时 N = 当前显示回合 − 1（只统计已完成的回合），胜利时 N = 最终回合。失败聊天播报同步采用该 N。

### 2026-12-23 倒地救援悬浮字（源码完成，待允许重启后部署）

- 倒地玩家仍有 25 秒可救援窗口时，尸体处 `+2.0` 格出现共享四行居中 `TextDisplay`（默认字号、透明无底框、带阴影、不透视、始终面向玩家）：
  黄色 `■■■■■■■■■■■■■■■`（15 个方块）/ 黄色 `蹲下以救援`（英文客户端 `HOLD SNEAK TO REVIVE!`）/ 黄色 `■■■■■■■■■■■■■■■` / 红色剩余可救援秒数（如 `7.4s`，一位小数）。
  该显示由 `ReviveHologramRules`（纯规则）与 `ReviveService` 实现；倒计时每 0.1 秒变化时更新，生命为 25 秒救援窗口而非 1.5 秒/0.3 秒按住 Shift 读条。
- 被救起/退出/会话结束/`GAME_OVER` 时立即移除悬浮字；25 秒窗口耗尽进入 DEAD 时只移除悬浮字并保留尸体；旧 Mannequin `description` 快捷提示已清空，避免重复。持久实体 PDC 标签 `m4_revive_holo` 会由开服残留清扫统一删除。
- 验证：`ReviveHologramSelfTest` 67 项、`scripts/test.ps1 -Suite all` 39 类全通过；新包 SHA-256 `37CE763B…5F6959D` 仅在 `target`/`dist`，**按用户要求未重启、未部署**。

### 准备阶段独立物品栏、指南、练习靶

- 准备阶段不再套用正式游戏物品栏，而是独立布局：第 1 格为两页成书《僵尸末日》（标题、作者 `Hypixel`、文字颜色、空行、悬停提示与翻页链接按抓包文案；书内“隐藏”链接 `/hidetutorials` 会切换本服务器运行期内的指南显示）、第 2 格为可正常开火/换弹的手枪（弹匣 **10**、备弹 **999**，其余数值与正式手枪一致）、第 5 格为设置物品、第 9 格为“返回大厅”床；剑、技能、Perk 占位和空枪占位在准备阶段都不出现。
- 点击“返回大厅”床后 3 秒把该玩家移出准备对局并送回大厅出生点（恢复进场前快照）；若游戏在此期间进入 RUNNING，则取消返回。其余准备阶段的玩家继续倒计时，最后一名玩家返回后整局取消。
- 第 1 回合开始（含 `/forcestart`）时清除准备阶段物品、把临时手枪重置回正式 10/300 并应用正常 AA 物品栏（剑 + 手枪 + 枪/技能/Perk 占位）。
- 准备阶段大厅里会在 `(-5.5, 72, 12.5)` 与 `(6.5, 72, 12.5)`（即 `(-6,72,12)` / `(6,72,12)` 的浅灰地毯上方）生成两只 20 HP 的 **Practice Dummy**：红色 NameTag，头顶独立金黄色/灰色 `RIGHT-CLICK to shoot!` 商店式悬浮字，间隔约一层名字行；不会计入回合僵尸，不会被击杀而是致命伤时回满 20 HP，进入正式回合即移除。地毯高度按实际碰撞面计算（地毯顶 y=72.0625）。手枪命中射线显式把这两只练习靶加入可命中集合（否则会因“只命中已追踪僵尸”的过滤直接穿过去）。
- 会话期间背包保护：枪械只能在第 2–4 格之间互换（含空枪位染料）；枪械、Knife/Puncher、技能、Perk、指南、设置、返回床都不可丢出、拖拽或放到副手；Knife/Puncher 所在槽位根本不可移动，Shift/数字键/拖拽若会把保护物品移出对应角色槽位会被取消。尝试把枪丢出或换到副手（Q/F、背包内丢弃/换副手点击、窗口外点击）会取消动作并**触发该枪的正常换弹流程**（1.5s 换弹时间、从备弹移弹，满弹匣静默）而不是瞬间补满。空枪位「Gun #N」占位染料只是 HUD 标记：空光标不能拾取；光标持枪点占位槽时枪放入该槽、`player.cursor` 置空气；光标持枪点背包/盔甲/副手等不能放枪的槽时，枪放回枪槽（空气槽优先、其次占位槽）且光标置空气；关背包/退出同样放回，占位染料不会留在光标、背包或掉落物里。
- 玩家之间不再能互殴（会话内玩家作为攻击者与受害者的近战伤害直接取消），Knife/Puncher 只能打僵尸。

### ULTIMATE PERK（终极；id `ultimate`）

- 新增在 Bumper Cars 售货机菜单中的第六项，5 阶（I–V）。**解锁条件：当前已集齐 4/4 钻石套**（`ArmorTier.DIAMOND_CHESTPLATE`）；未解锁时购买返回 `LOCKED`，不扣金币。
- **终极 Perk 受会话开关控制**：Official 默认关闭，售货机第六格仍可见但显示为屏障，付费/免费发放均被拒绝；Enhanced 默认开启。关闭时即使旧存档中存在终极档位也不会提供伤害加成。
- **仅当前这一局有效，不跨局继承**：每局开局都会新建 `GamePlayer`，上一局的终极 Perk/阶数不会带入下一局；本局内则和枪械、技能一样保留——倒地、DEAD、Team Machine Full Revive、回合切换以及退出后的 `/rejoin` 恢复都不会清掉它（管理员在 Quick Menu 里显式移除/清空全部增益仍可清掉）。
- 该 Perk **死亡不消失**：25 秒救援窗口耗尽进入 DEAD、以及 Team Machine Full Revive 清理其它 Perk / Extra Health 时，ULTIMATE 的档位都会保留。掉落重连的存档也会恢复档位；管理员显式“清除全部增益”仍会清空。
- 升级在原有槽位进行，不额外占用 Perk 槽；替换掉 ULTIMATE 会清空全部阶数，重新获得从 I 阶开始。
- 费用和伤害加成按**当前未退出对局的玩家人数**实时缩放（倒地/DEAD 仍计入队伍，退出/掉线不计；限制 1–4 人）。人数变化后每阶加成与下一阶价格即时重算。
- 详情见下表（每格为 `全局伤害加成 / 升至该阶的费用`）：

| 当前人数 | I | II | III | IV | V | 满级总计 |
|---|---:|---:|---:|---:|---:|---:|
| 4 人（Quads ×1.0） | +10% / 2.5K | +20% / 5K | +30% / 12.5K | +40% / 25K | +50% / 50K | 95K |
| 3 人（Trios ×1.5） | +15% / 3.75K | +30% / 7.5K | +45% / 18.75K | +60% / 37.5K | +75% / 75K | 142.5K |
| 2 人（Duos ×2.0） | +20% / 5K | +40% / 10K | +60% / 25K | +80% / 50K | +100% / 100K | 190K |
| 1 人（Solo ×4.0） | +40% / 10K | +80% / 20K | +120% / 50K | +160% / 100K | +200% / 200K | 380K |

价格按 Quads ×1.0 / Trios ×1.5 / Duos ×2.0 / Solo ×4.0 严格等比例缩放，同一阶位下各人数档「每 1% 伤害增幅的金币单价」完全一致（I/II 阶 250 G、III 阶约 416.67 G、IV 阶 625 G、V 阶 1,000 G）；伤害倍率保持不变。

加成参与上面的直伤乘区（1.0× 基础）：4 人 V 阶为 `1.0 × 1.5 = 1.5` 倍，单人 V 阶为 `1.0 × 3.0 = 3.0` 倍。它不影响怪物伤害、玩家生命、格挡或金币。

### 怪物与外观

- **碰撞分两队（2026-12-23）**：Slime Blob、Magma Blob（含岩浆怪子体）、Mega Blob、Mega Magma 同属 `aa_slime`，设为 `FOR_OTHER_TEAMS`（按 MC-87984 反向生效为“仅同队碰撞”，所以史莱姆彼此挤压）；四个 Giant 单独属于 `aa_giant`，保持默认 `ALWAYS`，因此 Giant 与史莱姆互相穿过。二者都保留 `noPhysics=false`、普通重力与方块碰撞。Giant 恢复普通地面 PathNavigation 绕障寻路（不再是每 tick 直线写速度），手动看头/4.5 格多目标/1 秒冷却近战不变；史莱姆→玩家碰撞由 `SlimePlayerPushRules` + 每 tick 包围盒外推补偿，玩家不加入任何碰撞队伍，其他怪物/玩家互推保持原版。
- **Blaze** 移速由 0.70 改为原版 `MOVEMENT_SPEED` 的 **0.23**。还在窗外的完整/破损窗口阶段，它不会从出生点直接获得玩家目标，也不会开始火球齐射，只负责继续破板并走进室内；真正走到室内后恢复正常索敌、追击与三连火球。
- **Da Bomb**：移动速度改为与 Earthworm 相同的逐回合基础速度（共同享受 baby +50% 后最终同为 0.42–0.465）；外观补为 **3/4 黑色皮革套**（胸、腿、靴；Bob-Omb 头颅仍在头盔槽）。
- **Fire Lord**：外观补为 **3/4 橙色皮革甲 + 附魔烈焰棒**，通过 `ItemMeta#setEnchantmentGlintOverride(true)` 实现附魔光效（`enchantment_glint_override`），不使用真实附魔。
- **The Old One / Mini Space Blaster** 的既有 3/4 绿色皮革甲 / 3/4 铁甲保留（两者均为 baby 体型），其外观与装备写入测试。
- **Rainbow Giant** 保留 4/4 彩虹皮革套（含每 2 tick 随 DYE_AURORA 变色的皮革帽）。

## 构建

要求：

- JDK 25（`maven.compiler.release=25`）
- Maven 3.9.x
- Paper API `26.2.build.135-stable`（`pom.xml` 已声明 PaperMC 仓库）

```powershell
mvn -DskipTests package
```

完整开发工作区中也可使用 `pwsh -NoProfile -File ..\scripts\build-plugin.ps1`（该脚本负责离线 Maven 与将构建产物复制到 `dist/`；只有显式传 `-Deploy` 才会部署到测试服）。

## 自测

`src/test/java` 下是纯 Java `main()` 自测（不依赖 JUnit 运行器）。完整工作区的统一 runner 会编译全部测试源码并按领域运行：

```powershell
pwsh -NoProfile -File ..\scripts\test.ps1 -Suite all
pwsh -NoProfile -File ..\scripts\test.ps1 -Suite core     # core / weapon / component / round / zombie / map
pwsh -NoProfile -File ..\scripts\test.ps1 -List           # 查看套件与测试类
```

2026-12-23 碰撞/寻路/商店改动完成后：**41 个测试类全部通过，0 failed**。新增 `FloatingShopInteractionRulesSelfTest`（21 条断言）覆盖石英台阶上方两格瞄准体、4.5 格上限、遮挡边界外的几何拒绝与配置约束；`SlimePlayerPushRulesSelfTest`（29 条断言）覆盖重叠方向、穿透深度/上限、中心重合、无重叠与切向/既有速度保留。此前合订新增的 `DifficultyRulesSelfTest`（56 条断言）覆盖 EZ 回合压缩、恢复/抗性档位、RIP 怪物规则、Creeper 致死中心伤害与 Knife 1.5 秒禁用缩放；`UltimatePerkSelfTest`（168 条断言）覆盖 4 种人数 × 5 阶的 20 组价格/倍率、4/4 钻石套门槛、动态人数缩放、死亡/整队复活/退出重连保留、不跨局继承与替换清档；`GameplaySettingsSelfTest`（120 条断言）覆盖预设矩阵、COUNTDOWN 锁定、暴击倍率/破甲、剑格挡护甲顺序、终极 Perk 屏障与每回合掉落限制；`PreGameRulesSelfTest`（229 条断言）覆盖 10/999 准备手枪、指南两页内容与链接、床位 3 秒、枪格位互换/受保护物品不可移动、EZ/Normal/RIP 地图选择与人数锁定。

测试服的运行时自测由管理员执行 `/zombies selftest`（需无进行中的对局）；实现位于 `src/test/java/io/github/zombiesaa/selftest/runtime/RuntimeSelfTest.java`。2026-12-23 碰撞/寻路/商店构建的运行时自测为 **578 PASS / 0 FAIL**（新增两队实际 option/成员检查、四家店两格空气且下方为 `QUARTZ_STAIRS` 的世界方块检查）。本地构建成功不等于已完成客户端实机验收，尤其是史莱姆推玩家、Giant 绕障手感与两格点击仍需进服确认；详见 `verify/2026-12-23_team_pathfinding_shop_cells.md`。

## 主要包结构

```
io.github.zombiesaa
├─ command/    /zombies 与快捷菜单命令
├─ components/ 商店/Perk/Ultimate Perk 规则/PowerUp/Lucky Chest/Revive/Team 等组件
├─ dev/        DebugCommands、RuntimeSelfTestBridge（开发/验收专用）
├─ game/       对局状态机、GameSession/GamePlayer、回合与战斗规则
├─ hud/        侧栏/行动栏/Tab/悬浮 HUD、占位物品
├─ i18n/       中英文本
├─ lobby/      大厅常驻效果
├─ map/        aa.yml 加载、地图定义、窗/门/机器规则
├─ mark/       标记工具
├─ party/      组队
├─ weapon/     武器数值/状态/行为/特效/描述
├─ zombie/     僵尸种类、刷怪、外观、队伍碰撞与 AI 规则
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
- 社区资料与开源复刻插件（如 Lama06/Zombies-Plugin）仅作机制参考；AA 数值来自社区整理与实机调参，可能与其他 Wiki 口径有冲突。
- 许多行为仍有 `[remake]` / 待实机确认的标记；以源码常量、测试与本 README 的“最新改动”为准，历史 `verify/` 记录不代表当前状态。
- 本项目采用 **MIT 协议**，详见 [`LICENSE`](./LICENSE)。
