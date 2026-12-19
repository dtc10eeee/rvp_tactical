package org.ywzj.rvp.tactical.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import org.ywzj.rvp.all.RVP_Sounds;

/** 标枪与毒刺锁定完成后的循环音：与 RVP_ClientSeekerTone 的射手端一致，使用 RVP IR_TRACK_ALARM。 */
final class StingerLockSound {

    private static SimpleSoundInstance playing;

    private StingerLockSound() {}

    static void tick(boolean seeking) {
        if (!seeking) {
            stop();
            return;
        }
        if (playing != null) {
            return;
        }
        ResourceLocation id = RVP_Sounds.IR_TRACK_ALARM.get().getLocation();
        playing = new SimpleSoundInstance(id, SoundSource.PLAYERS, 1.0F, 1.0F, SoundInstance.createUnseededRandom(),
                true, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        Minecraft.getInstance().getSoundManager().play(playing);
    }

    static void stop() {
        if (playing != null) {
            Minecraft.getInstance().getSoundManager().stop(playing);
            playing = null;
        }
    }
}
