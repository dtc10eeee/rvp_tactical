package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedGeometryChunk;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedVertexData;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.ywzj.rvp.client.decoration.RVP_DecorationMeshRaycast;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import org.ywzj.vehicle.util.VectorUtil;

/**
 * 投掷道具贴上载具后的客户端渲染侧吸附：服务端只做 OBB 命中并提供宿主局部空间的命中提示，
 * 这里在宿主烘焙渲染网格上求真实附着点——
 * <ul>
 *   <li>先沿飞行来向做饰品同款 mesh 射线，命中迎面第一个可见三角面（与放置式地雷取点同口径）；</li>
 *   <li>来向射线未命中时，在 OBB 命中点附近找最近的外向可见三角面并做遮挡检查，取最开阔的附着点。</li>
 * </ul>
 * 结果格式与饰品/放置式地雷的 HitBone 完全一致（骨名 + 骨局部偏移 + 局部法线旋转）。
 */
public final class ClientMeshSnap {
    /** 来向射线在 OBB 命中点前后的延伸长度，单位格；覆盖网格突出 OBB 或内缩在 OBB 内的情况。 */
    private static final double RAY_BACK = 1.5D;
    private static final double RAY_FORWARD = 2.5D;
    /** 遮挡检测的线段长度下限与终点前余量，单位格。 */
    private static final double VISIBILITY_MIN_LENGTH = 0.05D;
    private static final double VISIBILITY_END_MARGIN = 0.03D;
    /** 最近点候选里最多做遮挡检查的个数，全部被挡时退回最近的外向候选。 */
    private static final int MAX_VISIBILITY_CHECKS = 24;
    /** 重心坐标与线段参数的浮点容差，单位无（比例）；用于边界上的三角形命中。 */
    private static final double BARY_EPSILON = 1.0E-7D;
    /** 行列式绝对值下限，无单位；低于按射线与三角形平行处理。 */
    private static final double DET_EPSILON = 1.0E-10D;
    private static final Vec3 DECORATION_FORWARD = new Vec3(0.0D, 0.0D, 1.0D);

    private record VisibleChunk(BakedVertexData data, int boneIndex, String boneName,
                                Matrix4f bindToModel, Matrix4f modelToBind) {
    }

    private record Candidate(double distanceSq, int chunkIndex, int base, Vec3 bindPoint,
                             Vec3 bindNormal, Vec3 worldPoint) {
    }

    private ClientMeshSnap() {}

