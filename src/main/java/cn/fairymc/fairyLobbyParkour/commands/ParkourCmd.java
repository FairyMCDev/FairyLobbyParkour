package cn.fairymc.fairyLobbyParkour.commands;

import cn.fairymc.fairyLobbyParkour.utils.CC;
import cn.fairymc.fairyLobbyParkour.utils.ParkourManager;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.UUID;

public class ParkourCmd implements CommandExecutor {
    private final ParkourManager manager;

    public ParkourCmd(ParkourManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        // 删档指令同时支持游戏内管理员和控制台
        if ("delete".equalsIgnoreCase(args[0]) || "deldata".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission("parkour.admin")) {
                sender.sendMessage(CC.translate("&c权限不足！需要 parkour.admin"));
                return true;
            }
            deletePlayerRecords(sender, args);
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.translate("&c该指令仅游戏内玩家可用！"));
            return true;
        }

        switch (args[0].toLowerCase()) {
            // 玩家可用指令
            case "start":
                manager.startParkour(player, true);
                break;
            case "checkpoint":
                manager.warpCheckpoint(player);
                break;
            case "cancel":
                manager.cancelParkour(player, false);
                break;

            // 管理员配置指令
            case "setstart":
                if (!player.hasPermission("parkour.admin")) {
                    player.sendMessage(CC.translate("&c权限不足！需要 parkour.admin"));
                    return true;
                }
                manager.setStartLocation(player.getLocation());
                player.sendMessage(CC.translate("&a成功设置跑酷起点！"));
                break;

            case "setcp":
                if (!player.hasPermission("parkour.admin")) {
                    player.sendMessage(CC.translate("&c权限不足！"));
                    return true;
                }
                if (args.length < 2) {
                    player.sendMessage(CC.translate("&c用法: /parkour setcp <编号>"));
                    return true;
                }
                try {
                    int id = Integer.parseInt(args[1]);
                    manager.setCheckpoint(id, player.getLocation());
                    player.sendMessage(CC.translate("&a存档点 #" + id + " 设置完成！"));
                } catch (NumberFormatException e) {
                    player.sendMessage(CC.translate("&c存档点编号必须是数字！"));
                }
                break;

            case "delcp":
                if (!player.hasPermission("parkour.admin")) {
                    player.sendMessage(CC.translate("&c权限不足！"));
                    return true;
                }
                if (args.length < 2) {
                    player.sendMessage(CC.translate("&c用法: /parkour delcp <编号>"));
                    return true;
                }
                try {
                    int id = Integer.parseInt(args[1]);
                    manager.deleteCheckpoint(id);
                    player.sendMessage(CC.translate("&a存档点 #" + id + " 已删除！"));
                } catch (NumberFormatException e) {
                    player.sendMessage(CC.translate("&c存档点编号必须是数字！"));
                }
                break;

            case "reload":
                if (!player.hasPermission("parkour.admin")) {
                    player.sendMessage(CC.translate("&c权限不足！"));
                    return true;
                }
                manager.loadLocationConfig();
                manager.loadHolograms();
                player.sendMessage(CC.translate("&a跑酷配置 & 全息重载完成！"));
                break;
            case "setrespawn":
                if (!player.hasPermission("parkour.admin")) {
                    player.sendMessage(CC.translate("&c权限不足！"));
                    return true;
                }
                manager.setRespawnLocation(player.getLocation());
                player.sendMessage(CC.translate("&a成功设置跑酷重生点！"));
                break;
            default:
                player.sendMessage(CC.translate("&c未知子指令！输入 /parkour 查看帮助"));
                break;
        }
        return true;
    }

    private void deletePlayerRecords(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(CC.translate("&c用法: /parkour delete <玩家名|UUID>"));
            return;
        }

        String input = args[1];
        UUID uuid;
        try {
            uuid = UUID.fromString(input);
        } catch (IllegalArgumentException ignored) {
            Player onlinePlayer = Bukkit.getPlayerExact(input);
            if (onlinePlayer != null) {
                uuid = onlinePlayer.getUniqueId();
            } else {
                OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(input);
                if (!offlinePlayer.hasPlayedBefore() && !offlinePlayer.isOnline()) {
                    sender.sendMessage(CC.translate("&c未找到玩家：&e" + input));
                    return;
                }
                uuid = offlinePlayer.getUniqueId();
            }
        }

        try {
            manager.deletePlayerRecords(uuid);
            sender.sendMessage(CC.translate("&a已删除玩家 &e" + input + " &a的全部跑酷记录！"));
        } catch (SQLException e) {
            sender.sendMessage(CC.translate("&c删除跑酷记录失败，请查看控制台日志！"));
            e.printStackTrace();
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(CC.translate("&6====== 大厅跑酷指令 ======"));
        sender.sendMessage(CC.translate("&e/parkour start &7- 开始跑酷"));
        sender.sendMessage(CC.translate("&e/parkour checkpoint &7- 传送至最近存档点"));
        sender.sendMessage(CC.translate("&e/parkour cancel &7- 退出跑酷"));

        if (sender.hasPermission("parkour.admin")) {
            sender.sendMessage(CC.translate("&9--------管理员配置--------"));
            sender.sendMessage(CC.translate("&e/parkour setstart &7- 将当前位置设为起点压力板"));
            sender.sendMessage(CC.translate("&e/parkour setrespawn &7- 设置跑酷重生点（重置传送位置）"));
            sender.sendMessage(CC.translate("&e/parkour setcp <数字> &7- 设置存档点"));
            sender.sendMessage(CC.translate("&e/parkour delcp <数字> &7- 删除存档点"));
            sender.sendMessage(CC.translate("&e/parkour delete <玩家名|UUID> &7- 删除玩家全部跑酷记录"));
            sender.sendMessage(CC.translate("&e/parkour reload &7- 重载配置与全息"));
        }
    }
}
