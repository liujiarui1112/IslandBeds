# 云岛起床战争 · IslandBeds

**2.1.0**　Minecraft Java 26.2　Paper　Java 25

每局 2～16 人，最多四队，每队上限 4 人。床有三颗心。无床阵亡后，完成四色羊毛记忆赛或赢得亡灵决斗，可为队伍赚取灵能，换取返场机会。

[下载 2.1.0 玩法说明（Word）](https://github.com/liujiarui1112/IslandBeds/releases/download/v2.1.0/IslandBeds-2.1.0-Guide-zh-CN.docx)　[本版源码](https://github.com/liujiarui1112/IslandBeds/tree/v2.1.0)　[更新记录](CHANGELOG.md)　[历史手册](docs/README.md)　[全部版本](https://github.com/liujiarui1112/IslandBeds/releases)

> 本仓库公开源码、配置、测试和玩法说明。服务器使用的地图、场地清单与成品 JAR 不公开。

## 玩家速查

| 页码 | 内容 |
| --- | --- |
| 1 | 报名、准备、退赛、重连、队内与全体发言 |
| 2 | 商店入口、近战武器、召唤物和趣味道具 |
| 3 | 团队设施、五级熔炉、维修套件、分矿与搭桥 |
| 4 | 七项基地任务、任务交接和赛后荣誉 |
| 5 | 记忆赛、亡灵决斗、灵能兑换与胜负 |

## 铁傀儡守卫

花 120 铁右键地面召唤。持续时间和伤害由召唤位置决定，跨岛后保持不变。伤害比例在护甲和保护附魔结算前生效。

| 召唤位置 | 持续时间 | 原始伤害占比 |
| --- | ---: | ---: |
| 己方主岛 | 90 秒 | 93.5% |
| 公共区域，含中岛和钻石岛 | 60 秒 | 85% |
| 敌方主岛 | 30 秒 | 76.5% |

守卫在 18 格内搜寻目标，忽略队友和隐身玩家。先攻击 8 格内的敌方玩家，再攻击最近的敌方铁傀儡。没有这两种目标时，继续追击最近的敌方玩家。城防炮台只可放在己方主岛的原有地面。

## 资源与击杀

- 公共矿每轮共生成 4 颗钻石、2 颗绿宝石。每个钻石点最多存 12 颗。单绿宝石点每半轮产 1 颗，三点地图每轮随机选两处。
- 基地熔炉 I～V 级依次花费 4、8、12、16、20 钻石。V 级铁金产速为初始的 4 倍，每 15 秒产 1 颗钻石，每 45 秒产 1 颗绿宝石。
- 资源助手售价 10 钻石，每 10 秒将炉内剩余各类矿物的 75% 存入本队箱。每页 45 格，满页自动扩容，首行玻璃翻页。
- 普通击杀和最终击杀都按矿物种类合计随身资源。击杀者分得 50%，阵亡方队伍箱存入 20%。两份分别四舍五入，余量消失。自动存入不计入「后勤部长」。

| 阵亡者携带的金锭 | 击杀者获得 | 阵亡方队伍箱 | 消失 |
| ---: | ---: | ---: | ---: |
| 1 | 1 | 0 | 0 |
| 3 | 2 | 1 | 0 |
| 10 | 5 | 2 | 3 |

## 分队与战绩

各队人数最多相差 1 人，优先分散排名靠前的玩家。实力接近的方案会继续比较队内分差、新人分布和近三局重复组队情况。首局按本场有战绩玩家的中位数估分，首局结算后使用本人战绩。

系统按 2～4、5～8、9～12、13～16 人四档学习得分差异，仅在正常结算后更新。人数修正与近期表现只影响内部匹配，玩家可见的累计战绩保留原值。

## 场地与入口

场地资源放在 `src/main/resources/maps/` 下，该目录已加入 Git 忽略列表。请使用有权使用的自备场地。

1. 按 [Field.java](src/main/java/cn/xianjian/islandbeds/Field.java) 的数据结构提供 `arenas.json`。每个场地需要唯一 ID、名称、四队基地和公共矿点。
2. 按 [Template.java](src/main/java/cn/xianjian/islandbeds/Template.java) 的读入格式准备同名的 `<id>.ibm` 地形模板。原版世界存档须先转换。
3. 在 `config.yml` 中用 `rotation: [all]` 轮换全部场地，或列出选定场地的 ID。旧版未改过的六图默认列表自动使用全量轮换。用 `/bw maps` 检查轮换。
4. 在已有大厅用 `/bw setlobby` 设置返回点，再用 `/bw setnpc` 放置入口。语音由独立插件 [IslandVoice](https://github.com/liujiarui1112/IslandVoice) 提供。

## 编译与测试

使用 JDK 25、Maven 3.9 和 Paper 26.2 API。在仓库根目录运行 `mvn -B compile` 可检查编译。以下命令运行 45 项独立测试，无需场地文件。

```sh
mvn -B "-Dtest=GuardTargetsTest,HonoursTest,KillLootTest,RatingTest,MatchRatingTest,SizeLearningTest,TeamVaultTest,MemoryTest,FunItemsTest,ModeTest" test
```

完整构建需要场地清单和地形模板。部分测试会逐一核对本版的 25 张场地、矿点和商店。使用自备地图时，请同步调整对应的测试数据，在独立测试服核对后再部署。仅用公开文件编译的 JAR 无法启动对局。

[仙建 Minecraft 项目目录](https://github.com/liujiarui1112/XAUAT-mod)
