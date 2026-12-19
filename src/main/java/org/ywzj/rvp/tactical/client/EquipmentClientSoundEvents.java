package org.ywzj.rvp.tactical.client;

import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.all.RVP_Sounds;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.vehicle.audio.VehicleSound;

/**
 * 战术道具的 C4/地雷是单兵炸弹，不沿用 RVP 载具炸弹的掠空/来袭音效：
 * RVP_BombEntity 在客户端无条件创建 whistle / incoming 音效，这里按音效所属实体过滤掉本模组的炸弹。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentClientSoundEvents {

    @Nullable
    private static final Field VEHICLE_SOUND_ENTITY_ID = resolveEntityIdField();

    private EquipmentClientSoundEvents() {}

    @Nullable
    private static Field resolveEntityIdField() {
        try {
            Field field = VehicleSound.class.getDeclaredField("entityId");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlaySound(PlaySoundEvent event) {
        if (VEHICLE_SOUND_ENTITY_ID == null) {
            return;
        }
        SoundInstance sound = event.getSound();
        if (!(sound instanceof VehicleSound)) {
            return;
        }
        ResourceLocation location = sound.getLocation();
        if (!location.equals(RVP_Sounds.BOMB_WHISTLE.get().getLocation())
                && !location.equals(RVP_Sounds.BOMBS_INCOMING.get().getLocation())) {
            return;
        }
        Integer entityId = soundEntityId(sound);
        if (entityId == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity entity = mc.level.getEntity(entityId);
        if (entity instanceof RVP_BombEntity bomb && bomb.getWeaponId() != null
                && TacticalEquipmentMod.MOD_ID.equals(bomb.getWeaponId().getNamespace())) {
            event.setSound(null);
        }
    }

    @Nullable
    private static Integer soundEntityId(SoundInstance sound) {
        try {
            return (Integer) VEHICLE_SOUND_ENTITY_ID.get(sound);
        } catch (IllegalAccessException | RuntimeException ignored) {
            return null;
        }
    }
}
