# 云岛起床战争 · IslandBeds

**1.3.2** · Minecraft Java 26.2 · Paper · Java 25

四队起床战争的比赛、基地、商店、队列与结算逻辑。

[查看本版源码](https://github.com/liujiarui1112/IslandBeds/tree/v1.3.2) · [全部版本](https://github.com/liujiarui1112/IslandBeds/releases) · [更新记录](CHANGELOG.md)

> **仅发布源码**　公开版只提供代码和开发说明，不分发地图、场地清单或成品 JAR。

## 本版内容

拆分工程师助手清理敌方建筑与修补己方建筑的范围判断。

## 场地接口

`src/main/resources/maps/` 保留给本地自备资源，已在 `.gitignore` 排除。缺少自有场地时可以编译代码，无法直接启动完整比赛。

- `arenas.json` 需要符合 `Field.java` 读取的数组结构。检查队伍出生点、床、商店、钻石和绿宝石发生点，并让轮换列表对应自己的场地 ID。
- `<id>.ibm` 为 `Template.java` 所读的地形模板，含调色板和按区块打包的方块记录。它与原版世界存档的格式不同。
- 现有代码与配置里的名称是逻辑标识，仓库中没有对应地形。使用新 ID 时同步更新 `Rules.MAPS` 和 `config.yml` 的 `rotation`，并检查按 ID 分支的场地规则与测试。
- 先在独立测试服验证地形、保护区和回城点。首次接入时请备份服务端。

管理员可用 `/bw setlobby` 与 `/bw setnpc` 在现有大厅设置返回点与入口。语音是可选的独立项目，见 [IslandVoice](https://github.com/liujiarui1112/IslandVoice)。

## 只编译代码

使用 JDK 25、Maven 3.9 和 Paper 26.2 API。在仓库根目录执行 `mvn -B compile`。要运行依赖地图的测试或进行本地打包，先补齐自有场地资源。

## 版本说明

本版根据相邻版本的源码和原版 JAR 恢复。使用 JDK 25 重新编译后，全部生产类的字节与原版一致。注释、排版和测试文件可能与最初的开发目录不同。

[仙建 Minecraft 项目目录](https://github.com/liujiarui1112/XAUAT-mod)
