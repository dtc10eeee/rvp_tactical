package org.ywzj.rvp.tactical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** 渲染侧吸附的纯几何：最近点、三角法线、线段求交（不依赖客户端渲染环境）。 */
class ClientMeshSnapMathTest {

    /** 位于 z=0 平面、法线 +Z 的直角三角形。 */
    private static final float[] TRI = {
            0.0F, 0.0F, 0.0F,
            2.0F, 0.0F, 0.0F,
            0.0F, 2.0F, 0.0F
    };

    @Test
    void closestPointProjectsOntoFaceInterior() {
        Vec3 point = new Vec3(0.5D, 0.5D, 3.0D);
        Vec3 closest = ClientMeshSnap.closestPointOnTriangle(point, TRI, 0, 3, 6);
        assertEquals(0.5D, closest.x, 1.0E-9D);
        assertEquals(0.5D, closest.y, 1.0E-9D);
        assertEquals(0.0D, closest.z, 1.0E-9D);
    }

    @Test
    void closestPointClampsToVertexAndEdge() {
        Vec3 nearOrigin = ClientMeshSnap.closestPointOnTriangle(new Vec3(-1.0D, -1.0D, 0.0D), TRI, 0, 3, 6);
        assertEquals(0.0D, nearOrigin.x, 1.0E-9D);
        assertEquals(0.0D, nearOrigin.y, 1.0E-9D);

        Vec3 nearHypotenuse = ClientMeshSnap.closestPointOnTriangle(new Vec3(2.0D, 2.0D, 0.0D), TRI, 0, 3, 6);
        assertEquals(1.0D, nearHypotenuse.x, 1.0E-9D);
        assertEquals(1.0D, nearHypotenuse.y, 1.0E-9D);
        assertEquals(0.0D, nearHypotenuse.z, 1.0E-9D);
    }

    @Test
    void triangleNormalIsUnitAndDegenerateReturnsNull() {
        Vec3 normal = ClientMeshSnap.triangleNormal(TRI, 0, 3, 6);
        assertNotNull(normal);
        assertEquals(0.0D, normal.x, 1.0E-9D);
        assertEquals(0.0D, normal.y, 1.0E-9D);
        assertEquals(1.0D, normal.z, 1.0E-9D);
        assertEquals(1.0D, normal.length(), 1.0E-9D);

        float[] degenerate = {0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 2.0F, 2.0F, 2.0F};
        assertNull(ClientMeshSnap.triangleNormal(degenerate, 0, 3, 6));
    }

    @Test
    void segmentTriangleIntersectionReportsParameter() {
        // 从 z=2 沿 -Z 穿过三角形内部，命中点 (0.5, 0.5, 0) 位于起点到终点 50% 处。
        Vec3 start = new Vec3(0.5D, 0.5D, 2.0D);
        Vec3 delta = new Vec3(0.0D, 0.0D, -4.0D);
        double t = ClientMeshSnap.intersectTriangle(start, delta, TRI, 0, 3, 6);
        assertEquals(0.5D, t, 1.0E-9D);

        // 擦过三角形外侧的线段不应命中。
        Vec3 missStart = new Vec3(3.0D, 3.0D, 2.0D);
        assertTrue(ClientMeshSnap.intersectTriangle(missStart, delta, TRI, 0, 3, 6) < 0.0D);

        // 与三角形平行的线段不应命中。
        Vec3 parallelStart = new Vec3(0.5D, 0.5D, 1.0D);
        Vec3 parallelDelta = new Vec3(1.0D, 0.0D, 0.0D);
        assertTrue(ClientMeshSnap.intersectTriangle(parallelStart, parallelDelta, TRI, 0, 3, 6) < 0.0D);
    }
}
