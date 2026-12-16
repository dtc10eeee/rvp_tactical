package org.ywzj.rvp.tactical.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** 包清单 JSON 的双向编解码。 */
public final class ManifestCodec {

    private static final java.util.Set<String> KEYS = java.util.Set.of("schema_version", "revision", "requires");
    private static final Pattern NAMESPACE = Pattern.compile("^[a-z0-9_.-]{1,64}$");
    private static final int MAX_REQUIRES = 32;

    private ManifestCodec() {}

    public static PackManifest decode(String origin, String text) {
        return decodeTree(origin, "", StrictJson.parse(origin, text));
    }

    public static PackManifest decodeTree(String origin, String basePath, JsonElement element) {
        JsonObject obj = JsonAccess.requireObject(origin, basePath, element);
        JsonAccess.requireOnlyKeys(origin, basePath, obj, KEYS);
        JsonAccess.requirePresent(origin, basePath, obj, "schema_version", "revision", "requires");
        JsonAccess.requireSchemaVersion(origin, basePath, obj);
        int revision = JsonAccess.requireInt(origin, basePath, obj, "revision", 1, Integer.MAX_VALUE);

        String requiresPath = JsonAccess.child(basePath, "requires");
        JsonObject requiresObj = JsonAccess.requireObject(origin, requiresPath,
                JsonAccess.requireField(origin, basePath, obj, "requires"));
        if (requiresObj.size() > MAX_REQUIRES) {
            JsonAccess.fail(origin, requiresPath, "requires 数量不能超过 " + MAX_REQUIRES);
        }
        Map<String, Integer> requires = new LinkedHashMap<>();
        for (String namespace : requiresObj.keySet()) {
            String entryPath = JsonAccess.child(requiresPath, namespace);
            if (!NAMESPACE.matcher(namespace).matches()) {
                JsonAccess.fail(origin, entryPath, "依赖 namespace 必须匹配 ^[a-z0-9_.-]{1,64}$: " + namespace);
            }
            int required = JsonAccess.requireIntValue(origin, entryPath, requiresObj.get(namespace),
                    1, Integer.MAX_VALUE);
            requires.put(namespace, required);
        }
        return new PackManifest(1, revision, requires);
    }

    public static JsonObject encode(PackManifest manifest) {
        JsonObject obj = new JsonObject();
        obj.addProperty("schema_version", manifest.schemaVersion());
        obj.addProperty("revision", manifest.revision());
        JsonObject requires = new JsonObject();
        for (Map.Entry<String, Integer> entry : manifest.requires().entrySet()) {
            requires.addProperty(entry.getKey(), entry.getValue());
        }
        obj.add("requires", requires);
        return obj;
    }
}
