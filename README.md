# FairyLobbyParkour

面向大厅服务器的跑酷插件，提供压力板起跑、顺序存档点、分段计时、个人纪录和排行榜，通过 ProtocolLib 显示全息文字，并向 PlaceholderAPI 提供榜单变量。

## 功能

- 踩起点压力板或使用命令开始跑酷，按顺序经过存档点后抵达终点。
- 回到最近存档点、重置计时或退出挑战。
- 起点显示玩家个人最佳成绩，存档点和终点显示全息提示。
- 保存个人总最佳、月度纪录和各分段最佳，提供总榜及月榜前十名变量。
- 挑战期间禁止飞行，并限制玩家只能使用本插件的 `/parkour` 命令。
- 开始时暂存背包并发放操作道具，正常退出、完成或离线时恢复背包。
- 管理员可设置路线、重生位置，以及删除指定玩家的全部成绩。

## 环境与依赖

| 项目 | 要求 |
| --- | --- |
| Java | 当前构建目标为 Java 25，构建和运行需 Java 25 或更高版本 |
| 服务端 | 当前编译依赖为 Paper API `1.21.11-R0.1-SNAPSHOT`，插件声明 `api-version: 1.21` |
| ProtocolLib | 必需，用于全息显示及交互；项目声明版本为 `5.4.0` |
| PlaceholderAPI | 必需，插件启动时直接注册内置变量扩展 |
| LuckPerms | 使用榜单前缀变量时需要，建议一并安装 |
| 数据库 | MySQL，需提前创建数据库并提供建表、读写权限 |

当前 `plugin.yml` 未声明 `depend` 或 `softdepend`，部署时需确认前置插件已安装并先于本插件就绪。其他服务端或版本的兼容性需实际验证。

当前 POM 未显式引入 MySQL JDBC 驱动，运行环境需提供可用驱动；出现 `No suitable driver` 时，应补充驱动依赖并重新打包，或通过服务端支持的方式加载驱动。

## 构建与安装

项目使用 Maven，未附带 Maven Wrapper。在项目根目录执行：

```bash
mvn clean package
```

构建前需保留 `lib/ProtocolLib.jar`，POM 使用该本地文件作为编译依赖。构建产物为：

```text
target/fairylobbyparkour-1.0-SNAPSHOT.jar
```

1. 将插件及前置插件放入 **Paper 服务端**的 `plugins/` 目录。
2. 创建数据库，例如：

   ```sql
   CREATE DATABASE lobby CHARACTER SET utf8mb4;
   ```

3. 首次启动后，编辑生成的 `plugins/FairyLobbyParkour/config.yml`，填写数据库信息，再重启服务端。
4. 确保配置中的跑酷世界已经加载，再进入游戏设置路线。

插件启动时会创建成绩表；缺少 `mysql` 节点或数据库初始化失败时，无法正常启用。

## 设置跑酷路线

以下操作需要 `parkour.admin` 权限，默认 OP 拥有。

1. 在起点放置**轻质测重压力板（金质）**，站在压力板位置执行 `/parkour setstart`。
2. 在安全的起跑传送位置执行 `/parkour setrespawn`。开始或重置跑酷时优先传送到这里；未设置时使用起点位置。
3. 按路线依次放置**重质测重压力板（铁质）**，站在各压力板位置执行 `/parkour setcp 1`、`/parkour setcp 2` 等命令。
4. 在终点放置**轻质测重压力板（金质）**，将其设为最后一个存档点，例如 `/parkour setcp 3`。
5. 踩起点或执行 `/parkour start`，完整测试路线和回档操作。

存档点编号必须从 `1` 开始连续递增。代码使用“存档点总数”判断终点编号，因此三点路线必须为 `1、2、3`，其中 `3` 是终点。删除中间存档点后，应重新整理编号。

设置命令保存的是玩家当前所在方块坐标和朝向，请确认记录的方块坐标就是压力板所在位置。命令会保存到配置文件，并延迟刷新全息。

