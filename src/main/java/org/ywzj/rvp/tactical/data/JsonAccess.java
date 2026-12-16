package org.ywzj.rvp.tactical.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

/** 严格字段读取与通用格式校验；失败时抛出带来源和 JSON Pointer 的校验异常。 */
final class JsonAccess {

    private static final Pattern ID = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_.-]+(/[a-z0-9_.-]+)*$");
    private static final Pattern PART_ID = Pattern.compile("^[a-z][a-z0-9_]{0,31}$");
    private static final int MAX_ID_LENGTH = 160;

    private JsonAccess() {}

    static String child(String path, String key) {
        return path + "/" + key.replace("~", "~0").replace("/", "~1");
    }

    static String index(String path, int i) {
        return path + "/" + i;
    }

    static void fail(String origin, String path, String message) {
        throw EquipmentValidationException.single(origin, path, message);
    }

    static JsonObject requireObject(String origin, String path, JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            fail(origin, path, "必须是 JSON 对象");
        }
        return element.getAsJsonObject();
    }

    static JsonArray requireArray(String origin, String path, JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            fail(origin, path, "必须是 JSON 数组");
        }
        return element.getAsJsonArray();
    }

    static void requireOnlyKeys(String origin, String path, JsonObject obj, Set<String> allowed) {
        for (String key : obj.keySet()) {
            if (!allowed.contains(key)) {
                fail(origin, child(path, key), "未知字段 " + key);
            }
        }
    }

    static void requirePresent(String origin, String path, JsonObject obj, String... keys) {
        for (String key : keys) {
            if (!obj.has(key)) {
                fail(origin, child(path, key), "缺少必填字段 " + key);
            }
        }
    }

    static JsonElement requireField(String origin, String path, JsonObject obj, String key) {
        if (!obj.has(key)) {
            fail(origin, child(path, key), "缺少必填字段 " + key);
        }
        return obj.get(key);
    }

    static String requireString(String origin, String path, JsonObject obj, String key) {
        return requireStringValue(origin, child(path, key), requireField(origin, path, obj, key));
    }

    static String requireStringValue(String origin, String path, JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            fail(origin, path, "必须是字符串");
        }
        return element.getAsString();
    }

    static boolean requireBoolean(String origin, String path, JsonObject obj, String key) {
        JsonElement element = requireField(origin, path, obj, key);
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
            fail(origin, child(path, key), "必须是布尔值");
        }
        return element.getAsBoolean();
    }

    static BigDecimal requireNumber(String origin, String path, JsonObject obj, String key) {
        return requireNumberValue(origin, child(path, key), requireField(origin, path, obj, key));
    }

    static BigDecimal requireNumberValue(String origin, String path, JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            fail(origin, path, "必须是数字");
        }
        try {
            return new BigDecimal(((JsonPrimitive) element).getAsString());
        } catch (NumberFormatException e) {
            fail(origin, path, "非法数字");
            return BigDecimal.ZERO;
        }
    }

    static int requireInt(String origin, String path, JsonObject obj, String key, int min, int max) {
        return requireIntValue(origin, child(path, key), requireField(origin, path, obj, key), min, max);
    }

    static int requireIntValue(String origin, String path, JsonElement element, int min, int max) {
        BigDecimal value = requireNumberValue(origin, path, element);
        if (value.stripTrailingZeros().scale() > 0) {
            fail(origin, path, "必须是整数");
        }
        if (value.compareTo(BigDecimal.valueOf(min)) < 0 || value.compareTo(BigDecimal.valueOf(max)) > 0) {
            if (min == max) {
                fail(origin, path, "必须等于 " + min);
            }
            fail(origin, path, "必须在 " + min + ".." + max + " 范围内");
        }
        return value.intValueExact();
    }

    static double requireDoubleValue(String origin, String path, JsonElement element,
                                     double min, boolean exclusiveMin, double max) {
        BigDecimal raw = requireNumberValue(origin, path, element);
        double value = raw.doubleValue();
        if (!Double.isFinite(value)) {
            fail(origin, path, "必须是有限数值");
        }
        if (exclusiveMin ? value <= min : value < min) {
            fail(origin, path, (exclusiveMin ? "必须大于 " : "不能小于 ") + formatBound(min));
        }
        if (value > max) {
            fail(origin, path, "不能大于 " + formatBound(max));
        }
        return value;
    }

    static int requireSchemaVersion(String origin, String path, JsonObject obj) {
        int version = requireInt(origin, path, obj, "schema_version", Integer.MIN_VALUE, Integer.MAX_VALUE);
        if (version != 1) {
            fail(origin, child(path, "schema_version"), "schema_version 只接受整数 1");
        }
        return version;
    }

    static ResourceLocation requireId(String origin, String path, JsonObject obj, String key) {
        return requireIdValue(origin, child(path, key), requireField(origin, path, obj, key));
    }

    static ResourceLocation requireIdValue(String origin, String path, JsonElement element) {
        String raw = requireStringValue(origin, path, element);
        return parseId(origin, path, raw);
    }

    static ResourceLocation parseId(String origin, String path, String raw) {
        if (raw.isEmpty() || raw.length() > MAX_ID_LENGTH) {
            fail(origin, path, "资源 ID 长度必须在 1.." + MAX_ID_LENGTH);
        }
        if (!ID.matcher(raw).matches()) {
            fail(origin, path, "资源 ID 必须是小写完整命名空间 ID: " + raw);
        }
        String pathPart = raw.substring(raw.indexOf(':') + 1);
        for (String segment : pathPart.split("/")) {
            if (segment.equals(".") || segment.equals("..")) {
                fail(origin, path, "资源 ID 不能包含单独的 . 或 .. 段: " + raw);
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) {
            fail(origin, path, "非法资源 ID: " + raw);
        }
        return id;
    }

    static String requirePartId(String origin, String path, JsonObject obj, String key) {
        String raw = requireString(origin, path, obj, key);
        if (!PART_ID.matcher(raw).matches()) {
            fail(origin, child(path, key), "组件 id 必须匹配 ^[a-z][a-z0-9_]{0,31}$: " + raw);
        }
        return raw;
    }

    private static String formatBound(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1.0e15) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }
}
