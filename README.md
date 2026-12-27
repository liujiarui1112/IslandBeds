# 云岛起床战争 · IslandBeds

**2.0.0** · Minecraft Java 26.2 · Paper · Java 25

四队起床战争，支持 2～16 人，每队最多 4 人。出生岛设有物品商店和团队村民。无床阵亡后可参加四色羊毛记忆赛或亡灵决斗。

[下载 2.0.0 玩法说明（Word）](https://github.com/liujiarui1112/IslandBeds/releases/download/v2.0.0/IslandBeds-2.0.0-Guide-zh-CN.docx) · [本版源码](https://github.com/liujiarui1112/IslandBeds/tree/v2.0.0) · [全部版本](https://github.com/liujiarui1112/IslandBeds/releases) · [更新记录](CHANGELOG.md)

> 公开内容包括源码、配置、测试与本版 Word 玩法说明。地图、场地清单和成品 JAR 不公开。

## 玩家速查

- 第 1 页列出报名、准备、退赛和文字、语音指令。
- 第 2～3 页用截图标出购买入口、团队增益和基地设施，介绍三心床、维修与资源规则。
- 第 4～5 页介绍基地任务、赛后荣誉、亡灵决斗与返场规则。

## 本版内容

- 自动分队先均衡人数、分散高分玩家，再缩小队伍均分差。新人按本场老玩家的中位数估分。
- 物品商店加入回城卷轴、城防炮台和秒人斧。「趣味道具」单独一页，集中出售救命绳、疯狂骑猪、快递鹦鹉、羊毛伪装和分身术。
- 团队村民提供团队增益和七种基地任务。每队每轮一人接取，可取消交接。赛后公布七项荣誉，同分并列。
- 每队开局获赠一个搭桥蛋。工程师助手以床头、床尾为圆心，在水平半径 45 格内每秒清理一格放满 60 秒的敌方方块，每 3 秒修补一格，优先补近处。
- 中岛清理按桥头羊毛颜色每色最多留三条路，先留长桥，再留短桥。宽桥保留一格宽，混色补段可通行。

## 场地接口

`src/main/resources/maps/` 保留给本地自备资源，已在 `.gitignore` 排除。缺少自有场地时可以编译代码，无法直接启动完整比赛。

- `arenas.json` 需要符合 `Field.java` 读取的数组结构。检查队伍出生点、床、商店、钻石和绿宝石发生点，并让轮换列表对应自己的场地 ID。
- `<id>.ibm` 为 `Template.java` 所读的地形模板，含调色板和按区块打包的方块记录。它与原版世界存档的格式不同。
- 现有代码与配置里的名称是逻辑标识，仓库中没有对应地形。使用新 ID 时同步更新 `Rules.MAPS` 和 `config.yml` 的 `rotation`，并检查按 ID 分支的场地规则与测试。
- 先在独立测试服验证地形、保护区和回城点。首次接入时请备份服务端。

管理员可用 `/bw setlobby` 与 `/bw setnpc` 在现有大厅设置返回点与入口。语音是可选的独立项目，见 [IslandVoice](https://github.com/liujiarui1112/IslandVoice)。

## 编译与测试

使用 JDK 25、Maven 3.9 和 Paper 26.2 API。在仓库根目录执行 `mvn -B compile`。 运行依赖地图的测试或打包前，请补齐自有场地资源。

[仙建 Minecraft 项目目录](https://github.com/liujiarui1112/XAUAT-mod)
