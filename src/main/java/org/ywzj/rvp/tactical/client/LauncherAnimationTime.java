package org.ywzj.rvp.tactical.client;

/** 展示时钟只负责采样，装填完成仍由服务端确认。 */
final class LauncherAnimationTime {
    private LauncherAnimationTime() {}

    /** 服务端时长以游戏刻计，模型关键帧与插入事件以原片秒数计。 */
    static double reloadFraction(double elapsed, int ticks) {
        return Math.min(1.0, Math.max(0.0, elapsed * 20.0 / Math.max(1, ticks)));
    }

    static double sample(double elapsed, double duration, boolean loop, int reloadTicks) {
        if (duration <= 0.0) return 0.0;
        if (reloadTicks > 0) return duration * reloadFraction(elapsed, reloadTicks);
        elapsed = Math.max(0.0, elapsed);
        return loop ? elapsed % duration : Math.min(elapsed, duration);
    }

    /** 提前松开或重新抬起时，从反向片段的相应相位继续。 */
    static double reverse(double elapsed, double fromLength, double toLength) {
        return fromLength <= 0 ? 0 : toLength * (1.0 - sample(elapsed, fromLength, false, 0) / fromLength);
    }
}
