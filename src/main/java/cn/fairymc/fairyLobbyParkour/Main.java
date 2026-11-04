package cn.fairymc.fairyLobbyParkour;

import cn.fairymc.fairyLobbyParkour.commands.ParkourCmd;
import cn.fairymc.fairyLobbyParkour.listeners.ParkourListener;
import cn.fairymc.fairyLobbyParkour.utils.MySQLManager;
import cn.fairymc.fairyLobbyParkour.utils.Papi;
import cn.fairymc.fairyLobbyParkour.utils.ParkourManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;

public class Main extends JavaPlugin {
    private static Main instance;
    private ParkourManager parkourManager;
    private MySQLManager mysqlManager;

    public MySQLManager getMysqlManager() {
        return mysqlManager;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        // 初始化MySQL
        if (getConfig().isConfigurationSection("mysql")) {
            mysqlManager = new MySQLManager(getConfig().getConfigurationSection("mysql"));
            // 连接池已经初始化，直接建表
            try {
                mysqlManager.createTables();
                getLogger().info("§aMySQL 连接池初始化成功");
            } catch (SQLException e) {
                getLogger().severe("§c数据库建表失败，插件终止");
                e.printStackTrace();
                getServer().getPluginManager().disablePlugin(this);
                return;
            }
        } else {
            getLogger().severe("§c未配置mysql节点！");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        new Papi(this).register();
        parkourManager = new ParkourManager(this);
        getServer().getPluginManager().registerEvents(new ParkourListener(), this);
        this.getCommand("parkour").setExecutor(new ParkourCmd(parkourManager));
        getLogger().info("§a大厅跑酷插件加载完成");
    }

    @Override
    public void onDisable() {
        if (mysqlManager != null) {
            mysqlManager.close();
        }
    }

    public static Main getInstance() {
        return instance;
    }

    public ParkourManager getParkourManager() {
        return parkourManager;
    }
}