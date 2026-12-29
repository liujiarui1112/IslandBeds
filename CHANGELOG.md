# 更新记录

## [v2.1.0](https://github.com/liujiarui1112/IslandBeds/releases/tag/v2.1.0) · [玩法说明（Word）](https://github.com/liujiarui1112/IslandBeds/releases/download/v2.1.0/IslandBeds-2.1.0-Guide-zh-CN.docx)

- 25 张对战地图按中文名显示。每轮全图生成 4 颗公共钻石、2 颗绿宝石，钻石每点最多存 12 颗。单绿宝石点每半轮产 1 颗，三点地图每轮随机选两处。
- 分队先均衡人数、分散高分玩家，再比较队伍实力和队内分差，减少连续组队。系统按近期战绩和不同开局人数的历史表现修正内部评分。
- 120 铁召唤铁傀儡。己方主岛、公共区域、敌方主岛分别持续 90、60、30 秒，伤害为原始伤害的 93.5%、85%、76.5%。优先攻击 8 格内的敌方玩家，其次是敌方铁傀儡。
- 基地熔炉可升至 V 级。资源助手花费 10 钻石，每 10 秒把炉内剩余各类矿物的 75% 存入队伍箱。队伍箱首行用于翻页，每页可存 45 格。快递鹦鹉从起飞开始冷却 15 秒。
- 击杀者获得 50% 矿物，阵亡方队伍箱保留 20%。按矿物种类分别合计，两份各自四舍五入，剩余部分消失。
- 减少矿点拾取检测、主岛识别以及中岛清理时的重复计算。

## [v2.0.1](https://github.com/liujiarui1112/IslandBeds/releases/tag/v2.0.1) · [玩法说明（Word）](https://github.com/liujiarui1112/IslandBeds/releases/download/v2.0.1/IslandBeds-2.0.1-Guide-zh-CN.docx)

- 普通击杀和最终击杀分别统计阵亡者随身的铁锭、金锭、钻石和绿宝石。每种矿物先合计，再分别将 40% 给击杀者、20% 存入阵亡方队伍箱。两份各自四舍五入，余量消失。
- 每种矿物只有 1 个时全给击杀者。自动存入的矿物不计入「后勤部长」。
- 击杀者也已阵亡时，本局返场后补发一次。没有归属击杀者的死亡沿用原来的掉落规则。

## [v2.0.0](https://github.com/liujiarui1112/IslandBeds/releases/tag/v2.0.0) · [玩法说明（Word）](https://github.com/liujiarui1112/IslandBeds/releases/download/v2.0.0/IslandBeds-2.0.0-Guide-zh-CN.docx)

- 自动分队先均衡人数、分散高分玩家，再缩小队伍均分差。新人按本场老玩家的中位数估分。
- 物品商店加入回城卷轴、城防炮台和秒人斧。「趣味道具」单独一页，集中出售救命绳、疯狂骑猪、快递鹦鹉、羊毛伪装和分身术。
- 团队村民提供团队增益和七种基地任务。每队每轮一人接取，可取消交接。赛后公布七项荣誉，同分并列。
- 每队开局获赠一个搭桥蛋。工程师助手以床头、床尾为圆心，在水平半径 45 格内每秒清理一格放满 60 秒的敌方方块，每 3 秒修补一格，优先补近处。
- 中岛清理按桥头羊毛颜色每色最多留三条路，先留长桥，再留短桥。宽桥保留一格宽，混色补段可通行。

## [v1.3.4](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.3.4)

分别设置清理与修补的间隔和边界，调整工程师助手的判定条件。

## [v1.3.3](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.3.3)

改进中岛清路，按有效队伍保留最多三条连通路线，并处理近距离火球命中。

## [v1.3.2](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.3.2)

拆分工程师助手清理敌方建筑与修补己方建筑的范围判断。

本版根据相邻版本的源码和原版 JAR 恢复。使用 JDK 25 重新编译后，全部生产类的字节与原版一致。注释、排版和测试文件可能与最初的开发目录不同。

## [v1.3.1](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.3.1)

工程师助手改用床周边范围配置，支持通过 `base.bridge.bed-margin` 调整边界。

## [v1.3.0](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.3.0)

扩展无床阵亡后的玩法，提供亡灵决斗与语音状态联动。

## [v1.2.0](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.2.0)

将比赛逻辑与大厅分离，允许在已有大厅设置入口和返回点，语音可独立安装。

## [v1.1.0](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.1.0)

扩展灵能复活、记忆挑战、基地经营与快速搭路。

## [v1.0.0](https://github.com/liujiarui1112/IslandBeds/releases/tag/v1.0.0)

四队起床战争，包含比赛世界生成、组队、商店和胜负结算。
