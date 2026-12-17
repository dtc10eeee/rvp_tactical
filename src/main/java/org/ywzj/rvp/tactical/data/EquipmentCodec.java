package org.ywzj.rvp.tactical.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * 道具定义 JSON 的双向编解码（当前 schema v1）。
 *
 * <p>只接受当前 schema，不处理历史键别名；原生引用（{@code rvp_weapon}）与自管组件
 * （{@code lifetime_ticks}/{@code components}）互斥。定义 ID 由文件路径给出，不写在 JSON 内。</p>
 */
public final class EquipmentCodec {

    private static final Set<String> NATIVE_KEYS =
            Set.of("schema_version", "kind", "cooldown_ticks", "throw", "rvp_weapon", "structure_model", "launcher");
    private static final Set<String> MANAGED_KEYS =
            Set.of("schema_version", "kind", "cooldown_ticks", "lifetime_ticks", "components", "throw", "structure_model");
    private static final Set<String> THROW_KEYS = Set.of("speed_blocks_per_tick", "inherit_motion");
    private static final Set<String> PULSE_KEYS = Set.of("type", "id", "period_ticks", "on_ticks");
    private static final Set<String> RECOVER_KEYS = Set.of("type", "id", "access");
    private static final Set<String> RESPAWN_KEYS =
            Set.of("type", "id", "audience", "uses", "survive_owner_death");

    private EquipmentCodec() {}

    public static EquipmentDefinition decode(String origin, ResourceLocation id, String text) {
        return decodeTree(origin, id, "", StrictJson.parse(origin, text));
    }

