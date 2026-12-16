package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * 玩家道具使用冷却表：按 (玩家 UUID, 定义 ID) 记下次可用游戏刻，跨换槽共享；只在服务端主线程读写。
 */
public final class UseCooldown {

    private record Key(UUID player, ResourceLocation definitionId) {
    }

    private final Map<Key, Long> nextAvailable = new HashMap<>();

    public boolean ready(UUID player, ResourceLocation definitionId, long gameTime) {
        Long next = nextAvailable.get(new Key(player, definitionId));
        return next == null || gameTime >= next;
    }

    public long remaining(UUID player, ResourceLocation definitionId, long gameTime) {
        Long next = nextAvailable.get(new Key(player, definitionId));
        return next == null ? 0L : Math.max(0L, next - gameTime);
    }

    public void mark(UUID player, ResourceLocation definitionId, long gameTime, int cooldownTicks) {
        Key key = new Key(player, definitionId);
        if (cooldownTicks > 0) {
            nextAvailable.put(key, gameTime + cooldownTicks);
        } else {
            nextAvailable.remove(key);
        }
    }

    public void prune(long gameTime) {
        nextAvailable.entrySet().removeIf(entry -> entry.getValue() <= gameTime);
    }

    public void removePlayer(UUID player) {
        nextAvailable.keySet().removeIf(key -> key.player().equals(player));
    }

    public int size() {
        return nextAvailable.size();
    }

    public void clear() {
        nextAvailable.clear();
    }
}
