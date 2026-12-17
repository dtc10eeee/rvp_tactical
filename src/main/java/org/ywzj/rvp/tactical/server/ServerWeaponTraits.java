package org.ywzj.rvp.tactical.server;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.data.WeaponTraits;

/** 服务端当前一代武器层属性表（来自各武器 JSON 顶层 {@code tactical_data}），与道具目录同代发布。 */
public final class ServerWeaponTraits {

    private static volatile Map<ResourceLocation, WeaponTraits> traits = Map.of();

    private ServerWeaponTraits() {}

    public static void publish(Map<ResourceLocation, WeaponTraits> loaded) {
        traits = Map.copyOf(loaded);
    }

    public static WeaponTraits of(@Nullable ResourceLocation weaponId) {
        if (weaponId == null) {
            return WeaponTraits.NONE;
        }
        return traits.getOrDefault(weaponId, WeaponTraits.NONE);
    }

    public static Map<ResourceLocation, WeaponTraits> all() {
        return traits;
    }
}