    public static EquipmentDefinition decodeTree(String origin, ResourceLocation id, String basePath, JsonElement element) {
        if (id == null) {
            throw new IllegalArgumentException("id 不能为空");
        }
        JsonObject obj = JsonAccess.requireObject(origin, basePath, element);
        boolean hasNativeRef = obj.has("rvp_weapon");
        boolean hasManaged = obj.has("lifetime_ticks") || obj.has("components");
        if (hasNativeRef && hasManaged) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "rvp_weapon"),
                    "rvp_weapon 与自管字段（lifetime_ticks/components）互斥");
        }
        return hasNativeRef ? decodeNative(origin, id, basePath, obj) : decodeManaged(origin, id, basePath, obj);
    }

    private static EquipmentDefinition decodeNative(String origin, ResourceLocation id, String basePath, JsonObject obj) {
        JsonAccess.requireOnlyKeys(origin, basePath, obj, NATIVE_KEYS);
        JsonAccess.requirePresent(origin, basePath, obj, "schema_version", "kind", "cooldown_ticks", "rvp_weapon");
        JsonAccess.requireSchemaVersion(origin, basePath, obj);
        EquipmentKind kind = requireKind(origin, basePath, obj);
        int cooldown = JsonAccess.requireInt(origin, basePath, obj, "cooldown_ticks", 0, 12000);
        ThrowSpec throwSpec = obj.has("throw")
                ? decodeThrow(origin, JsonAccess.child(basePath, "throw"), obj.get("throw"))
                : null;
        requireThrowMatchesKind(origin, basePath, kind, throwSpec);
        ResourceLocation weapon = JsonAccess.requireId(origin, basePath, obj, "rvp_weapon");
        ResourceLocation structureModel = obj.has("structure_model")
                ? JsonAccess.requireId(origin, basePath, obj, "structure_model")
                : null;
        LauncherSpec launcher = null;
        if (obj.has("launcher")) {
            launcher = LauncherCodec.decode(origin, JsonAccess.child(basePath, "launcher"), obj.get("launcher"));
        }
        if (kind == EquipmentKind.LAUNCHER) {
            if (launcher == null) {
                JsonAccess.fail(origin, JsonAccess.child(basePath, "launcher"), "发射器必须提供 launcher");
            }
            LauncherSpec.FireMode defaultMode = launcher.mode(launcher.defaultMode());
            if (defaultMode != null && !defaultMode.weapon().equals(weapon)) {
                JsonAccess.fail(origin, JsonAccess.child(basePath, "rvp_weapon"),
                        "rvp_weapon 必须等于默认模式武器 " + defaultMode.weapon());
            }
        } else if (launcher != null) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "launcher"), "非发射器禁止携带 launcher");
        }
        return new EquipmentDefinition(id, kind, cooldown, throwSpec, weapon, null, List.of(), structureModel, launcher);
    }

    private static EquipmentDefinition decodeManaged(String origin, ResourceLocation id, String basePath, JsonObject obj) {
        JsonAccess.requireOnlyKeys(origin, basePath, obj, MANAGED_KEYS);
        JsonAccess.requirePresent(origin, basePath, obj,
                "schema_version", "kind", "cooldown_ticks", "lifetime_ticks", "components");
        JsonAccess.requireSchemaVersion(origin, basePath, obj);
        EquipmentKind kind = requireKind(origin, basePath, obj);
        int cooldown = JsonAccess.requireInt(origin, basePath, obj, "cooldown_ticks", 0, 12000);
        int lifetime = JsonAccess.requireInt(origin, basePath, obj, "lifetime_ticks", 1, 72000);
        ThrowSpec throwSpec = obj.has("throw")
                ? decodeThrow(origin, JsonAccess.child(basePath, "throw"), obj.get("throw"))
                : null;
        requireThrowMatchesKind(origin, basePath, kind, throwSpec);

        String componentsPath = JsonAccess.child(basePath, "components");
        JsonArray array = JsonAccess.requireArray(origin, componentsPath,
                JsonAccess.requireField(origin, basePath, obj, "components"));
        int size = array.size();
        if (size < 1 || size > 2) {
            JsonAccess.fail(origin, componentsPath, "components 数量必须在 1..2");
        }
        List<EquipmentComponent> components = new ArrayList<>(size);
        Set<String> ids = new HashSet<>();
        int pulseCount = 0;
        for (int i = 0; i < size; i++) {
            String itemPath = JsonAccess.index(componentsPath, i);
            EquipmentComponent component = decodeComponent(origin, itemPath, array.get(i));
            if (!ids.add(component.id())) {
                JsonAccess.fail(origin, JsonAccess.child(itemPath, "id"), "组件 id 重复: " + component.id());
            }
            if (component instanceof EquipmentComponent.Pulse) {
                pulseCount++;
            }
            if (kind == EquipmentKind.THROWABLE && !(component instanceof EquipmentComponent.Pulse)) {
                JsonAccess.fail(origin, JsonAccess.child(itemPath, "type"), "投掷式自管设备只允许 pulse 组件");
            }
            components.add(component);
        }
        if (pulseCount != 1) {
            JsonAccess.fail(origin, componentsPath, "components 必须且只能包含一个 pulse");
        }
        ResourceLocation structureModel = obj.has("structure_model")
                ? JsonAccess.requireId(origin, basePath, obj, "structure_model")
                : null;
        return new EquipmentDefinition(id, kind, cooldown, throwSpec, null, lifetime, components, structureModel);
    }

    private static EquipmentKind requireKind(String origin, String basePath, JsonObject obj) {
        String raw = JsonAccess.requireString(origin, basePath, obj, "kind");
        EquipmentKind kind = EquipmentKind.fromJson(raw);
        if (kind == null) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "kind"), "kind 必须是 throwable、placeable 或 launcher: " + raw);
        }
        return kind;
    }

    private static void requireThrowMatchesKind(String origin, String basePath, EquipmentKind kind, ThrowSpec throwSpec) {
        String throwPath = JsonAccess.child(basePath, "throw");
        if (kind == EquipmentKind.THROWABLE && throwSpec == null) {
            JsonAccess.fail(origin, throwPath, "投掷式必须提供 throw");
        }
        if (kind != EquipmentKind.THROWABLE && throwSpec != null) {
            JsonAccess.fail(origin, throwPath, "该入口类型禁止 throw");
        }
    }

    private static ThrowSpec decodeThrow(String origin, String path, JsonElement element) {
        JsonObject obj = JsonAccess.requireObject(origin, path, element);
        JsonAccess.requireOnlyKeys(origin, path, obj, THROW_KEYS);
        JsonAccess.requirePresent(origin, path, obj, "speed_blocks_per_tick", "inherit_motion");
        double speed = JsonAccess.requireDoubleValue(origin, JsonAccess.child(path, "speed_blocks_per_tick"),
                JsonAccess.requireField(origin, path, obj, "speed_blocks_per_tick"), 0.0, true, 16.0);
        boolean inherit = JsonAccess.requireBoolean(origin, path, obj, "inherit_motion");
        return new ThrowSpec(speed, inherit);
    }

    private static EquipmentComponent decodeComponent(String origin, String path, JsonElement element) {
        JsonObject obj = JsonAccess.requireObject(origin, path, element);
        String type = JsonAccess.requireString(origin, path, obj, "type");
        switch (type) {
            case "pulse" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, PULSE_KEYS);
                JsonAccess.requirePresent(origin, path, obj, "type", "id", "period_ticks", "on_ticks");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                int period = JsonAccess.requireInt(origin, path, obj, "period_ticks", 2, 1200);
                int on = JsonAccess.requireInt(origin, path, obj, "on_ticks", 1, 1199);
                if (on >= period) {
                    JsonAccess.fail(origin, JsonAccess.child(path, "on_ticks"), "on_ticks 必须小于 period_ticks");
                }
                return new EquipmentComponent.Pulse(id, period, on);
            }
            case "recover" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, RECOVER_KEYS);
                JsonAccess.requirePresent(origin, path, obj, "type", "id", "access");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                String rawAccess = JsonAccess.requireString(origin, path, obj, "access");
                EquipmentComponent.Recover.Access access = EquipmentComponent.Recover.Access.fromJson(rawAccess);
                if (access == null) {
                    JsonAccess.fail(origin, JsonAccess.child(path, "access"), "access 只支持 owner: " + rawAccess);
                }
                return new EquipmentComponent.Recover(id, access);
            }
            case "respawn_point" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, RESPAWN_KEYS);
                JsonAccess.requirePresent(origin, path, obj,
                        "type", "id", "audience", "uses", "survive_owner_death");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                String rawAudience = JsonAccess.requireString(origin, path, obj, "audience");
                EquipmentComponent.RespawnPoint.Audience audience =
                        EquipmentComponent.RespawnPoint.Audience.fromJson(rawAudience);
                if (audience == null) {
                    JsonAccess.fail(origin, JsonAccess.child(path, "audience"),
                            "audience 只支持 owner 或 owner_or_squad: " + rawAudience);
                }
                int uses = JsonAccess.requireInt(origin, path, obj, "uses", 1, 64);
                boolean survive = JsonAccess.requireBoolean(origin, path, obj, "survive_owner_death");
                return new EquipmentComponent.RespawnPoint(id, audience, uses, survive);
            }
            default -> {
                JsonAccess.fail(origin, JsonAccess.child(path, "type"), "未知组件类型: " + type);
                return null;
            }
        }
    }

    /** 按 schema 字段顺序写出定义；省略的可选字段保持省略。 */
    public static JsonObject encode(EquipmentDefinition definition) {
        JsonObject obj = new JsonObject();
        obj.addProperty("schema_version", EquipmentDefinition.SCHEMA_VERSION);
        obj.addProperty("kind", definition.kind().jsonName());
        obj.addProperty("cooldown_ticks", definition.cooldownTicks());
        if (definition.throwSpec() != null) {
            obj.add("throw", encodeThrow(definition.throwSpec()));
        }
        if (definition.isNative()) {
            if (definition.structureModel() != null) {
                obj.addProperty("structure_model", definition.structureModel().toString());
            }
            if (definition.launcher() != null) {
                obj.add("launcher", LauncherCodec.encode(definition.launcher()));
            }
            obj.addProperty("rvp_weapon", definition.rvpWeapon().toString());
        } else {
            obj.addProperty("lifetime_ticks", definition.lifetimeTicks());
            JsonArray components = new JsonArray();
            for (EquipmentComponent component : definition.components()) {
                components.add(encodeComponent(component));
            }
            obj.add("components", components);
            if (definition.structureModel() != null) {
                obj.addProperty("structure_model", definition.structureModel().toString());
            }
        }
        return obj;
    }

    /** 发射器配置块双向编解码（供客户端同步网络包复用）。 */
    public static LauncherSpec decodeLauncher(String origin, String launcherJson) {
        return LauncherCodec.decode(origin, "/launcher", StrictJson.parse(origin, launcherJson));
    }

    public static String encodeLauncher(LauncherSpec spec) {
        return LauncherCodec.encode(spec).toString();
    }

    private static JsonObject encodeThrow(ThrowSpec spec) {
        JsonObject obj = new JsonObject();
        obj.addProperty("speed_blocks_per_tick", spec.speedBlocksPerTick());
        obj.addProperty("inherit_motion", spec.inheritMotion());
        return obj;
    }

    private static JsonObject encodeComponent(EquipmentComponent component) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", component.id());
        obj.addProperty("type", component.type());
        if (component instanceof EquipmentComponent.Pulse pulse) {
            obj.addProperty("period_ticks", pulse.periodTicks());
            obj.addProperty("on_ticks", pulse.onTicks());
        } else if (component instanceof EquipmentComponent.Recover recover) {
            obj.addProperty("access", recover.access().jsonName());
        } else if (component instanceof EquipmentComponent.RespawnPoint respawn) {
            obj.addProperty("audience", respawn.audience().jsonName());
            obj.addProperty("uses", respawn.uses());
            obj.addProperty("survive_owner_death", respawn.surviveOwnerDeath());
        }
        return obj;
    }
}
