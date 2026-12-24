# AA 怪物伤害与验证

本次以 AA 的 Normal 为基准。下表记录当前项目的设计值，单位为 HP，2 HP 等于一颗心。除箭矢系数和特殊结局外，数值均为单次攻击在世界难度、格挡、护甲及状态减伤之前的伤害。R 表示内部回合。EZ 显示的第 71–75 回合对应内部 R101–105。

[Hypixel 的地图公告](https://hypixel.net/threads/arcade-zombies-update-and-miniwalls-maps.1814731/)说明了 AA 的单一难度设计。本项目保留了自定义 EZ 和 RIP，也保留了已有的 105 回合刷怪配置。可参考[社区整理的怪物属性](https://www.namu.moe/w/Alien%20Arcadium/%EB%8D%B0%EC%9D%B4%ED%84%B0%EB%B2%A0%EC%9D%B4%EC%8A%A4)和[日文攻略的威胁描述](https://w.atwiki.jp/hypixeljp/pages/225.html)核对武器、阶段变化和各怪物的相对强弱。公开资料没有给出完整的服务器伤害公式。下列单击数值、力量换算和爆炸曲线是本项目的平衡估算，尚需多人实战验证。

## Normal 数值

| 怪物 | 每次攻击或特殊机制 |
| --- | --- |
| Alien | R1 为 5，R8 为 6，R9 为 7，R15 为 8，R27 为 9，R50 为 16 |
| Eye Hunter | 箭矢系数上限从 2 升至 R51 的 2.5、R79 的 3。近距离保留下限 60%，实际伤害取决于命中箭速 |
| Pig Zombie | 6 加回合力量的 1/5，最高 9。R16 和 R38 保留降档 |
| Space Grunt | 石剑 6，R18 铁剑 7，R29 钻剑 8 |
| Worm Zombie、Earthworm | 成虫 3 加力量的 1/20，幼虫 3 加力量的 1/25。R94 分别为 13、9.4 |
| Space Blaster、Mini Space Blaster | 普通型 5，R49 为 7，R55 为 10。迷你型 12。保留独立射击间隔 |
| Rainbow Zombie | 单发从 3 升至 R28 的 4.25、R36 的 4.5，R38 降至 4.25，R49 升至 5 |
| Sentinel | R12 从 3.15 起，按回合逐档提高，R95 为 12 |
| Clown | 保留投掷物中心 3–8 的回合曲线，半径 3.5 格，边缘最低 30% |
| Ghast | 单次爆炸从中心 8 降至 2.5 格处 3.2，取消原版额外直击 |
| Chagluglu | 保留墨汁力量曲线，约 7.29–15.86。载体无近战 |
| Iron Golem | 保留按回合和波次计算的 1–2 伤害，主要威胁为击飞 |
| Giant、Giant (Iron)、Giant (Diamond) | 金甲 12，铁甲 14。钻甲从 16 升至 R36 的 18、R38 的 21，R42 回到 18 |
| Rainbow Giant | 金剑 23，钻剑 26。按生成波次实际持有的武器结算 |
| Slime Blob、Magma Blob | 体型成长基础分别为 0.5–2、0.75–3。后期长满最高分别为 4、6 |
| Mega Blob、Mega Magma | 本体分别为 2→3、3→4，分裂子体分别为 2、3。熔岩僵尸召唤的小岩浆怪维持 2/3 |
| The Old One | 钻剑 18。RIP 抽到钻斧时基础 20。R102–105 持纸时为 3 |
| Charged Creeper | 中心 R48 为 42、R73 为 46、R83 为 50、R93 为 54。4 格边缘为 6，超过 4 格为 0 |
| Zombie Wolf | R61、71、81、91 依次为 9、10、11、12 |
| Blaze | 近战 6，火球直击 18，地火每次 1。直击在事件中覆盖原伤害，按所选难度单独换算一次 |
| Fire Lord、Molten Zombie | R65 起每十回合分别为 15/17/19/21、13/15/17/19。火焰领主光环每次 1 |
| Da Bomb | R66 起近战每十回合为 8/9/10/11。死亡爆炸保留原有生命值曲线，中心 14–28 |
| Guardian Zombie | R89 近战 11、激光 8，R99 近战 13、激光 10 |
| World Ender | R101 保留 5 秒限时团灭机制，不走普通近战和护甲减伤 |

## 结算顺序

1. AA 使用 [AaDamageRules](src/main/java/io/github/zombiesaa/zombie/AaDamageRules.java) 和各专用攻击规则。近战已含武器贡献，主手物品移除现代攻击属性。地图自定义攻击覆盖仍优先于默认生成值。
2. Paper 对怪物来源的伤害应用世界难度。RIP 通常为 1.5 倍。EZ 的世界伤害取原值与原值一半加 1 中的较小值，常驻抗性 I 另计。高压苦力怕在 RIP 内圈 2 格内额外增强，爆心基础 200，外圈只走常规难度加成。
3. 多只怪同时攻击保留受伤冷却。立方体手动攻击每秒一次，屏蔽原版接触伤害。强击覆盖弱击时只结算差额。
4. [PlayerHit](src/main/java/io/github/zombiesaa/runtime/combat/PlayerHit.java) 在倒地判断前应用固定护甲减伤，每点 4%，上限 80%。Official 先格挡再减甲，Enhanced 保留原格挡叠加。抗性和魔法减伤按比例重算，吸收量最多抵消剩余伤害。以同一事件的最终伤害判断倒地。这项修正适用于所有地图的参赛玩家。

## 回归检查

- 全钻甲、60 HP、无格挡和抗性，RIP R48 高压苦力怕在 0、1、2、4 格分别应扣 60、21.75、7.2、1.8 HP。只有爆心可在这个条件下单击击倒。
- 全钻甲、10 HP，RIP R36 钻甲巨人应扣 5.4 HP，玩家剩 4.6 HP。铁甲、20 HP 时应扣 10.8 HP。
- 裸装 R1 Alien 单击 Normal 为 5，RIP 为 7.5。确认木斧未重复附加 6 点。
- 实战复核时让每次测量间隔超过受伤冷却，单独记录持续燃烧、吸收、药水和回血。再用多只怪同一时刻命中，检查是否保留冷却。
- 离线自测入口为 `AaDamageRulesSelfTest` 和 `PlayerHitSelfTest`，后者使用 Paper 伤害事件。两者都需要显式运行 main 方法。
