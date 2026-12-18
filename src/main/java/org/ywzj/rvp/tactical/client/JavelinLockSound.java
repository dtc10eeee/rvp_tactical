package org.ywzj.rvp.tactical.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.all.RVP_Sounds;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;

/** 标枪只管理自己的声音实例，不停止载具或其他玩家的同名音效。 */
final class JavelinLockSound {
    private static final ResourceLocation SEARCH = new ResourceLocation("rvp_gadget", "launcher_javelin_locking");
    private static final Cadence cadence = new Cadence();
    private static SimpleSoundInstance playing;

    private JavelinLockSound() {}

    static void tick(@Nullable LauncherSeeker.LockState state) {
        if (state == null) {
            stop();
            return;
        }
        if (cadence.advance(state.targetId(), state.dwellTicks(), state.requiredTicks(), state.locked())) {
            stopInstance();
            // 与 RVP_ClientSeekerTone 的射手端相同。被锁定的 IR_ALERT 属于另一条链路。
            var id = state.locked() ? RVP_Sounds.IR_TRACK_ALARM.get().getLocation() : SEARCH;
            playing = new SimpleSoundInstance(id, SoundSource.PLAYERS, 1F, 1F, SoundInstance.createUnseededRandom(),
                    state.locked(), 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
            Minecraft.getInstance().getSoundManager().play(playing);
        }
    }

    static void stop() {
        cadence.reset();
        stopInstance();
    }

    private static void stopInstance() {
        if (playing != null) {
            Minecraft.getInstance().getSoundManager().stop(playing);
            playing = null;
        }
    }

    /** MCHR 单兵锁定使用固定音高，倒计时归零后的下一刻再次发声。 */
    static final class Cadence {
        private int target = -1;
        private int remaining;
        private boolean tracking;

        void reset() {
            target = -1;
            remaining = 0;
            tracking = false;
        }

        boolean advance(int id, int dwell, int required, boolean locked) {
            if (target == id && tracking == locked) {
                if (tracking) return false;
                if (remaining > 0) {
                    remaining--;
                    return false;
                }
            }
            target = id;
            tracking = locked;
            remaining = Math.max(2, (int) (7 * (1.0 - (double) dwell / Math.max(1, required))));
            return true;
        }
    }
}
