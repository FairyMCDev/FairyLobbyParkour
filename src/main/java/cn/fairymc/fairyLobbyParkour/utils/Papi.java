package cn.fairymc.fairyLobbyParkour.utils;

import cn.fairymc.fairyLobbyParkour.Main;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Papi extends PlaceholderExpansion {
    private final Main plugin;
    private final Map<UUID, String> nameCache = new ConcurrentHashMap<>();

    public Papi(Main plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String getAuthor() {
        return "Leruitou";
    }

    @Override
    public String getIdentifier() {
        return "parkour";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public String onPlaceholderRequest(Player player, String identifier) {
        if (player == null) return "-";
        ParkourManager manager = ParkourManager.getInstance();

        // ========== 全局总榜 ==========
        List<ParkourRecord> topList = manager.getTop10Records();
        // 名次名称 parkour_1
        if (identifier.matches("[1-9]|10")) {
            int rank = Integer.parseInt(identifier);
            if (rank > topList.size()) return "-";
            ParkourRecord rec = topList.get(rank - 1);
            return getCachedName(rec.getUuid());
        }
        // 名次用时 parkour_1_time
        if (identifier.matches("([1-9]|10)_time")) {
            String numStr = identifier.split("_")[0];
            int rank = Integer.parseInt(numStr);
            if (rank > topList.size()) return "-";
            ParkourRecord rec = topList.get(rank - 1);
            return formatTime(rec.getTimeMs());
        }
        // 名次前缀 parkour_1_prefix
        if (identifier.matches("([1-9]|10)_prefix")) {
            String numStr = identifier.split("_")[0];
            int rank = Integer.parseInt(numStr);
            if (rank > topList.size()) return "";
            ParkourRecord rec = topList.get(rank - 1);
            return LuckPermsUtil.getPrefix(rec.getUuid());
        }

        // ========== 本月榜单 ==========
        List<ParkourRecord> monthList = manager.getMonthTop10Records();
        if (identifier.startsWith("month_")) {
            String sub = identifier.substring("month_".length());
            // month_1
            if(sub.matches("[1-9]|10")){
                int rank = Integer.parseInt(sub);
                if(rank > monthList.size()) return "-";
                ParkourRecord rec = monthList.get(rank-1);
                return getCachedName(rec.getUuid());
            }
            // month_1_time
            if(sub.matches("([1-9]|10)_time")){
                String numStr = sub.split("_")[0];
                int rank = Integer.parseInt(numStr);
                if(rank > monthList.size()) return "-";
                ParkourRecord rec = monthList.get(rank-1);
                return formatTime(rec.getTimeMs());
            }
            // month_1_prefix
            if(sub.matches("([1-9]|10)_prefix")){
                String numStr = sub.split("_")[0];
                int rank = Integer.parseInt(numStr);
                if(rank > monthList.size()) return "";
                ParkourRecord rec = monthList.get(rank-1);
                return LuckPermsUtil.getPrefix(rec.getUuid());
            }
        }

        // 玩家自身全局最佳
        if ("best".equals(identifier)) {
            Long best = manager.getPersonalBestMap().get(player.getUniqueId());
            return best == null ? "-" : formatTime(best);
        }
        // 玩家本月最佳
        if ("month_best".equals(identifier)) {
            Long mb = manager.getMonthBest(player.getUniqueId());
            return mb == null ? "-" : formatTime(mb);
        }

        return null;
    }

    private String getCachedName(UUID uuid) {
        if (nameCache.containsKey(uuid)) {
            return nameCache.get(uuid);
        }
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        if (name == null || name.isBlank()) {
            name = "未知玩家";
        }
        nameCache.put(uuid, name);
        return name;
    }

    private String formatTime(long ms) {
        long min = (ms / 1000) / 60;
        long sec = (ms / 1000) % 60;
        long milli = ms % 1000;
        return String.format("%02d:%02d.%03d", min, sec, milli);
    }

    public void clearNameCache() {
        nameCache.clear();
    }
}
