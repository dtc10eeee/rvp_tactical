package org.ywzj.rvp.tactical.server;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockCube;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.ywzj.vehicle.vehicle.structure.OBB;

/**
 * 由结构模型（LV {@code *.structure.json} 加载出的 {@link BedrockModel}）按实体位置与姿态生成世界系 OBB 列表。
 * 立方体换算与本体 {@code OBB.getOBBsFromBone} 同口径：方块坐标/尺寸已为格，骨骼枢轴按 /16 换算为格。
 */
public final class StructureModelObb {

    private StructureModelObb() {}

    public static List<OBB> worldObbs(BedrockModel model, Vec3 position, float yRot, float xRot, float inflate) {
        if (model == null) {
            return List.of();
        }
        Quaternionf entityRotation = new Quaternionf()
                .rotationY((float) Math.toRadians(-yRot))
                .mul(new Quaternionf().rotationX((float) Math.toRadians(xRot)));
        List<OBB> result = new ArrayList<>();
        for (BedrockBone bone : model.getBoneMap().values()) {
            if (bone.parent == null) {
                collect(bone, entityRotation, position, inflate, result);
            }
        }
        return result;
    }

    private static void collect(BedrockBone bone, Quaternionf entityRotation, Vec3 position,
                                float inflate, List<OBB> out) {
        Matrix4f globalMatrix = new Matrix4f();
        for (BedrockBone parent = bone; parent != null; parent = parent.parent) {
            globalMatrix.scaleLocal(parent.xScale, parent.yScale, parent.zScale);
            globalMatrix.rotateLocal(parent.rotation);
            globalMatrix.translateLocal(parent.x / 16.0F, parent.y / 16.0F, parent.z / 16.0F);
        }
        globalMatrix.rotateLocal(entityRotation);
        globalMatrix.translateLocal((float) position.x, (float) position.y, (float) position.z);

        Quaternionf globalRotation = new Quaternionf();
        globalMatrix.getUnnormalizedRotation(globalRotation);
        Vector3f globalScale = new Vector3f();
        globalMatrix.getScale(globalScale);

        for (BedrockCube cube : bone.cubes) {
            float width = cube.width();
            float height = cube.height();
            float depth = cube.depth();
            Vector3f localCenter = new Vector3f(
                    cube.x() + width / 2.0F,
                    cube.y() + height / 2.0F,
                    cube.z() + depth / 2.0F);
            Vector3f worldCenter = new Vector3f();
            globalMatrix.transformPosition(localCenter, worldCenter);
            Vector3f worldExtents = new Vector3f(
                    (width / 2.0F) * Math.abs(globalScale.x) + inflate,
                    (height / 2.0F) * Math.abs(globalScale.y) + inflate,
                    (depth / 2.0F) * Math.abs(globalScale.z) + inflate);
            out.add(new OBB(worldCenter, worldExtents, new Quaternionf(globalRotation)));
        }
        for (BedrockBone child : bone.getChildren()) {
            collect(child, entityRotation, position, inflate, out);
        }
    }
}
