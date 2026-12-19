package org.ywzj.rvp.tactical.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

/** 道具显示定义 JSON 的双向编解码。 */
public final class DisplayCodec {

    private static final Set<String> KEYS = Set.of(
            "schema_version", "type", "bedrock_backend", "model", "texture", "icon", "animations", "transforms", "sounds");
    private static final Set<String> SOUND_KEYS = Set.of("deploy", "recover");
    private static final Set<String> TRANSFORM_KEYS = Set.of("translation", "rotation", "scale");
    private static final Set<String> CONTEXTS = Set.of(
            "none", "gui", "fixed", "ground", "head",
            "first_person_left_hand", "first_person_right_hand", "first_person_sprint", "first_person_stride",
            "third_person_left_hand", "third_person_right_hand", "deployed");
    private static final Pattern TEXTURE = Pattern.compile("^[a-z0-9_.-]+:textures/.+[.]png$");

    private DisplayCodec() {}

    public static EquipmentDisplay decode(String origin, String text) {
        return decodeTree(origin, "", StrictJson.parse(origin, text));
    }

    public static EquipmentDisplay decodeTree(String origin, String basePath, JsonElement element) {
        JsonObject obj = JsonAccess.requireObject(origin, basePath, element);
        JsonAccess.requireOnlyKeys(origin, basePath, obj, KEYS);
        JsonAccess.requirePresent(origin, basePath, obj, "schema_version", "type", "bedrock_backend", "model", "texture");
        JsonAccess.requireSchemaVersion(origin, basePath, obj);
        requireConstant(origin, basePath, obj, "type", EquipmentDisplay.TYPE);
        requireConstant(origin, basePath, obj, "bedrock_backend", EquipmentDisplay.BEDROCK_BACKEND);

        ResourceLocation model = JsonAccess.requireId(origin, basePath, obj, "model");

        String texturePath = JsonAccess.child(basePath, "texture");
        String rawTexture = JsonAccess.requireString(origin, basePath, obj, "texture");
        if (!TEXTURE.matcher(rawTexture).matches()) {
            JsonAccess.fail(origin, texturePath, "texture 必须是 <namespace>:textures/....png: " + rawTexture);
        }
        ResourceLocation texture = JsonAccess.parseId(origin, texturePath, rawTexture);

        ResourceLocation icon = null;
        if (obj.has("icon")) {
            String iconPath = JsonAccess.child(basePath, "icon");
            String rawIcon = JsonAccess.requireString(origin, basePath, obj, "icon");
            if (!TEXTURE.matcher(rawIcon).matches()) {
                JsonAccess.fail(origin, iconPath, "icon 必须是 <namespace>:textures/....png: " + rawIcon);
            }
            icon = JsonAccess.parseId(origin, iconPath, rawIcon);
        }

        ResourceLocation animations = obj.has("animations")
                ? JsonAccess.requireId(origin, basePath, obj, "animations")
                : null;

        Map<String, EquipmentDisplay.Transform> transforms = decodeTransforms(origin, JsonAccess.child(basePath, "transforms"), obj);

        ResourceLocation deploySound = null;
        ResourceLocation recoverSound = null;
        if (obj.has("sounds")) {
            String soundsPath = JsonAccess.child(basePath, "sounds");
            JsonObject sounds = JsonAccess.requireObject(origin, soundsPath, obj.get("sounds"));
            JsonAccess.requireOnlyKeys(origin, soundsPath, sounds, SOUND_KEYS);
            if (sounds.has("deploy")) {
                deploySound = JsonAccess.requireId(origin, soundsPath, sounds, "deploy");
            }
            if (sounds.has("recover")) {
                recoverSound = JsonAccess.requireId(origin, soundsPath, sounds, "recover");
            }
        }
        return new EquipmentDisplay(model, texture, icon, animations, transforms, deploySound, recoverSound);
    }