玩家必须依次经过存档点，跳过存档点不会完成挑战。踩回起点会重置计时，起点触发冷却为 3 秒；回档和重置操作的冷却为 0.5 秒。

## 玩家操作

| 命令 | 用途 |
| --- | --- |
| `/parkour` | 显示帮助 |
| `/parkour start` | 开始挑战并传送至起跑位置；挑战中使用会重置 |
| `/parkour checkpoint` | 回到最近存档点；尚未到达存档点时回到起跑位置 |
| `/parkour cancel` | 退出挑战并恢复背包 |

玩家也可通过踩起点或点击插件全息开始挑战。点击全息开始时不会自动传送到起点。

开始后，快捷栏会放置以下道具：

| 快捷栏位置 | 道具 | 右键作用 |
| --- | --- | --- |
| 第 4 格 | 重质测重压力板 | 回到最近存档点 |
| 第 5 格 | 橡木门 | 回到起跑位置并重置计时 |
| 第 6 格 | 红色床 | 退出挑战 |

道具操作按所选快捷栏位置判断。回到存档点不会重置总计时。

开始挑战时会切换为生存模式、补满生命和饥饿、清除药水效果并关闭飞行。退出时恢复背包，但当前实现不会恢复原游戏模式、药水效果或飞行状态。

## 管理命令

以下命令需要 `parkour.admin` 权限。

| 命令 | 用途 | 执行位置 |
| --- | --- | --- |
| `/parkour setstart` | 将当前位置设为起点压力板位置 | 游戏内 |
| `/parkour setrespawn` | 将当前位置设为起跑及重置传送位置 | 游戏内 |
| `/parkour setcp <编号>` | 设置或覆盖指定存档点 | 游戏内 |
| `/parkour delcp <编号>` | 删除指定存档点 | 游戏内 |
| `/parkour reload` | 重新应用内存中的坐标配置并重建全息 | 游戏内 |
| `/parkour delete <玩家名或UUID>` | 删除玩家全部总榜、月榜和分段成绩，并清理缓存 | 游戏内或控制台 |

删档命令另有别名 `/parkour deldata <玩家名或UUID>`。按名称删除离线玩家时，该玩家需在本服有历史记录；也可直接提供 UUID。目标正在挑战时会先退出挑战，再执行删档。

**当前 `/parkour reload` 没有调用 `reloadConfig()`，手动修改磁盘上的 `config.yml` 后需要重启服务端才能重新读取。数据库连接信息也需要重启后生效。**

## 配置示例

完整默认配置见 [config.yml](src/main/resources/config.yml)。以下示例包含起点、独立重生位置、一个中途存档点和一个终点：

```yaml
mysql:
  host: "127.0.0.1"
  port: 3306
  database: "lobby"
  user: "parkour"
  password: "YOUR_DATABASE_PASSWORD"

parkour:
  start:
    world: "world"
    x: 0.0
    y: 100.0
    z: 0.0
    pitch: 0.0
    yaw: 0.0
  respawn:
    world: "world"
    x: 0.0
    y: 100.0
    z: -2.0
    pitch: 0.0
    yaw: 0.0
  checkpoints:
    1:
      world: "world"
      x: 10.0
      y: 101.0
      z: 0.0
      pitch: 0.0
      yaw: 0.0
    2:
      world: "world"
      x: 20.0
      y: 102.0
      z: 0.0
      pitch: 0.0
      yaw: 0.0
```

上述 `start` 和存档点 `2` 应放金质压力板，存档点 `1` 应放铁质压力板。坐标设置不会自动放置压力板。

数据库连接池当前固定为最大 10、最小空闲 2，连接超时 5 秒；JDBC 连接参数为 `useSSL=false&serverTimezone=UTC`，这些值未提供 YAML 配置项。

## PlaceholderAPI 变量

