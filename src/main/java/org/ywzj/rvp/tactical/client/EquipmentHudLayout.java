package org.ywzj.rvp.tactical.client;

/** 使用等比缩放后的 GUI 坐标，宽高基于同一视口换算，避免重复乘 GUI 倍数。 */
record EquipmentHudLayout(float x, float y, float scale) {
    /** 设计稿宽高。 */
    static final int WIDTH = 146;
    static final int HEIGHT = 36;

    static double zoomFov(double degrees, double zoom) {
        return 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(degrees) * .5) / zoom));
    }

    static EquipmentHudLayout fit(int width, int height) {
        float scale = Math.min(width / 854F, height / 480F);
        float margin = 10 * scale;
        float x = width - (WIDTH * scale + margin);
        // 原版快捷栏、副手和攻击指示器使用固定 GUI 单位。横向不足时整组上移。
        boolean beside = x >= width * .5F + 126;
        float bottom = height - margin - (beside ? 0 : 64);
        return new EquipmentHudLayout(x, Math.max(0, bottom - HEIGHT * scale), scale);
    }
}
