package org.ywzj.rvp.tactical.server;

/**
 * 已部署弹体姿态换算：给定贴附面朝外法线（单位向量，方向为从方块/载具表面指向空气一侧），
 * 计算让模型本地 +Y（模型底面朝上方向）对齐法线所需的实体俯仰/偏航（与 RVP 渲染的
 * Ry(-yaw)·Rx(pitch) 变换约定一致）。
 */
public final class DeployOrientation {

    public record PitchYaw(float pitch, float yaw) {
    }

    private DeployOrientation() {}

    public static PitchYaw forNormal(double nx, double ny, double nz, float fallbackYaw) {
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (!(length > 1.0E-9D) || !Double.isFinite(length)) {
            return new PitchYaw(0.0F, fallbackYaw);
        }
        nx /= length;
        ny /= length;
        nz /= length;
        double clampedNy = Math.max(-1.0D, Math.min(1.0D, ny));
        float pitch = (float) Math.toDegrees(Math.acos(clampedNy));
        double horizontal = Math.sqrt(Math.max(0.0D, 1.0D - clampedNy * clampedNy));
        float yaw = horizontal > 1.0E-4D
                ? (float) Math.toDegrees(Math.atan2(-nx, nz))
                : fallbackYaw;
        return new PitchYaw(pitch, yaw);
    }
}
