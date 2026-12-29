# FairyLobbyParkour 已迁移至 FairyLobby

大厅跑酷已集成到 **FairyLobby**。本仓库停止维护独立插件，后续功能更新和问题修复均在 FairyLobby 中进行。

玩家仍可使用 `/parkour start` 进入跑酷，使用 `/parkour top` 和 `/parkour top month` 查看总榜和月榜。

## 服主迁移提示

1. 停服后备份本服的路线配置、排行榜配置和成绩数据库。保留原有成绩表。
2. 按 [FairyLobby 跑酷迁移指南](https://github.com/FairyMCDev/FairyLobby/blob/main/docs/parkour.md) 配置内置跑酷模块。该文档仅对有私有仓库访问权限的成员开放。
3. 启动前从插件目录和更新队列移出独立版 FairyLobbyParkour 与 HubParkour，避免重复注册命令和重复显示排行榜。
4. 正常启动后，管理员使用 `/parkour status` 检查路线和数据，再核对原有总榜与月榜成绩。

本仓库的变更不会自动修改服务器文件或迁移玩家数据。