插件内置扩展标识为 `parkour`，无需额外下载同名扩展。可在支持 PlaceholderAPI 的计分板、文本或排行榜插件中使用。

| 变量 | 含义 |
| --- | --- |
| `%parkour_best%` | 当前玩家个人总最佳 |
| `%parkour_month_best%` | 当前玩家月度最佳缓存 |
| `%parkour_1%` ～ `%parkour_10%` | 总榜第 1～10 名玩家名称 |
| `%parkour_1_time%` ～ `%parkour_10_time%` | 总榜对应名次成绩 |
| `%parkour_1_prefix%` ～ `%parkour_10_prefix%` | 总榜对应玩家的 LuckPerms 前缀 |
| `%parkour_month_1%` ～ `%parkour_month_10%` | 月榜第 1～10 名玩家名称 |
| `%parkour_month_1_time%` ～ `%parkour_month_10_time%` | 月榜对应名次成绩 |
| `%parkour_month_1_prefix%` ～ `%parkour_month_10_prefix%` | 月榜对应玩家的 LuckPerms 前缀 |

时间格式为 `分:秒.毫秒`，例如 `01:23.456`。缺少成绩或名次时显示 `-`，缺少前缀时返回空字符串。当前所有变量都要求玩家上下文，无玩家上下文时返回 `-`。

榜单以用时从小到大排序。月度标识使用服务器 JVM 默认时区的当前年月，格式为 `YYYYMM`。

## 数据保存与当前行为

| 数据表 | 内容 |
| --- | --- |
| `parkour_record` | 玩家个人总最佳，按 UUID 保存 |
| `parkour_monthly_record` | 玩家各月最佳，按 UUID 和年月保存 |
| `parkour_segment_record` | 玩家各段最佳，按 UUID 和存档点编号保存 |

总成绩和分段成绩以毫秒保存。分段计时为上一个存档点到当前点的用时，第一段从起跑时计算。

当前完成逻辑仅在刷新个人**总最佳**时同时写入总榜和月榜。因此未刷新总最佳的完赛不会单独更新月度纪录，月榜不能视为完整收录所有当月完赛的独立排行。当前也没有跨月自动刷新缓存的定时任务。

起点、重生位置和存档点保存在配置文件中。正在进行的挑战、计时和背包快照仅保存在内存中，不支持跨重启续跑；当前停服逻辑只关闭数据库连接池，停服前应先让玩家退出挑战，以完成正常的背包恢复。

## 常见问题

- **插件启动失败**：检查 Java 版本、前置插件、MySQL 连接信息及 JDBC 驱动，查看控制台异常。
- **踩压力板没有反应**：检查世界是否加载、坐标是否与压力板方块一致，以及起终点是否为金质、中途点是否为铁质压力板。
- **无法抵达终点**：检查编号是否从 `1` 连续递增、最后一点编号是否等于存档点数量，以及是否遗漏了中途点。
- **修改配置后重载无效**：当前重载命令不重新读取磁盘文件，手动改配置后需要重启服务端。
- **变量原样显示**：确认 PlaceholderAPI 已先于本插件加载，且展示文本的插件支持 PlaceholderAPI。
- **月榜没有收录本次成绩**：当前只有刷新个人总最佳时才写入月榜，详见上方数据行为说明。

## 项目结构

```text
src/main/java/cn/fairymc/fairyLobbyParkour/
├── Main.java                    # 启用、数据库及变量注册
├── commands/ParkourCmd.java     # 玩家和管理命令
├── listeners/ParkourListener.java
└── utils/
    ├── ParkourManager.java      # 路线、计时、挑战状态和缓存
    ├── MySQLManager.java        # 连接池与成绩存储
    ├── PacketHologram.java      # 数据包全息
    ├── Papi.java                # PlaceholderAPI 变量
    └── LuckPermsUtil.java       # 排行榜玩家前缀
src/main/resources/
├── plugin.yml
└── config.yml
lib/ProtocolLib.jar             # 本地编译依赖
```
