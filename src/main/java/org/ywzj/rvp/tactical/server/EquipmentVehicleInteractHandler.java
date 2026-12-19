package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.client.ClientVehiclePlacement;
import org.ywzj.rvp.tactical.item.EquipmentItem;
import org.ywzj.rvp.tactical.network.C2SPlaceOnVehicle;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 手持战术道具右键载具时的交互拦截：不判定上车/不打开载具交互，统一转为道具动作——
 * 投掷式（C4）直接投出；放置式（地雷）由客户端用饰品同款射线算出渲染网格命中点、法线与 HitBone 骨挂点
 * （{@link ClientVehiclePlacement}）发给服务端，服务端按该点生成并贴附到该载具（见 EquipmentService#useOnVehicleAt）；
 * 未收到有效命中点时退回服务端 OBB 采样。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentVehicleInteractHandler {

    /** 客户端命中包与交互事件的配对等待上限，单位 Tick。 */
    private static final long SURFACE_HINT_TTL_TICKS = 5L;
    /** 服务端接受客户端命中点的最大距离，单位格；防改包超远放置。 */
    private static final double MAX_SURFACE_DISTANCE = 10.0D;
    private static final double MAX_SURFACE_DISTANCE_SQ = MAX_SURFACE_DISTANCE * MAX_SURFACE_DISTANCE;

    private record SurfaceHint(C2SPlaceOnVehicle message, long gameTime) {}

    private record PendingInteraction(InteractionHand hand, int vehicleId, long gameTime) {}

    private static final Map<UUID, SurfaceHint> surfaceHints = new HashMap<>();
    private static final Map<UUID, PendingInteraction> pendingInteractions = new HashMap<>();

    private EquipmentVehicleInteractHandler() {}

    /** 停服/退图时丢弃未配对交互缓存。 */
    public static void clearRuntimeState() {
        surfaceHints.clear();
        pendingInteractions.clear();
    }

    /** 玩家离线时清掉尚未配对的命中缓存，避免重连后误用旧请求。 */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        surfaceHints.remove(id);
        pendingInteractions.remove(id);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        if (event.getEntity().isPassenger() || !(stack.getItem() instanceof EquipmentItem)) {
            return;
        }
        Entity root = resolveRoot(event.getTarget());
        if (!(root instanceof AbstractVehicle vehicle)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        if (event.getLevel().isClientSide()) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientVehiclePlacement.sendSurfaceHit(vehicle, event.getHand(), stack));
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!EquipmentService.INSTANCE.isPlaceableStack(stack)) {
            EquipmentService.INSTANCE.useOnVehicle(player, stack, vehicle);
            return;
        }
        long gameTime = ServerClock.now(player.serverLevel());
        SurfaceHint hint = surfaceHints.remove(player.getUUID());
        if (hint != null && hint.message().vehicleId() == vehicle.getId()
                && hint.message().hand() == event.getHand()
                && gameTime - hint.gameTime() <= SURFACE_HINT_TTL_TICKS) {
            applySurface(player, vehicle, hint.message());
            return;
        }
        pendingInteractions.put(player.getUUID(),
                new PendingInteraction(event.getHand(), vehicle.getId(), gameTime));
    }

    /** 客户端饰品同款射线命中包（由 {@link ClientVehiclePlacement} 发出）。 */
    public static void handleClientSurface(ServerPlayer player, C2SPlaceOnVehicle message) {
        if (player.isPassenger() || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        long gameTime = ServerClock.now(level);
        PendingInteraction pending = pendingInteractions.get(player.getUUID());
        if (pending != null && pending.vehicleId() == message.vehicleId()) {
            pendingInteractions.remove(player.getUUID());
            if (gameTime - pending.gameTime() > SURFACE_HINT_TTL_TICKS) {
                return;
            }
            AbstractVehicle vehicle = rootVehicle(level.getEntity(message.vehicleId()));
            if (vehicle == null) {
                return;
            }
            applySurface(player, vehicle, message);
            return;
        }
        surfaceHints.put(player.getUUID(), new SurfaceHint(message, gameTime));
    }

    /** 没有等来客户端命中包（或客户端射线未命中网格）时，超时退回服务端 OBB 采样。 */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (surfaceHints.isEmpty() && pendingInteractions.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        surfaceHints.entrySet().removeIf(entry -> now - entry.getValue().gameTime() > SURFACE_HINT_TTL_TICKS);
        if (pendingInteractions.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, PendingInteraction>> iterator = pendingInteractions.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, PendingInteraction> entry = iterator.next();
            PendingInteraction pending = entry.getValue();
            if (now - pending.gameTime() <= SURFACE_HINT_TTL_TICKS) {
                continue;
            }
            iterator.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            AbstractVehicle vehicle = rootVehicle(player.level().getEntity(pending.vehicleId()));
            if (vehicle == null) {
                continue;
            }
            ItemStack stack = player.getItemInHand(pending.hand());
            if (stack.getItem() instanceof EquipmentItem && EquipmentService.INSTANCE.isPlaceableStack(stack)) {
                EquipmentService.INSTANCE.useOnVehicle(player, stack, vehicle);
            }
        }
    }

    private static void applySurface(ServerPlayer player, AbstractVehicle vehicle, C2SPlaceOnVehicle message) {
        ItemStack stack = player.getItemInHand(message.hand());
        if (player.isPassenger() || !(stack.getItem() instanceof EquipmentItem)) {
            return;
        }
        boolean hasSurface = message.hasSurface() && message.hitPos() != null && message.normal() != null
                && player.getEyePosition().distanceToSqr(message.hitPos()) <= MAX_SURFACE_DISTANCE_SQ;
        if (hasSurface) {
            EquipmentService.SurfaceAttachment attachment = message.hasBoneAttachment()
                    ? new EquipmentService.SurfaceAttachment(message.baseBoneName(), message.offsetFromBone(),
                    message.selfXRot(), message.selfYRot(), message.selfZRot(), message.scale())
                    : null;
            EquipmentService.INSTANCE.useOnVehicleAt(player, stack, vehicle, message.hitPos(), message.normal(),
                    attachment);
            return;
        }
        EquipmentService.INSTANCE.useOnVehicle(player, stack, vehicle);
    }

    @Nullable
    private static AbstractVehicle rootVehicle(@Nullable Entity entity) {
        Entity root = resolveRoot(entity);
        return root instanceof AbstractVehicle vehicle ? vehicle : null;
    }

    @Nullable
    private static Entity resolveRoot(@Nullable Entity entity) {
        Entity current = entity;
        int guard = 0;
        while (current instanceof PartEntity<?> part && guard++ < 8) {
            current = part.getParent();
        }
        return current;
    }
}
