package org.ywzj.rvp.tactical.client;

/** CLU 面板以镜窗中心为原点，灯位和锁定框使用同一个等比缩放的设计画布。 */
final class CluLayout {
    /** 面板设计尺寸，包含指示灯外沿。 */
    static final int WIDTH = 1000, HEIGHT = 900;
    /** 实际透景区域的半宽和半高，留出圆角与柔边。 */
    static final int HALF_W = 312, HALF_H = 255;
    /** 锁框规格以半窗高 120 的设计单位配置。 */
    static final double UNIT = HALF_H / 120.0;
    /** 昼间图集、发光图集共用相同的灯位，坐标均取图标中心。 */
    enum Lamp {
        DAY(312, 283, -267, -361), WIDE(445, 283, -89, -361),
        NARROW(578, 283, 89, -361), SEEK(711, 283, 267, -361),
        NIGHT(197, 402, -416, -174), CLU(197, 512, -416, 0), CLU_POWER(197, 622, -416, 174),
        TOP(826, 402, 416, -174), DIRECT(826, 512, 416, 0), FILTER(826, 622, 416, 174),
        BCU(312, 740, -267, 334), HANG(445, 740, -89, 366),
        MISSILE(578, 740, 89, 366), EMPTY(711, 740, 267, 334);

        /** 图集像素坐标与画布坐标。 */
        final int u, v, x, y;
        Lamp(int u, int v, int x, int y) {
            this.u = u;
            this.v = v;
            this.x = x;
            this.y = y;
        }
    }

    private CluLayout() {}

    static float scale(int width, int height) {
        return Math.min(width / (float) WIDTH, height / (float) HEIGHT);
    }

    /** 至少覆盖一个物理像素，GUI 缩放不会放粗线条。 */
    static double stroke(int configuredWidth, int pixelWidth, int pixelHeight) {
        return Math.max(1.0 / scale(pixelWidth, pixelHeight), configuredWidth * 0.58);
    }

    /** 镜内线框的中心和半尺寸，单位为画布像素。 */
    record Frame(double x, double y, double halfWidth, double halfHeight) {}

    static Frame frame(double x, double y, double projectedW, double projectedH, double progress,
                       double minW, double minH, double maxW, double maxH) {
        double remaining = 1.0 - Math.max(0, Math.min(1, progress));
        double w = extent(projectedW, minW, maxW, remaining, HALF_W);
        double h = extent(projectedH, minH, maxH, remaining, HALF_H);
        // 靠近窗沿时先压缩外框，尽可能保持十字线和投影点对齐。
        double cx = clamp(x, HALF_W - Math.min(w, minW * UNIT) - 5);
        double cy = clamp(y, HALF_H - Math.min(h, minH * UNIT) - 5);
        return new Frame(cx, cy, Math.min(w, HALF_W - Math.abs(cx) - 5),
                Math.min(h, HALF_H - Math.abs(cy) - 5));
    }

    private static double extent(double projected, double min, double max, double remain, double limit) {
        double target = Math.min(max * UNIT, Math.max(min * UNIT, projected));
        return Math.min(limit - 6, target + (max * UNIT - target) * remain);
    }

    private static double clamp(double x, double bound) {
        return Math.max(-bound, Math.min(x, bound));
    }
}
