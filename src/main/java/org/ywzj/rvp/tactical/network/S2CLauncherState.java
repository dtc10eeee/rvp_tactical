package org.ywzj.rvp.tactical.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.LauncherClientState;

/** 服务端同步发射器状态与动画触发：装填/发射/切换模式/全量状态。 */
public final class S2CLauncherState {

    public enum Kind {
        SYNC,
        FIRE,
        RELOAD_START,
        RELOAD_DONE,
        MODE_CHANGED,
        HIP_FIRE
    }

    private final Kind kind;
    private final int holderEntityId;
    /** 操作目标所在的玩家物品槽位（主手 hotbar 选中槽或 40 副手）；客户端只更新该槽位上的发射器状态。 */
    private final int slot;
    private final ResourceLocation definitionId;
    private final boolean loaded;
    private final String mode;
    private final int reloadTicks;
    /** RELOAD_START 时服务端已进行的装填刻数，供重复按 R 或切回武器后恢复动画相位。 */
    private final int reloadElapsedTicks;

    public S2CLauncherState(Kind kind, int holderEntityId, int slot, ResourceLocation definitionId,
                            boolean loaded, String mode, int reloadTicks) {
        this(kind, holderEntityId, slot, definitionId, loaded, mode, reloadTicks, 0);
    }

    public S2CLauncherState(Kind kind, int holderEntityId, int slot, ResourceLocation definitionId,
                            boolean loaded, String mode, int reloadTicks, int reloadElapsedTicks) {
        this.kind = kind;
        this.holderEntityId = holderEntityId;
        this.slot = slot;
        this.definitionId = definitionId;
        this.loaded = loaded;
        this.mode = mode;
        this.reloadTicks = reloadTicks;
        this.reloadElapsedTicks = reloadElapsedTicks;
    }

    public Kind kind() {
        return kind;
    }

    public int holderEntityId() {
        return holderEntityId;
    }

    public int slot() {
        return slot;
    }

    public ResourceLocation definitionId() {
        return definitionId;
    }

    public boolean loaded() {
        return loaded;
    }

    public String mode() {
        return mode;
    }

    public int reloadTicks() {
        return reloadTicks;
    }

    public int reloadElapsedTicks() {
        return reloadElapsedTicks;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeEnum(kind);
        buf.writeVarInt(holderEntityId);
        buf.writeVarInt(slot);
        buf.writeResourceLocation(definitionId);
        buf.writeBoolean(loaded);
        buf.writeUtf(mode == null ? "" : mode);
        buf.writeVarInt(reloadTicks);
        buf.writeVarInt(reloadElapsedTicks);
    }

    public static S2CLauncherState decode(FriendlyByteBuf buf) {
        return new S2CLauncherState(buf.readEnum(Kind.class), buf.readVarInt(), buf.readVarInt(),
                buf.readResourceLocation(), buf.readBoolean(), buf.readUtf(), buf.readVarInt(),
                buf.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> LauncherClientState.onServerState(this)));
        context.setPacketHandled(true);
    }
}
