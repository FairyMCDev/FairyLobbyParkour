package cn.fairymc.fairyLobbyParkour.utils;

import java.util.UUID;

public class SegmentRecord {
    private final UUID uuid;
    private final int checkpointIndex; // 当前抵达的存档点序号（代表起点→该点分段）
    private final long timeMs;

    public SegmentRecord(UUID uuid, int checkpointIndex, long timeMs) {
        this.uuid = uuid;
        this.checkpointIndex = checkpointIndex;
        this.timeMs = timeMs;
    }

    public UUID getUuid() {
        return uuid;
    }

    public int getCheckpointIndex() {
        return checkpointIndex;
    }

    public long getTimeMs() {
        return timeMs;
    }
}