    /** 按宿主局部空间的 OBB 命中提示解析饰品同款骨挂点；宿主模型/网格不可用或求点失败返回 null。 */
    @Nullable
    public static VectorUtil.HitBone find(AbstractVehicle vehicle, ClientEquipmentAttachments.SnapHint hint) {
        if (vehicle == null || hint == null) {
            return null;
        }
        BakedModelInstance modelInstance = vehicle.getVehicleModelInstance();
        if (modelInstance == null) {
            return null;
        }
        BakedBedrockModel model = modelInstance.baseModel();
        if (model == null) {
            return null;
        }
        // 与 RVP_DecorationMeshRaycast 同口径换算宿主当前姿态下的世界点与来向。
        Quaternionf vehicleRotation = vehicle.rotYXZ();
        Vector3f root = vehicle.centerOffset.toVector3f();
        Vector3f rotatedRoot = new Vector3f(root).rotate(vehicleRotation);
        Vec3 vehicleOrigin = vehicle.position().add(
                root.x - rotatedRoot.x, root.y - rotatedRoot.y, root.z - rotatedRoot.z);
        Vector3f worldPosVec = hint.localPos().toVector3f();
        vehicleRotation.transform(worldPosVec);
        Vec3 worldPos = vehicleOrigin.add(worldPosVec.x, worldPosVec.y, worldPosVec.z);
        Vector3f worldApproachVec = hint.localApproach().toVector3f();
        if (worldApproachVec.lengthSquared() < 1.0E-10F) {
            return null;
        }
        vehicleRotation.transform(worldApproachVec);
        worldApproachVec.normalize();
        Vec3 worldApproach = new Vec3(worldApproachVec.x, worldApproachVec.y, worldApproachVec.z);

        // 1) 沿飞行来向做饰品同款射线（先 cube 后 poly_mesh 三角求交，与放置式取点同链路）：取迎面第一个可见面。
        Vec3 rayStart = worldPos.subtract(worldApproach.scale(RAY_BACK));
        Vec3 rayEnd = worldPos.add(worldApproach.scale(RAY_FORWARD));
        VectorUtil.HitBone rayHit;
        try {
            rayHit = VectorUtil.hitBone(vehicle, rayStart, rayEnd, DECORATION_FORWARD);
            if (rayHit == null) {
                rayHit = RVP_DecorationMeshRaycast.raycast(vehicle, rayStart, rayEnd, DECORATION_FORWARD);
            }
        } catch (RuntimeException ignored) {
            rayHit = null;
        }
        if (rayHit != null) {
            return rayHit;
        }

        // 2) 来向射线路径上没有网格：在 OBB 命中点附近搜索最近的外向可见三角面。
        List<VisibleChunk> chunks = visibleChunks(modelInstance, model);
        if (chunks.isEmpty()) {
            return null;
        }
        Matrix4f worldToModel = new Matrix4f().rotation(vehicleRotation).invert();
        Vec3 modelHint = transformPoint(worldToModel, worldPos.subtract(vehicleOrigin));
        Vector3f modelApproachVec = new Vector3f(worldApproachVec)
                .rotate(new Quaternionf(vehicleRotation).invert());
        List<Candidate> candidates = new ArrayList<>();
        for (int chunkIndex = 0; chunkIndex < chunks.size(); chunkIndex++) {
            VisibleChunk chunk = chunks.get(chunkIndex);
            BakedVertexData data = chunk.data();
            float[] positions = data.positions();
            int vertexCount = data.vertexCount();
            Vec3 bindHint = transformPoint(chunk.modelToBind(), modelHint);
            Vector3f bindApproach = new Vector3f(modelApproachVec);
            chunk.modelToBind().transformDirection(bindApproach);
            for (int base = 0; base + 2 < vertexCount; base += 3) {
                int p0 = base * 3;
                int p1 = p0 + 3;
                int p2 = p0 + 6;
                Vec3 normal = triangleNormal(positions, p0, p1, p2);
                if (normal == null) {
                    continue;
                }
                Vec3 bindPoint = closestPointOnTriangle(bindHint, positions, p0, p1, p2);
                Vector3f modelPoint = new Vector3f((float) bindPoint.x, (float) bindPoint.y, (float) bindPoint.z);
                chunk.bindToModel().transformPosition(modelPoint);
                double distanceSq = modelHint.distanceToSqr(modelPoint.x, modelPoint.y, modelPoint.z);
                if (!Double.isFinite(distanceSq)) {
                    continue;
                }
                // 法线朝向命中点一侧（贴合表面朝外）；恰在面上时按来向反向定朝外。
                Vec3 toHint = bindHint.subtract(bindPoint);
                Vec3 oriented;
                if (toHint.lengthSqr() > 1.0E-10D) {
                    oriented = normal.dot(toHint) < 0.0D ? normal.scale(-1.0D) : normal;
                } else {
                    oriented = normal.dot(new Vec3(bindApproach.x, bindApproach.y, bindApproach.z)) > 0.0D
                            ? normal.scale(-1.0D) : normal;
                }
                Vector3f worldPoint = new Vector3f(modelPoint);
                vehicleRotation.transform(worldPoint);
                Vec3 worldPointVec = vehicleOrigin.add(worldPoint.x, worldPoint.y, worldPoint.z);
                candidates.add(new Candidate(distanceSq, chunkIndex, base, bindPoint, oriented, worldPointVec));
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        candidates.sort(Comparator.comparingDouble(Candidate::distanceSq));
        Candidate chosen = null;
        int checks = Math.min(candidates.size(), MAX_VISIBILITY_CHECKS);
        for (int i = 0; i < checks; i++) {
            Candidate candidate = candidates.get(i);
            if (isVisible(chunks, worldToModel, vehicleOrigin, worldPos, candidate)) {
                chosen = candidate;
                break;
            }
        }
        if (chosen == null) {
            chosen = candidates.get(0);
        }
        VisibleChunk chunk = chunks.get(chosen.chunkIndex());
        Quaternionf rotation = new Quaternionf();
        rotation.rotationTo(new Vector3f(0.0F, 0.0F, 1.0F), chosen.bindNormal().toVector3f());
        return new VectorUtil.HitBone(chunk.boneName(), chunk.boneIndex(), chosen.bindPoint(), rotation,
                chosen.worldPoint());
    }

    /** 收集当前可见（未隐藏骨及其祖先）的网格块及其绑定空间/模型空间互转矩阵。 */
    private static List<VisibleChunk> visibleChunks(BakedModelInstance modelInstance, BakedBedrockModel model) {
        List<VisibleChunk> chunks = new ArrayList<>();
        for (BakedGeometryChunk chunk : model.meshChunks()) {
            if (chunk == null || !chunk.hasVertices()) {
                continue;
            }
            BakedVertexData data = chunk.vertices();
            if (data == null || data.positions() == null || data.vertexCount() < 3) {
                continue;
            }
            int attachBoneIndex = chunk.attachBoneIndex();
            Matrix4f bindToModel;
            String boneName;
            if (attachBoneIndex >= 0) {
                if (!isBoneVisible(modelInstance, attachBoneIndex)) {
                    continue;
                }
                bindToModel = new Matrix4f(modelInstance.getGlobalTransform(attachBoneIndex));
                BoneState bone = modelInstance.getBone(attachBoneIndex);
                boneName = bone == null ? "" : bone.name();
            } else {
                bindToModel = new Matrix4f();
                boneName = "";
            }
            chunks.add(new VisibleChunk(data, attachBoneIndex, boneName, bindToModel,
                    new Matrix4f(bindToModel).invert()));
        }
        return chunks;
    }

    /** 从 OBB 命中点到候选附着点做线段遮挡检测：被其它三角面挡住说明不在开阔外表面。 */
    private static boolean isVisible(List<VisibleChunk> chunks, Matrix4f worldToModel, Vec3 vehicleOrigin,
                                     Vec3 worldHint, Candidate candidate) {
        double length = candidate.worldPoint().subtract(worldHint).length();
        if (length < VISIBILITY_MIN_LENGTH) {
            return true;
        }
        double marginT = Math.min(0.45D, VISIBILITY_END_MARGIN / length);
        Vec3 modelHint = transformPoint(worldToModel, worldHint.subtract(vehicleOrigin));
        Vec3 modelPoint = transformPoint(worldToModel, candidate.worldPoint().subtract(vehicleOrigin));
        for (int chunkIndex = 0; chunkIndex < chunks.size(); chunkIndex++) {
            VisibleChunk chunk = chunks.get(chunkIndex);
            BakedVertexData data = chunk.data();
            float[] positions = data.positions();
            int vertexCount = data.vertexCount();
            Vec3 bindStart = transformPoint(chunk.modelToBind(), modelHint);
            Vec3 bindEnd = transformPoint(chunk.modelToBind(), modelPoint);
            Vec3 bindDelta = bindEnd.subtract(bindStart);
            for (int base = 0; base + 2 < vertexCount; base += 3) {
                int p0 = base * 3;
                int p1 = p0 + 3;
                int p2 = p0 + 6;
                double t = intersectTriangle(bindStart, bindDelta, positions, p0, p1, p2);
                if (t <= marginT || t >= 1.0D - marginT) {
                    continue;
                }
                if (chunkIndex == candidate.chunkIndex() && base == candidate.base()) {
                    continue;
                }
                return false;
            }
        }
        return true;
    }

    /** 三角形上距点 p 最近的点（Ericson 最近点算法），顶点坐标取自 positions 的 bind 空间连续浮点。 */
    static Vec3 closestPointOnTriangle(Vec3 p, float[] pos, int p0, int p1, int p2) {
        double ax = pos[p0], ay = pos[p0 + 1], az = pos[p0 + 2];
        double bx = pos[p1], by = pos[p1 + 1], bz = pos[p1 + 2];
        double cx = pos[p2], cy = pos[p2 + 1], cz = pos[p2 + 2];
        double px = p.x, py = p.y, pz = p.z;
        double abx = bx - ax, aby = by - ay, abz = bz - az;
        double acx = cx - ax, acy = cy - ay, acz = cz - az;
        double apx = px - ax, apy = py - ay, apz = pz - az;
        double d1 = abx * apx + aby * apy + abz * apz;
        double d2 = acx * apx + acy * apy + acz * apz;
        if (d1 <= 0.0D && d2 <= 0.0D) {
            return new Vec3(ax, ay, az);
        }
        double bpx = px - bx, bpy = py - by, bpz = pz - bz;
        double d3 = abx * bpx + aby * bpy + abz * bpz;
        double d4 = acx * bpx + acy * bpy + acz * bpz;
        if (d3 >= 0.0D && d4 <= d3) {
            return new Vec3(bx, by, bz);
        }
        double vc = d1 * d4 - d3 * d2;
        if (vc <= 0.0D && d1 >= 0.0D && d3 <= 0.0D) {
            double v = d1 / (d1 - d3);
            return new Vec3(ax + abx * v, ay + aby * v, az + abz * v);
        }
        double cpx = px - cx, cpy = py - cy, cpz = pz - cz;
        double d5 = abx * cpx + aby * cpy + abz * cpz;
        double d6 = acx * cpx + acy * cpy + acz * cpz;
        if (d6 >= 0.0D && d5 <= d6) {
            return new Vec3(cx, cy, cz);
        }
        double vb = d5 * d2 - d1 * d6;
        if (vb <= 0.0D && d2 >= 0.0D && d6 <= 0.0D) {
            double w = d2 / (d2 - d6);
            return new Vec3(ax + acx * w, ay + acy * w, az + acz * w);
        }
        double va = d3 * d6 - d5 * d4;
        if (va <= 0.0D && (d4 - d3) >= 0.0D && (d5 - d6) >= 0.0D) {
            double w = (d4 - d3) / ((d4 - d3) + (d5 - d6));
            return new Vec3(bx + (cx - bx) * w, by + (cy - by) * w, bz + (cz - bz) * w);
        }
        double denom = 1.0D / (va + vb + vc);
        double v = vb * denom;
        double w = vc * denom;
        return new Vec3(ax + abx * v + acx * w, ay + aby * v + acy * w, az + abz * v + acz * w);
    }

    /** 三角形几何法线（bind 空间）；退化三角形返回 null。 */
    @Nullable
    static Vec3 triangleNormal(float[] pos, int p0, int p1, int p2) {
        double e1x = pos[p1] - pos[p0];
        double e1y = pos[p1 + 1] - pos[p0 + 1];
        double e1z = pos[p1 + 2] - pos[p0 + 2];
        double e2x = pos[p2] - pos[p0];
        double e2y = pos[p2 + 1] - pos[p0 + 1];
        double e2z = pos[p2 + 2] - pos[p0 + 2];
        double nx = e1y * e2z - e1z * e2y;
        double ny = e1z * e2x - e1x * e2z;
        double nz = e1x * e2y - e1y * e2x;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1.0E-9D || !Double.isFinite(length)) {
            return null;
        }
        return new Vec3(nx / length, ny / length, nz / length);
    }

    /** Möller–Trumbore 无剔除求交；返回线段参数 t（0..1），未命中返回 -1。 */
    static double intersectTriangle(Vec3 origin, Vec3 delta, float[] positions, int p0, int p1, int p2) {
        double ox = origin.x;
        double oy = origin.y;
        double oz = origin.z;
        double dx = delta.x;
        double dy = delta.y;
        double dz = delta.z;
        double v0x = positions[p0];
        double v0y = positions[p0 + 1];
        double v0z = positions[p0 + 2];
        double e1x = positions[p1] - v0x;
        double e1y = positions[p1 + 1] - v0y;
        double e1z = positions[p1 + 2] - v0z;
        double e2x = positions[p2] - v0x;
        double e2y = positions[p2 + 1] - v0y;
        double e2z = positions[p2 + 2] - v0z;
        double px = dy * e2z - dz * e2y;
        double py = dz * e2x - dx * e2z;
        double pz = dx * e2y - dy * e2x;
        double det = e1x * px + e1y * py + e1z * pz;
        if (det > -DET_EPSILON && det < DET_EPSILON) {
            return -1.0D;
        }
        double invDet = 1.0D / det;
        double tx = ox - v0x;
        double ty = oy - v0y;
        double tz = oz - v0z;
        double u = (tx * px + ty * py + tz * pz) * invDet;
        if (u < -BARY_EPSILON || u > 1.0D + BARY_EPSILON) {
            return -1.0D;
        }
        double qx = ty * e1z - tz * e1y;
        double qy = tz * e1x - tx * e1z;
        double qz = tx * e1y - ty * e1x;
        double v = (dx * qx + dy * qy + dz * qz) * invDet;
        if (v < -BARY_EPSILON || u + v > 1.0D + BARY_EPSILON) {
            return -1.0D;
        }
        double t = (e2x * qx + e2y * qy + e2z * qz) * invDet;
        return t >= 0.0D && t <= 1.0D + BARY_EPSILON ? t : -1.0D;
    }

    /** 沿父骨链检查骨与祖先均可见，排除隐藏的座舱/收放部件。 */
    private static boolean isBoneVisible(BakedModelInstance instance, int boneIndex) {
        BoneState bone = instance.getBone(boneIndex);
        int guard = 0;
        while (bone != null && guard++ < 64) {
            if (!bone.visible) {
                return false;
            }
            int parent = bone.parentIndex();
            if (parent < 0) {
                break;
            }
            bone = instance.getBone(parent);
        }
        return true;
    }

    /** 应用 4x4 仿射矩阵到点，返回 Minecraft 向量。 */
    private static Vec3 transformPoint(Matrix4fc matrix, Vec3 point) {
        Vector3f value = new Vector3f((float) point.x, (float) point.y, (float) point.z);
        matrix.transformPosition(value);
        return new Vec3(value.x, value.y, value.z);
    }
}
