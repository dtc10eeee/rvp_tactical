package org.ywzj.rvp.tactical.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;

public final class TacticalNetwork {

    /** 新增腰射动作与回执，旧客户端无法解码，要求两端使用相同协议。 */
    private static final String PROTOCOL = "3";
    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(TacticalEquipmentMod.MOD_ID, "main"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(PROTOCOL::equals)
            .serverAcceptedVersions(PROTOCOL::equals)
            .simpleChannel();
    private static boolean initialized;

    private TacticalNetwork() {}

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        CHANNEL.messageBuilder(S2CEquipmentObbMap.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CEquipmentObbMap::encode)
                .decoder(S2CEquipmentObbMap::decode)
                .consumerMainThread(S2CEquipmentObbMap::handle)
                .add();
        CHANNEL.messageBuilder(C2SPlaceOnVehicle.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SPlaceOnVehicle::encode)
                .decoder(C2SPlaceOnVehicle::decode)
                .consumerMainThread(C2SPlaceOnVehicle::handle)
                .add();
        CHANNEL.messageBuilder(S2CEquipmentAttachment.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CEquipmentAttachment::encode)
                .decoder(S2CEquipmentAttachment::decode)
                .consumerMainThread(S2CEquipmentAttachment::handle)
                .add();
        CHANNEL.messageBuilder(C2SLauncherAction.class, 3, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SLauncherAction::encode)
                .decoder(C2SLauncherAction::decode)
                .consumerMainThread(C2SLauncherAction::handle)
                .add();
        CHANNEL.messageBuilder(S2CLauncherState.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CLauncherState::encode)
                .decoder(S2CLauncherState::decode)
                .consumerMainThread(S2CLauncherState::handle)
                .add();
        CHANNEL.messageBuilder(S2CLauncherCatalog.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CLauncherCatalog::encode)
                .decoder(S2CLauncherCatalog::decode)
                .consumerMainThread(S2CLauncherCatalog::handle)
                .add();
        CHANNEL.messageBuilder(S2CCounterBatteryMarkers.class, 6, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CCounterBatteryMarkers::encode)
                .decoder(S2CCounterBatteryMarkers::decode)
                .consumerMainThread(S2CCounterBatteryMarkers::handle)
                .add();
    }
}
