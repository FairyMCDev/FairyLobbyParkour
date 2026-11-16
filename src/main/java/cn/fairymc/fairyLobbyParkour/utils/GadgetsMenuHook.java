package cn.fairymc.fairyLobbyParkour.utils;

import com.yapzhenyie.GadgetsMenu.GadgetsMenu;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Optional integration: remove gadgets and their registered activation listeners. */
public final class GadgetsMenuHook {
    private GadgetsMenuHook() {}

    public static void unequipGadget(Player player) {
        if (!Bukkit.getPluginManager().isPluginEnabled("GadgetsMenu")) return;
        var manager = GadgetsMenu.getPlayerManager(player);
        if (manager != null && (manager.getCurrentGadget() != null || manager.getEquippedGadget() != null)) {
            manager.unequipGadget();
        }
    }
}
