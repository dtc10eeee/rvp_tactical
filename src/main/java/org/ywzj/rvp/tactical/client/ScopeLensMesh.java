package org.ywzj.rvp.tactical.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;

/** 只在客户端重载时把 scope 内独立的薄片分配给玻璃材质。原模型及 UV 不写回。 */
final class ScopeLensMesh {
    /** 已有这一独立子骨的模型直接使用，不再拆分。 */
    static final String GLASS = "scope_glass";

    private ScopeLensMesh() {}

    static void prepare(JsonObject document) {
        if (!document.has("minecraft:geometry")) return;
        for (JsonElement geometry : document.getAsJsonArray("minecraft:geometry")) {
            JsonArray bones = geometry.getAsJsonObject().getAsJsonArray("bones");
            if (bones == null) continue;
            JsonObject scope = null;
            for (JsonElement element : bones) {
                JsonObject bone = element.getAsJsonObject();
                String name = bone.get("name").getAsString();
                if (GLASS.equals(name)) return;
                if ("scope".equals(name)) scope = bone;
            }
            if (scope != null && scope.has("poly_mesh") && scope.has("pivot")) split(bones, scope);
        }
    }

    /** 镜架、螺钉和玻璃共用一张不透明贴图。按顶点连通性分组，避免整块镜架透明。 */
    private static void split(JsonArray bones, JsonObject scope) {
        JsonObject mesh = scope.getAsJsonObject("poly_mesh");
        if (!mesh.get("polys").isJsonArray()) return;
        JsonArray faces = mesh.getAsJsonArray("polys");
        JsonArray positions = mesh.getAsJsonArray("positions");
        int[] parents = new int[positions.size()];
        for (int i = 0; i < parents.length; ++i) parents[i] = i;
        for (JsonElement element : faces) {
            JsonArray face = element.getAsJsonArray();
            int first = root(parents, vertex(face.get(0)));
            for (JsonElement corner : face) parents[root(parents, vertex(corner))] = first;
        }
        Map<Integer, Bounds> islands = new HashMap<>();
        for (int i = 0; i < parents.length; ++i) {
            islands.computeIfAbsent(root(parents, i), ignored -> new Bounds()).include(positions.get(i).getAsJsonArray());
        }
        int glass = -1;
        for (var part : islands.entrySet()) {
            if (!part.getValue().isPane(scope.getAsJsonArray("pivot"))) continue;
            if (glass >= 0) return; // 多片候选时保留原材质，由作者显式标注玻璃骨。
            glass = part.getKey();
        }
        if (glass < 0) return;

        JsonArray frame = new JsonArray();
        JsonArray pane = new JsonArray();
        for (JsonElement face : faces) {
            int index = vertex(face.getAsJsonArray().get(0));
            (root(parents, index) == glass ? pane : frame).add(face);
        }
        if (pane.isEmpty() || frame.isEmpty()) return;
        JsonObject glassMesh = new JsonObject();
        mesh.entrySet().forEach(e -> glassMesh.add(e.getKey(), e.getValue()));
        glassMesh.add("polys", pane);
        mesh.add("polys", frame);
        JsonObject child = new JsonObject();
        child.addProperty("name", GLASS);
        child.addProperty("parent", "scope");
        child.add("pivot", scope.get("pivot"));
        child.add("poly_mesh", glassMesh);
        bones.add(child);
    }

    private static int vertex(JsonElement corner) {
        return corner.getAsJsonArray().get(0).getAsInt();
    }

    private static int root(int[] parents, int i) {
        while (parents[i] != i) {
            parents[i] = parents[parents[i]];
            i = parents[i];
        }
        return i;
    }

    private static final class Bounds {
        /** 连通网格在模型局部 XYZ 三轴上的范围。 */
        private final float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        private final float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};

        void include(JsonArray point) {
            for (int axis = 0; axis < 3; ++axis) {
                float v = point.get(axis).getAsFloat();
                min[axis] = Math.min(min[axis], v);
                max[axis] = Math.max(max[axis], v);
            }
        }

        boolean isPane(JsonArray pivot) {
            // 正对镜轴、厚度低于短边 5%，且横纵投影同时覆盖镜片枢轴。
            float shortSide = Math.min(max[0] - min[0], max[1] - min[1]);
            if (shortSide <= 0 || max[2] - min[2] > shortSide * 0.05F) return false;
            for (int i = 0; i < 2; i++) {
                float center = pivot.get(i).getAsFloat();
                if (center <= min[i] || center >= max[i]) return false;
            }
            return true;
        }
    }
}
