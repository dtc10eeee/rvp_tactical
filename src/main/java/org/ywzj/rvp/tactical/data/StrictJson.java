package org.ywzj.rvp.tactical.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

/**
 * 严格 JSON 文档解析：拒绝重复键、非法数字与超深嵌套，并带 JSON Pointer 回报错误。
 * 解析结果保留对象键的声明顺序。
 */
public final class StrictJson {

    /** 最大嵌套层数（防御性预算）。 */
    public static final int MAX_DEPTH = 32;

    private StrictJson() {}

    public static JsonElement parse(String origin, String text) {
        if (text == null) {
            throw EquipmentValidationException.single(origin, "", "JSON 文本不能为空");
        }
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setLenient(false);
            if (reader.peek() == JsonToken.END_DOCUMENT) {
                throw EquipmentValidationException.single(origin, "", "JSON 文档为空");
            }
            JsonElement root = read(reader, origin, "", 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw EquipmentValidationException.single(origin, "", "JSON 文档结尾存在多余内容");
            }
            return root;
        } catch (IOException e) {
            throw EquipmentValidationException.single(origin, "", "JSON 解析失败: " + e.getMessage());
        }
    }

    private static JsonElement read(JsonReader reader, String origin, String path, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw EquipmentValidationException.single(origin, path, "JSON 嵌套层数超过 " + MAX_DEPTH);
        }
        JsonToken token = reader.peek();
        switch (token) {
            case BEGIN_OBJECT -> {
                reader.beginObject();
                JsonObject obj = new JsonObject();
                Set<String> seen = new HashSet<>();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    String childPath = JsonAccess.child(path, name);
                    if (!seen.add(name)) {
                        throw EquipmentValidationException.single(origin, childPath, "重复键 " + name);
                    }
                    obj.add(name, read(reader, origin, childPath, depth + 1));
                }
                reader.endObject();
                return obj;
            }
            case BEGIN_ARRAY -> {
                reader.beginArray();
                JsonArray array = new JsonArray();
                int index = 0;
                while (reader.hasNext()) {
                    array.add(read(reader, origin, JsonAccess.index(path, index), depth + 1));
                    index++;
                }
                reader.endArray();
                return array;
            }
            case STRING -> {
                return new JsonPrimitive(reader.nextString());
            }
            case NUMBER -> {
                String raw = reader.nextString();
                try {
                    return new JsonPrimitive(new BigDecimal(raw));
                } catch (NumberFormatException e) {
                    throw EquipmentValidationException.single(origin, path, "非法数字 " + raw);
                }
            }
            case BOOLEAN -> {
                return new JsonPrimitive(reader.nextBoolean());
            }
            case NULL -> {
                reader.nextNull();
                return JsonNull.INSTANCE;
            }
            default -> throw EquipmentValidationException.single(origin, path, "非法的 JSON 值");
        }
    }
}
