package org.ywzj.rvp.tactical.client;

import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.data.EquipmentDisplay.Transform;

/** 第一人称疾跑叠加层。按水平位移推进步相，动画和双手共用一个刚体变换。 */
final class LauncherSprintMotion {
    private static final double TAU = Math.PI * 2;
    private static final double STRIDE_BLOCKS = 3.6;
    static final Offset REST = new Offset(0, 0, 0, 0, 0, 0);
    private double phase, previousPhase;
    private double blend, previousBlend;

    record Offset(double x, double y, double z, double pitch, double yaw, double roll) {}

    void reset() {
        phase = previousPhase = blend = previousBlend = 0;
    }

    void tick(boolean sprinting, boolean idle, double distance) {
        previousBlend = blend;
        previousPhase = phase;
        if (sprinting && idle && distance > 0.015) {
            blend = Math.min(1, blend + 0.2);
            // 限制位置校正造成的单刻跃迁。一个周期含左右两次落脚。
            phase += Math.min(distance, 0.38) * TAU / STRIDE_BLOCKS;
            if (phase >= TAU) {
                phase -= TAU;
                previousPhase -= TAU;
            }
        } else {
            // 自然停步用四刻。抬镜、发射、装填和收起用两刻退让给主动作。
            blend = Math.max(0, blend - (idle ? 0.25 : 0.5));
        }
    }

    Offset sample(EquipmentDisplay display, float partialTick) {
        if (blend == 0 && previousBlend == 0) return REST;
        Transform carry = display.transforms().get("first_person_sprint");
        Transform stride = display.transforms().get("first_person_stride");
        if (carry == null || stride == null || carry.translation() == null || carry.rotation() == null
                || stride.translation() == null || stride.rotation() == null) return REST;

        double t = Math.min(1, Math.max(0, partialTick));
        double weight = previousBlend + (blend - previousBlend) * t;
        weight = weight * weight * (3 - 2 * weight);
        double a = previousPhase + (phase - previousPhase) * t;
        double step = 2 * a;
        // 横摆每跨一步换向，落脚时下沉快、回弹慢。筒口的俯仰稍滞后于手部。
        double sway = Math.sin(a);
        double bounce = -0.80 * Math.cos(step) - 0.20 * Math.cos(2 * step - 0.55);
        var p = carry.translation();
        var r = carry.rotation();
        var dp = stride.translation();
        var dr = stride.rotation();
        return new Offset(
                weight * (p.x() + dp.x() * sway),
                weight * (p.y() + dp.y() * bounce),
                weight * (p.z() + dp.z() * Math.sin(step - 0.45)),
                weight * (r.x() - dr.x() * Math.cos(step - 0.65)),
                weight * (r.y() + dr.y() * Math.sin(a - 0.52)),
                weight * (r.z() + dr.z() * Math.sin(a + 0.38)));
    }
}