    private static void requireConstant(String origin, String basePath, JsonObject obj, String key, String expected) {
        String value = JsonAccess.requireString(origin, basePath, obj, key);
        if (!expected.equals(value)) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, key), key + " 必须是 " + expected + ": " + value);
        }
    }

    private static Map<String, EquipmentDisplay.Transform> decodeTransforms(String origin, String path, JsonObject root) {
        if (!root.has("transforms")) {
            return Map.of();
        }
        JsonObject transforms = JsonAccess.requireObject(origin, path, root.get("transforms"));
        JsonAccess.requireOnlyKeys(origin, path, transforms, CONTEXTS);
        Map<String, EquipmentDisplay.Transform> result = new LinkedHashMap<>();
        for (String context : transforms.keySet()) {
            String contextPath = JsonAccess.child(path, context);
            JsonObject obj = JsonAccess.requireObject(origin, contextPath, transforms.get(context));
            JsonAccess.requireOnlyKeys(origin, contextPath, obj, TRANSFORM_KEYS);
            EquipmentDisplay.Vector3 translation = obj.has("translation")
                    ? decodeVector(origin, JsonAccess.child(contextPath, "translation"), obj.get("translation"), false)
                    : null;
            EquipmentDisplay.Vector3 rotation = obj.has("rotation")
                    ? decodeVector(origin, JsonAccess.child(contextPath, "rotation"), obj.get("rotation"), false)
                    : null;
            EquipmentDisplay.Vector3 scale = obj.has("scale")
                    ? decodeVector(origin, JsonAccess.child(contextPath, "scale"), obj.get("scale"), true)
                    : null;
            result.put(context, new EquipmentDisplay.Transform(translation, rotation, scale));
        }
        return result;
    }

    private static EquipmentDisplay.Vector3 decodeVector(String origin, String path, JsonElement element, boolean scale) {
        JsonArray array = JsonAccess.requireArray(origin, path, element);
        if (array.size() != 3) {
            JsonAccess.fail(origin, path, "必须是恰好 3 个数字的数组");
        }
        double[] values = new double[3];
        for (int i = 0; i < 3; i++) {
            values[i] = scale
                    ? JsonAccess.requireDoubleValue(origin, JsonAccess.index(path, i), array.get(i), 0.0, true, 32.0)
                    : JsonAccess.requireDoubleValue(origin, JsonAccess.index(path, i), array.get(i), -360.0, false, 360.0);
        }
        return new EquipmentDisplay.Vector3(values[0], values[1], values[2]);
    }

    public static JsonObject encode(EquipmentDisplay display) {
        JsonObject obj = new JsonObject();
        obj.addProperty("schema_version", EquipmentDisplay.SCHEMA_VERSION);
        obj.addProperty("type", EquipmentDisplay.TYPE);
        obj.addProperty("bedrock_backend", EquipmentDisplay.BEDROCK_BACKEND);
        obj.addProperty("model", display.model().toString());
        obj.addProperty("texture", display.texture().toString());
        if (display.icon() != null) {
            obj.addProperty("icon", display.icon().toString());
        }
        if (display.animations() != null) {
            obj.addProperty("animations", display.animations().toString());
        }
        if (!display.transforms().isEmpty()) {
            JsonObject transforms = new JsonObject();
            for (Map.Entry<String, EquipmentDisplay.Transform> entry : display.transforms().entrySet()) {
                JsonObject transform = new JsonObject();
                EquipmentDisplay.Transform value = entry.getValue();
                if (value.translation() != null) {
                    transform.add("translation", encodeVector(value.translation()));
                }
                if (value.rotation() != null) {
                    transform.add("rotation", encodeVector(value.rotation()));
                }
                if (value.scale() != null) {
                    transform.add("scale", encodeVector(value.scale()));
                }
                transforms.add(entry.getKey(), transform);
            }
            obj.add("transforms", transforms);
        }
        if (display.deploySound() != null || display.recoverSound() != null) {
            JsonObject sounds = new JsonObject();
            if (display.deploySound() != null) {
                sounds.addProperty("deploy", display.deploySound().toString());
            }
            if (display.recoverSound() != null) {
                sounds.addProperty("recover", display.recoverSound().toString());
            }
            obj.add("sounds", sounds);
        }
        return obj;
    }

    private static JsonArray encodeVector(EquipmentDisplay.Vector3 vector) {
        JsonArray array = new JsonArray();
        array.add(vector.x());
        array.add(vector.y());
        array.add(vector.z());
        return array;
    }
}
