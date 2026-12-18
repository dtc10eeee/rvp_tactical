package org.ywzj.rvp.tactical.server;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.iff.api.RVP_EnumIffRelation;
import org.ywzj.rvp.iff.api.RVP_IffApi;
import org.ywzj.rvp.iff.api.RVP_IffIdentity;
import org.ywzj.rvp.tactical.entity.PlacedDeviceEntity;

/**
 * 自管设备阵营判定：优先使用 RVP IFF 的服务端权威关系（放置者在线的对局），
 * 放置者离线或独立环境回退到放置时记录的队伍/阵营名，供哨戒机枪、运动传感器、反炮兵雷达与危险标记共享。
 */
public final class DeviceFactions {

    private DeviceFactions() {}

    @Nullable
    public static ServerPlayer ownerPlayer(PlacedDeviceEntity device) {
        MinecraftServer server = device.level().getServer();
        if (server == null || device.getOwnerUuid() == null) {
            return null;
        }
        return server.getPlayerList().getPlayer(device.getOwnerUuid());
    }

    /** 记录放置者所属阵营标识：优先 RVP IFF 阵营名，其次原版记分板队伍名。 */
    @Nullable
    public static String resolveOwnerTag(ServerPlayer owner) {
        RVP_IffIdentity identity = RVP_IffApi.identityOf(owner);
        if (identity != null && identity.known()) {
            return identity.faction();
        }
        return owner.getTeam() == null ? null : owner.getTeam().getName();
    }

    /** 是否与放置者同阵营（OWN/FRIENDLY）。 */
    public static boolean isSameFaction(PlacedDeviceEntity device, Entity other) {
        if (other == null) {
            return false;
        }
        ServerPlayer owner = ownerPlayer(device);
        if (owner != null) {
            if (owner == other) {
                return true;
            }
            RVP_EnumIffRelation relation = RVP_IffApi.relation(owner, other);
            return relation == RVP_EnumIffRelation.OWN || relation == RVP_EnumIffRelation.FRIENDLY;
        }
        return isSameFactionByTag(other, device.getOwnerTag());
    }

    /** 是否敌对（仅明确 HOSTILE）；放置者离线时按队伍名不等且目标有队伍视为敌对。 */
    public static boolean isHostile(PlacedDeviceEntity device, Entity other) {
        if (other == null) {
            return false;
        }
        ServerPlayer owner = ownerPlayer(device);
        if (owner != null) {
            return owner != other && RVP_IffApi.relation(owner, other) == RVP_EnumIffRelation.HOSTILE;
        }
        String tag = device.getOwnerTag();
        if (tag != null && other.getTeam() != null) {
            return !tag.equals(other.getTeam().getName());
        }
        return false;
    }

    /** 反炮兵雷达的“非同阵营”目标：与放置者不同阵营即视为可监视目标。 */
    public static boolean isNonFriendly(PlacedDeviceEntity device, Entity other) {
        return other != null && other != device && !isSameFaction(device, other);
    }

    /** 标记/提醒是否对观察者可见：放置者本人或与放置者同阵营的玩家。 */
    public static boolean isMarkerVisibleTo(ServerPlayer viewer, @Nullable java.util.UUID ownerId,
                                             @Nullable String ownerTag) {
        if (viewer == null || ownerId == null) {
            return false;
        }
        if (viewer.getUUID().equals(ownerId)) {
            return true;
        }
        ServerPlayer owner = viewer.server.getPlayerList().getPlayer(ownerId);
        if (owner != null) {
            RVP_EnumIffRelation relation = RVP_IffApi.relation(owner, viewer);
            return relation == RVP_EnumIffRelation.OWN || relation == RVP_EnumIffRelation.FRIENDLY;
        }
        return isSameFactionByTag(viewer, ownerTag);
    }

    private static boolean isSameFactionByTag(Entity other, @Nullable String ownerTag) {
        if (ownerTag == null) {
            return false;
        }
        RVP_IffIdentity identity = other instanceof ServerPlayer player ? RVP_IffApi.identityOf(player) : null;
        if (identity != null && identity.known()) {
            return ownerTag.equals(identity.faction());
        }
        return other.getTeam() != null && ownerTag.equals(other.getTeam().getName());
    }

    /** 发射器弹体是否对设备友方：发射者本人或同阵营玩家/载具乘员。 */
    public static boolean isFriendlyProjectileOwner(PlacedDeviceEntity device, @Nullable Entity shooter) {
        if (shooter == null) {
            return false;
        }
        if (shooter == device) {
            return true;
        }
        ServerPlayer owner = ownerPlayer(device);
        if (owner != null) {
            if (shooter == owner) {
                return true;
            }
            if (shooter instanceof net.minecraft.world.entity.LivingEntity living) {
                RVP_EnumIffRelation relation = RVP_IffApi.relation(owner, living);
                return relation == RVP_EnumIffRelation.OWN || relation == RVP_EnumIffRelation.FRIENDLY;
            }
            if (shooter instanceof org.ywzj.vehicle.entity.vehicle.AbstractVehicle vehicle) {
                Player driver = vehicle.getDriver() instanceof Player p ? p : null;
                RVP_EnumIffRelation relation = RVP_IffApi.relation(owner, driver != null ? driver : vehicle);
                return relation == RVP_EnumIffRelation.OWN || relation == RVP_EnumIffRelation.FRIENDLY;
            }
        }
        return false;
    }
}
