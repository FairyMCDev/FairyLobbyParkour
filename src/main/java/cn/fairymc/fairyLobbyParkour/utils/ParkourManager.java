package cn.fairymc.fairyLobbyParkour.utils;

import cn.fairymc.fairyLobbyParkour.Main;
import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ParkourManager {
    private static ParkourManager instance;
    private final Main plugin;

    // 玩家背包快照
    private final Map<UUID, org.bukkit.inventory.ItemStack[]> inventorySnapshot = new ConcurrentHashMap<>();
    // 玩家运行时状态
    private final Map<UUID, Long> startTime = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> currentCheckpoint = new ConcurrentHashMap<>();
    private final Map<UUID, Long> plateCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> operateCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, PacketHologram> playerStartHolograms = new ConcurrentHashMap<>();

    // 玩家个人最佳时间缓存（总榜 + 月度）
    private final Map<UUID, Long> personalBest = new ConcurrentHashMap<>();
    private final Map<UUID, Long> monthBest = new ConcurrentHashMap<>();

    // 榜单缓存
    private List<ParkourRecord> topCache = Collections.emptyList();
    private List<ParkourRecord> monthTopCache = Collections.emptyList();

    // 坐标配置
    private Location startPlateLoc;
    private Location respawnLoc;
    private final Map<Integer, Location> checkpoints = new HashMap<>();
    private final List<PacketHologram> checkpointHolograms = new ArrayList<>();
    private final Map<UUID, Long> lastCheckpointTime = new ConcurrentHashMap<>();

    public ParkourManager(Main plugin) {
        instance = this;
        this.plugin = plugin;
        loadLocationConfig();
        loadHolograms();
        registerPacketClickListener();
        // 持续收回其他插件直接授予的飞行能力。
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (UUID uuid : startTime.keySet()) {
                Player player = Bukkit.getPlayer(uuid);
                if (player != null) {
                    GadgetsMenuHook.unequipGadget(player);
                    enforceNoFlight(player);
                }
            }
        }, 1L, 1L);

        // 异步预加载全部记录，构建总榜+月度最佳缓存
        new Thread(() -> {
            MySQLManager db = Main.getInstance().getMysqlManager();

            // 总榜最佳
            List<ParkourRecord> allRecords = db.getAllRecords();
            personalBest.clear();
            for (ParkourRecord rec : allRecords) {
                personalBest.put(rec.getUuid(), rec.getTimeMs());
            }

            // 月度最佳
            List<ParkourRecord> monthRecords = db.getThisMonthRecords();
            monthBest.clear();
            for (ParkourRecord rec : monthRecords) {
                monthBest.put(rec.getUuid(), rec.getTimeMs());
            }

            refreshTopCache();
            refreshMonthTopCache();
            plugin.getLogger().info("§a跑酷【总榜+月度榜】缓存预加载完成");
        }).start();
    }

    public static ParkourManager getInstance() {
        return instance;
    }

    // 全息点击数据包监听
    private void registerPacketClickListener() {
        ProtocolLibrary.getProtocolManager().addPacketListener(new PacketAdapter(plugin, PacketType.Play.Client.USE_ENTITY) {
            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player player = event.getPlayer();
                int entityId = event.getPacket().getIntegers().read(0);
                boolean hitHologram = false;

                for (PacketHologram holo : checkpointHolograms) {
                    if (holo.getEntityIds().contains(entityId)) {
                        hitHologram = true;
                        break;
                    }
                }
                if (!hitHologram) {
                    PacketHologram startHolo = playerStartHolograms.get(player.getUniqueId());
                    if (startHolo != null && startHolo.getEntityIds().contains(entityId)) {
                        hitHologram = true;
                    }
                }
                if (hitHologram) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!isPlaying(player)) {
                            startParkour(player, false);
                        }
                    });
                }
            }
        });
    }

    // 读取坐标配置
    public void loadLocationConfig() {
        ConfigurationSection mainSection = plugin.getConfig().getConfigurationSection("parkour");
        if (mainSection == null) return;

        // 起点压力板
        ConfigurationSection startSec = mainSection.getConfigurationSection("start");
        if (startSec != null) {
            String worldName = startSec.getString("world");
            double x = startSec.getDouble("x");
            double y = startSec.getDouble("y");
            double z = startSec.getDouble("z");
            float pitch = (float) startSec.getDouble("pitch");
            float yaw = (float) startSec.getDouble("yaw");
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                startPlateLoc = new Location(world, x, y, z, yaw, pitch);
            } else {
                plugin.getLogger().warning("跑酷起点世界 [" + worldName + "] 未加载！");
            }
        }

        // 重生点
        ConfigurationSection respawnSec = mainSection.getConfigurationSection("respawn");
        if (respawnSec != null) {
            String worldName = respawnSec.getString("world");
            double x = respawnSec.getDouble("x");
            double y = respawnSec.getDouble("y");
            double z = respawnSec.getDouble("z");
            float pitch = (float) respawnSec.getDouble("pitch");
            float yaw = (float) respawnSec.getDouble("yaw");
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                respawnLoc = new Location(world, x, y, z, yaw, pitch);
            } else {
                plugin.getLogger().warning("跑酷重生点世界 [" + worldName + "] 未加载！");
            }
        }

        // 存档点
        checkpoints.clear();
        ConfigurationSection cpSection = mainSection.getConfigurationSection("checkpoints");
        if (cpSection != null) {
            for (String key : cpSection.getKeys(false)) {
                try {
                    int idx = Integer.parseInt(key);
                    ConfigurationSection cpSec = cpSection.getConfigurationSection(key);
                    if (cpSec == null) continue;
                    String worldName = cpSec.getString("world");
                    double x = cpSec.getDouble("x");
                    double y = cpSec.getDouble("y");
                    double z = cpSec.getDouble("z");
                    float pitch = (float) cpSec.getDouble("pitch");
                    float yaw = (float) cpSec.getDouble("yaw");
                    World world = Bukkit.getWorld(worldName);
                    if (world != null) {
                        checkpoints.put(idx, new Location(world, x, y, z, yaw, pitch));
                    } else {
                        plugin.getLogger().warning("存档点 #" + idx + " 世界 [" + worldName + "] 未加载！");
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    // 保存坐标配置
    public void saveLocationConfig() {
        ConfigurationSection mainSection;
        if (plugin.getConfig().isConfigurationSection("parkour")) {
            mainSection = plugin.getConfig().getConfigurationSection("parkour");
        } else {
            mainSection = plugin.getConfig().createSection("parkour");
        }

        // 起点
        if (startPlateLoc != null) {
            ConfigurationSection startSec = mainSection.createSection("start");
            startSec.set("world", startPlateLoc.getWorld().getName());
            startSec.set("x", startPlateLoc.getX());
            startSec.set("y", startPlateLoc.getY());
            startSec.set("z", startPlateLoc.getZ());
            startSec.set("pitch", startPlateLoc.getPitch());
            startSec.set("yaw", startPlateLoc.getYaw());
        }

        // 重生点
        if (respawnLoc != null) {
            ConfigurationSection respawnSec = mainSection.createSection("respawn");
            respawnSec.set("world", respawnLoc.getWorld().getName());
            respawnSec.set("x", respawnLoc.getX());
            respawnSec.set("y", respawnLoc.getY());
            respawnSec.set("z", respawnLoc.getZ());
            respawnSec.set("pitch", respawnLoc.getPitch());
            respawnSec.set("yaw", respawnLoc.getYaw());
        }

        mainSection.set("checkpoints", null);
        ConfigurationSection cpRoot = mainSection.createSection("checkpoints");
        for (Map.Entry<Integer, Location> entry : checkpoints.entrySet()) {
            int idx = entry.getKey();
            Location loc = entry.getValue();
            ConfigurationSection cpSec = cpRoot.createSection(String.valueOf(idx));
            cpSec.set("world", loc.getWorld().getName());
            cpSec.set("x", loc.getX());
            cpSec.set("y", loc.getY());
            cpSec.set("z", loc.getZ());
            cpSec.set("pitch", loc.getPitch());
            cpSec.set("yaw", loc.getYaw());
        }

        plugin.saveConfig();
        Bukkit.getScheduler().runTaskLater(plugin, this::loadHolograms, 20L);
    }

    // 重载全息
    public void loadHolograms() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            checkpointHolograms.forEach(h -> h.destroy(online));
            PacketHologram startHolo = playerStartHolograms.get(online.getUniqueId());
            if (startHolo != null) {
                startHolo.destroy(online);
                playerStartHolograms.remove(online.getUniqueId());
            }
        }
        checkpointHolograms.clear();

        // 存档点全息
        for (Map.Entry<Integer, Location> entry : checkpoints.entrySet()) {
            Location blockLoc = entry.getValue();
            Location holoPos = new Location(
                    blockLoc.getWorld(),
                    blockLoc.getBlockX() + 0.5,
                    blockLoc.getBlockY() + 1.5,
                    blockLoc.getBlockZ() + 0.5
            );
            List<String> lines = new ArrayList<>();
            int maxIndex = checkpoints.size();
            if (entry.getKey() == maxIndex) {
                lines.add("§e§l跑酷终点");
                lines.add("§c§l抵达完成");
            } else {
                lines.add("§e§l存档点");
                lines.add("§b#" + entry.getKey());
            }
            PacketHologram holo = new PacketHologram(holoPos, lines);
            checkpointHolograms.add(holo);
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            showPlayerHolograms(online);
        }
    }

    // 展示单个玩家全息
    public void showPlayerHolograms(Player player) {
        checkpointHolograms.forEach(h -> h.display(player));
        if (startPlateLoc == null) return;

        Location blockLoc = startPlateLoc;
        Location holoLoc = new Location(
                blockLoc.getWorld(),
                blockLoc.getBlockX() + 0.5,
                blockLoc.getBlockY() + 1.0,
                blockLoc.getBlockZ() + 0.5
        );
        List<String> text = new ArrayList<>();
        text.add("§f大厅跑酷");
        if (personalBest.containsKey(player.getUniqueId())) {
            text.add("§6最佳时间：" + formatTime(personalBest.get(player.getUniqueId())));
        }
        text.add("§a开始");

        PacketHologram oldHolo = playerStartHolograms.get(player.getUniqueId());
        if (oldHolo != null) {
            oldHolo.destroy(player);
        }
        PacketHologram newHolo = new PacketHologram(holoLoc, text);
        newHolo.display(player);
        playerStartHolograms.put(player.getUniqueId(), newHolo);
    }

    // 开始跑酷
    public void startParkour(Player player, boolean teleport) {
        if (isPlaying(player)) {
            resetParkour(player, teleport, true);
            return;
        }
        if (startPlateLoc == null) {
            player.sendMessage(CC.translate("&c跑酷起点未设置！"));
            return;
        }
        if (teleport) {
            player.teleport(respawnLoc != null ? respawnLoc : startPlateLoc);
        }
        player.closeInventory();
        GadgetsMenuHook.unequipGadget(player);
        resetPlayerStatus(player);
        long now = System.currentTimeMillis();
        startTime.put(player.getUniqueId(), now);
        currentCheckpoint.put(player.getUniqueId(), 0);
        lastCheckpointTime.put(player.getUniqueId(), now);
        inventorySnapshot.put(player.getUniqueId(), player.getInventory().getContents().clone());
        player.getInventory().clear();
        player.getInventory().setItem(3, new ItemBuilder(Material.HEAVY_WEIGHTED_PRESSURE_PLATE)
                .name("§a传送至存档点")
                .lore("§7右键回到最近存档点").build());
        player.getInventory().setItem(4, new ItemBuilder(Material.OAK_DOOR)
                .name("§a重置跑酷")
                .lore("§7回到起点重置计时").build());
        player.getInventory().setItem(5, new ItemBuilder(Material.RED_BED)
                .name("§c退出跑酷")
                .lore("§7结束本次挑战").build());
        player.setGameMode(GameMode.SURVIVAL);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.sendMessage(CC.translate("§a大厅跑酷挑战开始！"));
    }

    private void enforceNoFlight(Player player) {
        if (player.isFlying()) player.setFlying(false);
        if (player.getAllowFlight()) player.setAllowFlight(false);
    }

    private void restoreInventory(Player player) {
        UUID uuid = player.getUniqueId();
        if (inventorySnapshot.containsKey(uuid)) {
            player.getInventory().setContents(inventorySnapshot.get(uuid));
            inventorySnapshot.remove(uuid);
        }
    }

    // 重置跑酷
    public void resetParkour(Player player, boolean teleport, boolean sendMessage) {
        if (!isPlaying(player)) {
            player.sendMessage(CC.translate("&c你并未在跑酷中！"));
            return;
        }
        long now = System.currentTimeMillis();
        if (now - operateCooldown.getOrDefault(player.getUniqueId(), 0L) < 500) return;
        operateCooldown.put(player.getUniqueId(), now);

        if (teleport) {
            if (respawnLoc != null) {
                player.teleport(respawnLoc);
            } else if (startPlateLoc != null) {
                player.teleport(startPlateLoc);
                plugin.getLogger().warning("未设置跑酷重生点！正在使用起点压力板作为兜底！");
            }
        }
        startTime.put(player.getUniqueId(), now);
        currentCheckpoint.put(player.getUniqueId(), 0);
        lastCheckpointTime.put(player.getUniqueId(), now);

        if (sendMessage) {
            player.sendMessage(CC.translate("&a计时已重置！"));
        }
    }

    // 传送存档点
    public void warpCheckpoint(Player player) {
        if (!isPlaying(player)) return;
        long now = System.currentTimeMillis();
        if (now - operateCooldown.getOrDefault(player.getUniqueId(), 0L) < 500) return;
        operateCooldown.put(player.getUniqueId(), now);

        int cp = currentCheckpoint.get(player.getUniqueId());
        Location target;
        if (cp <= 0) {
            target = respawnLoc != null ? respawnLoc : startPlateLoc;
        } else {
            target = checkpoints.getOrDefault(cp, respawnLoc != null ? respawnLoc : startPlateLoc);
        }
        player.teleport(target);
        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1, 1);
    }

    // 取消跑酷
    public void cancelParkour(Player player, boolean silent) {
        UUID uuid = player.getUniqueId();
        startTime.remove(uuid);
        currentCheckpoint.remove(uuid);
        plateCooldown.remove(uuid);
        operateCooldown.remove(uuid);
        lastCheckpointTime.remove(uuid);

        restoreInventory(player);

        if (!silent) {
            player.sendMessage(CC.translate("&c已退出跑酷挑战"));
        }
        new BukkitRunnable() {
            @Override
            public void run() {
                if (player.isOnline()) showPlayerHolograms(player);
            }
        }.runTaskLater(plugin, 5);
    }

    // 抵达存档点
    public void reachCheckpoint(Player player, int index) throws SQLException {
        if (!isPlaying(player)) return;
        UUID uuid = player.getUniqueId();
        int current = currentCheckpoint.get(player.getUniqueId());
        if (index > current + 1) {
            player.sendMessage("§a你遗漏了存档点，请退回！");
            return;
        }

        if (index == current + 1) {
            currentCheckpoint.put(uuid, index);

            long now = System.currentTimeMillis();
            long segmentTime = now - lastCheckpointTime.get(uuid);

            Main.getInstance().getMysqlManager().upsertSegmentRecord(uuid, index, segmentTime);
            Long segBest = Main.getInstance().getMysqlManager().getSegmentBest(uuid, index);

            String actionBarMsg;
            if (segBest == null) {
                actionBarMsg = "§a到达存档点#" + index + " | §e新分段纪录 " + formatTime(segmentTime);
            } else if (segmentTime < segBest) {
                actionBarMsg = "§a到达存档点#" + index + " | §6§l刷新本段纪录！ " + formatTime(segmentTime);
            } else {
                actionBarMsg = "§a到达存档点#" + index + " | §7本段最快：" + formatTime(segBest) + " §f本次：" + formatTime(segmentTime);
            }
            player.sendActionBar(actionBarMsg);

            lastCheckpointTime.put(uuid, now);

            long totalTime = now - startTime.get(uuid);
            int maxCp = checkpoints.size();
            if (index == maxCp) {
                finishParkour(player, totalTime);
            } else {
                player.sendMessage(CC.translate("&a到达存档点 #" + index + " 累计用时：" + formatTime(totalTime)));
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 1);
            }
        }
    }

    // 完成跑酷终点
    private void finishParkour(Player player, long costMs) throws SQLException {
        cancelParkour(player, true);
        UUID uuid = player.getUniqueId();
        boolean newRecord = false;
        if (!personalBest.containsKey(uuid) || costMs < personalBest.get(uuid)) {
            personalBest.put(uuid, costMs);
            monthBest.put(uuid, costMs); // 同时更新月度最佳缓存
            newRecord = true;
            // 使用事务一次性写入总榜+月榜
            Main.getInstance().getMysqlManager().upsertAllRecords(uuid, costMs);
            refreshTopCache();
            refreshMonthTopCache();
        }
        String timeStr = formatTime(costMs);
        if (newRecord) {
            player.sendMessage(CC.translate("§a恭喜抵达终点！用时 §e" + timeStr + " §a，刷新个人记录！"));
        } else {
            player.sendMessage(CC.translate("§a抵达终点！用时 §e" + timeStr));
        }
        showPlayerHolograms(player);
    }

    // 压力板检测
    public void checkBlockPlate(Player player, Location blockLoc) {
        if (startPlateLoc == null) return;
        Material mat = blockLoc.getBlock().getType();

        boolean hitStartPlate = blockLoc.getWorld().equals(startPlateLoc.getWorld())
                && blockLoc.getBlockX() == startPlateLoc.getBlockX()
                && blockLoc.getBlockY() == startPlateLoc.getBlockY()
                && blockLoc.getBlockZ() == startPlateLoc.getBlockZ();

        if (hitStartPlate && mat == Material.LIGHT_WEIGHTED_PRESSURE_PLATE) {
            long now = System.currentTimeMillis();
            if (now - plateCooldown.getOrDefault(player.getUniqueId(), 0L) < 3000) return;
            plateCooldown.put(player.getUniqueId(), now);
            if (isPlaying(player)) {
                resetParkour(player, false, true);
            } else {
                startParkour(player, false);
            }
            return;
        }

        for (Map.Entry<Integer, Location> entry : checkpoints.entrySet()) {
            Location cpLoc = entry.getValue();
            boolean hitCpBlock = blockLoc.getWorld().equals(cpLoc.getWorld())
                    && blockLoc.getBlockX() == cpLoc.getBlockX()
                    && blockLoc.getBlockY() == cpLoc.getBlockY()
                    && blockLoc.getBlockZ() == cpLoc.getBlockZ();

            if (!hitCpBlock) continue;
            int maxIndex = checkpoints.size();
            boolean valid = false;
            if (entry.getKey() == maxIndex && mat == Material.LIGHT_WEIGHTED_PRESSURE_PLATE && isPlaying(player)) {
                valid = true;
            } else if (entry.getKey() != maxIndex && mat == Material.HEAVY_WEIGHTED_PRESSURE_PLATE && isPlaying(player)) {
                valid = true;
            }

            if (valid) {
                try {
                    reachCheckpoint(player, entry.getKey());
                } catch (SQLException e) {
                    player.sendMessage("§c数据保存失败，请联系管理员！");
                    e.printStackTrace();
                }
            }
        }
    }

    public boolean isPlaying(Player player) {
        return startTime.containsKey(player.getUniqueId());
    }

    private void resetPlayerStatus(Player player) {
        player.setHealth(20);
        player.setFoodLevel(20);
        player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
    }

    private String formatTime(long ms) {
        long min = (ms / 1000) / 60;
        long sec = (ms / 1000) % 60;
        long milli = ms % 1000;
        return String.format("%02d:%02d.%03d", min, sec, milli);
    }

    // ========== 管理员配置API ==========
    public void setStartLocation(Location loc) {
        World world = loc.getWorld();
        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        startPlateLoc = new Location(world, bx, by, bz, loc.getYaw(), loc.getPitch());
        saveLocationConfig();
    }

    public void setRespawnLocation(Location loc) {
        World world = loc.getWorld();
        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        respawnLoc = new Location(world, bx, by, bz, loc.getYaw(), loc.getPitch());
        saveLocationConfig();
    }

    public Location getRespawnLocation() {
        return respawnLoc;
    }

    public void setCheckpoint(int index, Location loc) {
        World world = loc.getWorld();
        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        Location blockLoc = new Location(world, bx, by, bz, loc.getYaw(), loc.getPitch());
        checkpoints.put(index, blockLoc);
        saveLocationConfig();
    }

    public void deleteCheckpoint(int index) {
        checkpoints.remove(index);
        saveLocationConfig();
    }

    // ========== 榜单缓存刷新与获取 ==========
    public void refreshTopCache() {
        List<ParkourRecord> list = Main.getInstance().getMysqlManager().getAllRecords();
        list.sort(Comparator.comparingLong(ParkourRecord::getTimeMs));
        this.topCache = list;
    }

    public void refreshMonthTopCache() {
        List<ParkourRecord> list = Main.getInstance().getMysqlManager().getThisMonthRecords();
        list.sort(Comparator.comparingLong(ParkourRecord::getTimeMs));
        this.monthTopCache = list;
    }

    public List<ParkourRecord> getTop10Records() {
        if (topCache.size() <= 10) {
            return new ArrayList<>(topCache);
        }
        return new ArrayList<>(topCache.subList(0, 10));
    }

    public List<ParkourRecord> getMonthTop10Records() {
        if (monthTopCache.size() <= 10) {
            return new ArrayList<>(monthTopCache);
        }
        return new ArrayList<>(monthTopCache.subList(0, 10));
    }

    // ========== 玩家数据加载 ==========
    public void loadBestTime(Player player) {
        Main plugin = Main.getInstance();
        // 异步加载总榜最佳
        new Thread(() -> {
            Long time = plugin.getMysqlManager().getBestTime(player.getUniqueId());
            boolean changed = false;
            if (time != null) {
                if (!personalBest.containsKey(player.getUniqueId()) || !personalBest.get(player.getUniqueId()).equals(time)) {
                    personalBest.put(player.getUniqueId(), time);
                    changed = true;
                }
            } else {
                if (personalBest.containsKey(player.getUniqueId())) {
                    personalBest.remove(player.getUniqueId());
                    changed = true;
                }
            }
            if (changed) {
                refreshTopCache();
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) showPlayerHolograms(player);
            });
        }).start();

        // 异步加载月度最佳
        new Thread(() -> {
            List<ParkourRecord> monthRecords = Main.getInstance().getMysqlManager().getThisMonthRecords();
            Long monthTime = monthRecords.stream()
                    .filter(r -> r.getUuid().equals(player.getUniqueId()))
                    .map(ParkourRecord::getTimeMs)
                    .findFirst().orElse(null);
            if (monthTime != null) {
                monthBest.put(player.getUniqueId(), monthTime);
            } else {
                monthBest.remove(player.getUniqueId());
            }
        }).start();
    }

    // 玩家退出清理
    public void cleanPlayer(UUID uuid) {
        startTime.remove(uuid);
        currentCheckpoint.remove(uuid);
        plateCooldown.remove(uuid);
        operateCooldown.remove(uuid);
        lastCheckpointTime.remove(uuid);
        inventorySnapshot.remove(uuid);

        PacketHologram holo = playerStartHolograms.remove(uuid);
        if (holo != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                holo.destroy(p);
            }
        }
    }

    /**
     * 删除玩家的全部跑酷记录，并同步清理相关缓存。
     */
    public void deletePlayerRecords(UUID uuid) throws SQLException {
        Player onlinePlayer = Bukkit.getPlayer(uuid);
        if (onlinePlayer != null && isPlaying(onlinePlayer)) {
            cancelParkour(onlinePlayer, true);
        }

        Main.getInstance().getMysqlManager().deletePlayerRecords(uuid);
        personalBest.remove(uuid);
        monthBest.remove(uuid);
        refreshTopCache();
        refreshMonthTopCache();

        if (onlinePlayer != null && onlinePlayer.isOnline()) {
            showPlayerHolograms(onlinePlayer);
        }
    }

    public Map<UUID, Long> getPersonalBestMap() {
        return Collections.unmodifiableMap(personalBest);
    }

    // 新增：获取玩家月度最佳时间
    public Long getMonthBest(UUID uuid) {
        return monthBest.get(uuid);
    }
}
