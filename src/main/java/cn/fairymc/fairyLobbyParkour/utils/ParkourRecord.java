package cn.fairymc.fairyLobbyParkour.utils;

import java.util.UUID;

// 榜单数据载体：存放uuid和用时，前缀由 PlaceholderAPI 实时获取
public class ParkourRecord {
    private final UUID uuid;
    private final long timeMs;

    public ParkourRecord(UUID uuid, long timeMs) {
        this.uuid = uuid;
        this.timeMs = timeMs;
    }

    public UUID getUuid() {
        return uuid;
    }

    public long getTimeMs() {
        return timeMs;
    }

}
