package cn.fairymc.fairyLobbyParkour.utils;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class MySQLManager {
    private HikariDataSource dataSource;

    public MySQLManager(ConfigurationSection cfg) {
        HikariConfig config = new HikariConfig();

        config.setJdbcUrl(
                String.format("jdbc:mysql://%s:%d/%s?useSSL=false&serverTimezone=UTC",
                        cfg.getString("host", "127.0.0.1"),
                        cfg.getInt("port", 3306),
                        cfg.getString("database"))
        );
        config.setUsername(cfg.getString("user"));
        config.setPassword(cfg.getString("password"));

        // 连接池优化参数
        config.setMaximumPoolSize(10);
        config.setMinimumIdle(2);
        config.setIdleTimeout(30000);
        config.setConnectionTimeout(5000);
        config.setLeakDetectionThreshold(10000); // 10秒未释放告警

        this.dataSource = new HikariDataSource(config);
    }

    /**
     * 建表（插件启动时执行一次）
     */
    public void createTables() throws SQLException {
        // 使用事务一次性建表
        runTransaction(conn -> {
            String sqlAll = "CREATE TABLE IF NOT EXISTS parkour_record (" +
                    "uuid VARCHAR(40) PRIMARY KEY," +
                    "best_time BIGINT NOT NULL" +
                    ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;";
            String sqlMonth = "CREATE TABLE IF NOT EXISTS parkour_monthly_record (" +
                    "uuid VARCHAR(40) NOT NULL," +
                    "best_time BIGINT NOT NULL," +
                    "record_month INT NOT NULL," +
                    "PRIMARY KEY (uuid, record_month)" +
                    ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;";
            String sqlSegment = "CREATE TABLE IF NOT EXISTS parkour_segment_record (" +
                    "uuid VARCHAR(40) NOT NULL," +
                    "checkpoint_index INT NOT NULL," +
                    "best_time BIGINT NOT NULL," +
                    "PRIMARY KEY (uuid, checkpoint_index)" +
                    ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;";

            try (PreparedStatement st1 = conn.prepareStatement(sqlAll);
                 PreparedStatement st2 = conn.prepareStatement(sqlMonth);
                 PreparedStatement st3 = conn.prepareStatement(sqlSegment)) {
                st1.execute();
                st2.execute();
                st3.execute();
            }
        });
    }

    // ===================== 通用事务 =====================
    @FunctionalInterface
    private interface SqlConsumer {
        void accept(Connection conn) throws SQLException;
    }

    private void runTransaction(SqlConsumer consumer) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                consumer.accept(conn);
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    // ===================== 全局总榜 =====================
    public Long getBestTime(UUID uuid) {
        String sql = "SELECT best_time FROM parkour_record WHERE uuid=?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getLong("best_time");
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public void upsertBestTime(UUID uuid, long ms) throws SQLException {
        String sql = "INSERT INTO parkour_record(uuid,best_time) VALUES(?,?) " +
                "ON DUPLICATE KEY UPDATE best_time = LEAST(best_time, ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, ms);
            ps.setLong(3, ms);
            ps.executeUpdate();
        }
    }

    public List<ParkourRecord> getAllRecords() {
        List<ParkourRecord> list = new ArrayList<>();
        String sql = "SELECT uuid,best_time FROM parkour_record";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID uuid = UUID.fromString(rs.getString("uuid"));
                long time = rs.getLong("best_time");
                list.add(new ParkourRecord(uuid, time));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    // ===================== 月度榜单 =====================
    private int getCurrentMonthNum() {
        java.time.YearMonth ym = java.time.YearMonth.now();
        return ym.getYear() * 100 + ym.getMonthValue();
    }

    public List<ParkourRecord> getThisMonthRecords() {
        int month = getCurrentMonthNum();
        List<ParkourRecord> list = new ArrayList<>();
        String sql = "SELECT uuid,best_time FROM parkour_monthly_record WHERE record_month=?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, month);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                UUID uuid = UUID.fromString(rs.getString("uuid"));
                long time = rs.getLong("best_time");
                list.add(new ParkourRecord(uuid, time));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    /**
     * 写入总榜 + 月榜（事务）
     */
    public void upsertAllRecords(UUID uuid, long ms) throws SQLException {
        runTransaction(conn -> {
            // 总榜
            String sqlAll = "INSERT INTO parkour_record(uuid,best_time) VALUES(?,?) " +
                    "ON DUPLICATE KEY UPDATE best_time = LEAST(best_time, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sqlAll)) {
                ps.setString(1, uuid.toString());
                ps.setLong(2, ms);
                ps.setLong(3, ms);
                ps.executeUpdate();
            }

            // 月榜
            int month = getCurrentMonthNum();
            String sqlMonth = "INSERT INTO parkour_monthly_record(uuid,best_time,record_month) VALUES(?,?,?) " +
                    "ON DUPLICATE KEY UPDATE best_time = LEAST(best_time, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sqlMonth)) {
                ps.setString(1, uuid.toString());
                ps.setLong(2, ms);
                ps.setInt(3, month);
                ps.setLong(4, ms);
                ps.executeUpdate();
            }
        });
    }

    // ===================== 分段存档记录 =====================
    public Long getSegmentBest(UUID uuid, int cpIndex) {
        String sql = "SELECT best_time FROM parkour_segment_record WHERE uuid=? AND checkpoint_index=?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, cpIndex);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getLong("best_time");
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public void upsertSegmentRecord(UUID uuid, int cpIndex, long ms) throws SQLException {
        String sql = "INSERT INTO parkour_segment_record(uuid,checkpoint_index,best_time) VALUES(?,?,?) " +
                "ON DUPLICATE KEY UPDATE best_time = LEAST(best_time,?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, cpIndex);
            ps.setLong(3, ms);
            ps.setLong(4, ms);
            ps.executeUpdate();
        }
    }

    /**
     * 删除玩家的总榜、月榜和分段记录。
     */
    public void deletePlayerRecords(UUID uuid) throws SQLException {
        runTransaction(conn -> {
            String[] sqls = {
                    "DELETE FROM parkour_record WHERE uuid=?",
                    "DELETE FROM parkour_monthly_record WHERE uuid=?",
                    "DELETE FROM parkour_segment_record WHERE uuid=?"
            };
            for (String sql : sqls) {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                }
            }
        });
    }

    /**
     * 关闭连接池（插件卸载时调用）
     */
    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
