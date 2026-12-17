package org.ywzj.rvp.tactical.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.server.LauncherService;

/** 客户端发射器按键上行：左键发射、R 装填、X 切换模式。 */
public final class C2SLauncherAction {

    public enum Action {
        FIRE,
        RELOAD,
        SWITCH_MODE,
        HIP_FIRE
    }

    private final Action action;

    public C2SLauncherAction(Action action) {
        this.action = action;
    }

    public Action action() {
        return action;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeEnum(action);
    }

    public static C2SLauncherAction decode(FriendlyByteBuf buf) {
        return new C2SLauncherAction(buf.readEnum(Action.class));
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> LauncherService.INSTANCE.handleAction(player, action));
        }
        context.setPacketHandled(true);
    }
}
