package cn.fairymc.fairyLobbyParkour.utils;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.user.User;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class LuckPermsUtil {
    private static LuckPerms lpApi;
    private static final Set<UUID> loadingUsers = ConcurrentHashMap.newKeySet();
    private static boolean available = false;

    static {
        try {
            lpApi = LuckPermsProvider.get();
            available = true;
            Bukkit.getLogger().info("[Parkour] LuckPerms API 加载成功");
        } catch (Exception e) {
            available = false;
            Bukkit.getLogger().severe("[Parkour] LuckPerms 获取失败，前缀功能禁用: " + e.getMessage());
        }
    }

    /**
     * 实时读取 LuckPerms 前缀。在线玩家直接读取当前缓存元数据；
     * 离线玩家仅在用户已加载时读取，未加载时异步加载供下次刷新使用。
     */
    public static String getPrefix(UUID uuid) {
        if (!available || lpApi == null) return "";

        try {
            Player onlinePlayer = Bukkit.getPlayer(uuid);
            if (onlinePlayer != null && onlinePlayer.isOnline()) {
                CachedMetaData meta = lpApi.getPlayerAdapter(Player.class).getMetaData(onlinePlayer);
                return meta.getPrefix() == null ? "" : meta.getPrefix();
            }

            User user = lpApi.getUserManager().getUser(uuid);
            if (user != null) {
                String prefix = user.getCachedData().getMetaData().getPrefix();
                return prefix == null ? "" : prefix;
            }

            if (loadingUsers.add(uuid)) {
                lpApi.getUserManager().loadUser(uuid).whenComplete((loaded, error) -> loadingUsers.remove(uuid));
            }
        } catch (Exception ignored) {
        }
        return "";
    }
}
