package cn.fairymc.fairyLobbyParkour.listeners;


import cn.fairymc.fairyLobbyParkour.utils.CC;
import cn.fairymc.fairyLobbyParkour.utils.ParkourManager;
import cn.fairymc.fairyLobbyParkour.utils.GadgetsMenuHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;

import java.util.Locale;

public class ParkourListener implements Listener {

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        ParkourManager manager = ParkourManager.getInstance();
        manager.loadBestTime(player);
        manager.showPlayerHolograms(player);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        ParkourManager mgr = ParkourManager.getInstance();
        if (mgr.isPlaying(player)) {
            mgr.cancelParkour(player, true);
        } else {
            mgr.cleanPlayer(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (ParkourManager.getInstance().isPlaying(player)) {
            GadgetsMenuHook.unequipGadget(player);
        }

        // 【核心】踩踏压力板原生事件
        if (event.getAction() == Action.PHYSICAL && event.getClickedBlock() != null) {
            ParkourManager.getInstance().checkBlockPlate(player, event.getClickedBlock().getLocation());
            return;
        }

        // 跑酷手持道具右键逻辑
        if (!ParkourManager.getInstance().isPlaying(player)) return;
        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            int slot = player.getInventory().getHeldItemSlot();
            switch (slot) {
                case 3:
                    event.setCancelled(true);
                    ParkourManager.getInstance().warpCheckpoint(player);
                    break;
                case 4:
                    event.setCancelled(true);
                    ParkourManager.getInstance().resetParkour(player, true, true);
                    break;
                case 5:
                    event.setCancelled(true);
                    ParkourManager.getInstance().cancelParkour(player, false);
                    break;
            }
        }
    }

    /**
     * 跑酷期间只允许使用 /parkour 指令，防止通过 /fly 等外部指令开启飞行。
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!ParkourManager.getInstance().isPlaying(player)) return;

        String message = event.getMessage().trim();
        String command = message.startsWith("/") ? message.substring(1) : message;
        String label = command.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        if ("parkour".equals(label) || "fairylobbyparkour:parkour".equals(label)) return;

        event.setCancelled(true);
        player.sendMessage(CC.translate("&c跑酷过程中只能使用 /parkour 指令，请使用红色床退出跑酷！"));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (!ParkourManager.getInstance().isPlaying(player)) return;

        if (event.isFlying()) {
            event.setCancelled(true);
        }
        player.setAllowFlight(false);
        player.setFlying(false);
    }
}
