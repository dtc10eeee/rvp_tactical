package org.ywzj.rvp.tactical.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** 待发弹贴面姿态换算测试：法线 → (pitch, yaw)，并验证模型 +Y 经 Ry(-yaw)·Rx(pitch) 后与法线一致。 */
class DeployOrientationTest {

    /** 按 RVP 弹体渲染顺序复算模型本地 +Y 指向。 */
    private static double[] modelUp(DeployOrientation.PitchYaw pose) {
        double p = Math.toRadians(pose.pitch());
        double y = Math.toRadians(pose.yaw());
        // Rx(p): (0,1,0) -> (0, cos p, sin p)
        double x1 = 0.0D;
        double y1 = Math.cos(p);
        double z1 = Math.sin(p);
        // Ry(-y): x' = x cos y - z sin y; z' = x sin y + z cos y
        double x2 = x1 * Math.cos(y) - z1 * Math.sin(y);
        double y2 = y1;
        double z2 = x1 * Math.sin(y) + z1 * Math.cos(y);
        return new double[]{x2, y2, z2};
    }

    private static void assertNormal(double nx, double ny, double nz) {
        DeployOrientation.PitchYaw pose = DeployOrientation.forNormal(nx, ny, nz, 123.0F);
        double[] up = modelUp(pose);
        assertEquals(nx, up[0], 1.0E-4D, "x for normal " + nx + "," + ny + "," + nz);
        assertEquals(ny, up[1], 1.0E-4D, "y for normal " + nx + "," + ny + "," + nz);
        assertEquals(nz, up[2], 1.0E-4D, "z for normal " + nx + "," + ny + "," + nz);
    }

    @Test
    void groundNormalIsUpright() {
        DeployOrientation.PitchYaw pose = DeployOrientation.forNormal(0.0D, 1.0D, 0.0D, 37.0F);
        assertEquals(0.0F, pose.pitch(), 1.0E-3F);
        assertEquals(37.0F, pose.yaw(), 1.0E-3F);
    }

    @Test
    void ceilingNormalIsUpsideDown() {
        DeployOrientation.PitchYaw pose = DeployOrientation.forNormal(0.0D, -1.0D, 0.0D, 37.0F);
        assertEquals(180.0F, pose.pitch(), 1.0E-3F);
        assertEquals(37.0F, pose.yaw(), 1.0E-3F);
    }

    @Test
    void wallAndDiagonalNormalsAlignModelUp() {
        for (double[] n : new double[][]{
                {0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0},
                {0.6, 0.8, 0}, {0, 0.6, -0.8}, {-0.5, 0.5, 0.7071}, {0.3, -0.4, 0.866}
        }) {
            assertNormal(n[0], n[1], n[2]);
        }
    }

    @Test
    void zeroVectorFallsBackToUpright() {
        DeployOrientation.PitchYaw pose = DeployOrientation.forNormal(0.0D, 0.0D, 0.0D, 12.0F);
        assertEquals(0.0F, pose.pitch(), 1.0E-3F);
        assertEquals(12.0F, pose.yaw(), 1.0E-3F);
    }
}
