package org.ywzj.rvp.tactical.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/**
 * 首期原生实体关联账本（仅服务端主线程读写）：只记录“哪件道具交给哪个 RVP 实体”，
 * 不保存实体引用，不接管上游运动、存档或结果。
 */
public final class DeliveryLedger {

    /**
     * 一条交接关联。
     *
     * @param operationId  服端递增操作号，用于去重与回执
     * @param owner        投放者 UUID
     * @param definitionId 道具定义 ID
     * @param instanceId   物品实例 UUID
     * @param entityId     RVP 原生实体 UUID
     * @param dimension    投放时所在维度
     * @param tick         投放时世界游戏刻
     * @param position     投放时所在方块位置，用于区块未加载时找回并移除该实体
     */
    public record DeliveryLink(long operationId, UUID owner, ResourceLocation definitionId,
                               UUID instanceId, UUID entityId, ResourceLocation dimension, long tick,
                               BlockPos position) {

        public DeliveryLink(long operationId, UUID owner, ResourceLocation definitionId,
                            UUID instanceId, UUID entityId, ResourceLocation dimension, long tick) {
            this(operationId, owner, definitionId, instanceId, entityId, dimension, tick, BlockPos.ZERO);
        }
    }

    private final Map<UUID, List<DeliveryLink>> byOwner = new HashMap<>();
    private long nextOperationId = 1;

    public synchronized long nextOperationId() {
        return nextOperationId++;
    }

    public synchronized void link(DeliveryLink link) {
        byOwner.computeIfAbsent(link.owner(), ignored -> new ArrayList<>()).add(link);
    }

    public synchronized List<DeliveryLink> linksOf(UUID owner) {
        return List.copyOf(byOwner.getOrDefault(owner, List.of()));
    }

    public synchronized List<DeliveryLink> linksOf(UUID owner, ResourceLocation dimension) {
        List<DeliveryLink> result = new ArrayList<>();
        for (DeliveryLink link : byOwner.getOrDefault(owner, List.of())) {
            if (link.dimension().equals(dimension)) {
                result.add(link);
            }
        }
        return List.copyOf(result);
    }

    /** 全部归属人的关联快照（按归属人插入顺序）。 */
    public synchronized List<DeliveryLink> allLinks() {
        List<DeliveryLink> result = new ArrayList<>();
        for (List<DeliveryLink> links : byOwner.values()) {
            result.addAll(links);
        }
        return List.copyOf(result);
    }

    public synchronized boolean isEmpty() {
        return byOwner.isEmpty();
    }

    public synchronized boolean unlink(UUID owner, UUID entityId) {
        List<DeliveryLink> links = byOwner.get(owner);
        if (links == null) {
            return false;
        }
        boolean removed = links.removeIf(link -> link.entityId().equals(entityId));
        if (links.isEmpty()) {
            byOwner.remove(owner);
        }
        return removed;
    }

    public synchronized int size() {
        int size = 0;
        for (List<DeliveryLink> links : byOwner.values()) {
            size += links.size();
        }
        return size;
    }

    public synchronized void clear() {
        byOwner.clear();
    }
}
