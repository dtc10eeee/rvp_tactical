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
            Set.of("schema_version", "kind", "cooldown_ticks", "throw", "rvp_weapon", "structure_model", "launcher", "hidden");
    private static final Set<String> MANAGED_KEYS =
            Set.of("schema_version", "kind", "cooldown_ticks", "lifetime_ticks", "components", "throw", "structure_model", "hidden");
    private static final Set<String> THROW_KEYS = Set.of("speed_blocks_per_tick", "inherit_motion");
    private static final Set<String> PULSE_KEYS = Set.of("type", "id", "period_ticks", "on_ticks");
    private static final Set<String> RECOVER_KEYS = Set.of("type", "id", "access");
    private static final Set<String> RESPAWN_KEYS =
            Set.of("type", "id", "audience", "uses", "survive_owner_death");
    private static final Set<String> SENTRY_KEYS = Set.of(
            "type", "id", "range", "fire_interval_ticks", "damage", "min_range",
            "target_living", "target_vehicles", "require_line_of_sight");
    private static final Set<String> MOTION_KEYS = Set.of(
            "type", "id", "range", "scan_interval_ticks", "min_speed",
            "detect_living", "detect_vehicles", "hostile_only", "alert_cooldown_ticks");
    private static final Set<String> APS_KEYS = Set.of(
            "type", "id", "detect_radius", "intercept_radius", "cooldown_ticks",
            "ammo_max", "reload_ticks", "approach_angle_deg");
    private static final Set<String> MEDICAL_KEYS = Set.of("type", "id", "heal_amount", "uses", "reuse_cooldown_ticks");
    private static final Set<String> RADAR_KEYS = Set.of(
            "type", "id", "range", "min_altitude", "min_caliber", "mark_duration_ticks", "cooldown_ticks");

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
        boolean hidden = obj.has("hidden")
                && JsonAccess.requireBoolean(origin, basePath, obj, "hidden");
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
        return new EquipmentDefinition(id, kind, cooldown, throwSpec, weapon, null, List.of(), structureModel, launcher, hidden);
    }

    private static EquipmentDefinition decodeManaged(String origin, ResourceLocation id, String basePath, JsonObject obj) {
        JsonAccess.requireOnlyKeys(origin, basePath, obj, MANAGED_KEYS);
        JsonAccess.requirePresent(origin, basePath, obj, "schema_version", "kind", "cooldown_ticks", "components");
        JsonAccess.requireSchemaVersion(origin, basePath, obj);
        EquipmentKind kind = requireKind(origin, basePath, obj);
        int cooldown = JsonAccess.requireInt(origin, basePath, obj, "cooldown_ticks", 0, 12000);
        Integer lifetime = null;
        if (obj.has("lifetime_ticks")) {
            lifetime = JsonAccess.requireInt(origin, basePath, obj, "lifetime_ticks", 1, 72000);
        } else if (kind != EquipmentKind.CONSUMABLE) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "lifetime_ticks"), "缺少必填字段 lifetime_ticks");
        }
        ThrowSpec throwSpec = obj.has("throw")
                ? decodeThrow(origin, JsonAccess.child(basePath, "throw"), obj.get("throw"))
                : null;
        requireThrowMatchesKind(origin, basePath, kind, throwSpec);

        String componentsPath = JsonAccess.child(basePath, "components");
        JsonArray array = JsonAccess.requireArray(origin, componentsPath,
                JsonAccess.requireField(origin, basePath, obj, "components"));
        int size = array.size();
        int maxComponents = kind == EquipmentKind.DEVICE ? 4 : 2;
        if (size < 1 || size > maxComponents) {
            JsonAccess.fail(origin, componentsPath, "components 数量必须在 1.." + maxComponents);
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
        switch (kind) {
            case THROWABLE -> {
                if (components.size() != 1 || !(components.get(0) instanceof EquipmentComponent.Pulse)) {
                    JsonAccess.fail(origin, componentsPath, "投掷式自管设备只允许一个 pulse 组件");
                }
            }
            case DEVICE -> {
                if (pulseCount > 1) {
                    JsonAccess.fail(origin, componentsPath, "components 最多包含一个 pulse");
                }
                if (components.stream().noneMatch(EquipmentComponent::isBehavior)) {
                    JsonAccess.fail(origin, componentsPath, "放置设备必须至少包含一个行为组件");
                }
            }
            case CONSUMABLE -> {
                if (components.size() != 1 || !(components.get(0) instanceof EquipmentComponent.Medical)) {
                    JsonAccess.fail(origin, componentsPath, "直接使用型消耗品只允许一个 medical 组件");
                }
            }
            default -> {
                if (pulseCount != 1) {
                    JsonAccess.fail(origin, componentsPath, "components 必须且只能包含一个 pulse");
                }
            }
        }
        ResourceLocation structureModel = obj.has("structure_model")
                ? JsonAccess.requireId(origin, basePath, obj, "structure_model")
                : null;
        boolean hidden = obj.has("hidden")
                && JsonAccess.requireBoolean(origin, basePath, obj, "hidden");
        return new EquipmentDefinition(id, kind, cooldown, throwSpec, null, lifetime, components, structureModel,
                null, hidden);
    }

    private static EquipmentKind requireKind(String origin, String basePath, JsonObject obj) {
        String raw = JsonAccess.requireString(origin, basePath, obj, "kind");
        EquipmentKind kind = EquipmentKind.fromJson(raw);
        if (kind == null) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "kind"),
                    "kind 必须是 throwable、placeable、launcher、device 或 consumable: " + raw);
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

    private static double optionalDouble(String origin, String path, JsonObject obj, String key,
                                         double min, double max, double def) {
        if (!obj.has(key)) {
            return def;
        }
        return JsonAccess.requireDoubleValue(origin, JsonAccess.child(path, key), obj.get(key), min, false, max);
    }

    private static int optionalInt(String origin, String path, JsonObject obj, String key,
                                   int min, int max, int def) {
        if (!obj.has(key)) {
            return def;
        }
        return JsonAccess.requireInt(origin, path, obj, key, min, max);
    }

    private static boolean optionalBoolean(String origin, String path, JsonObject obj, String key, boolean def) {
        if (!obj.has(key)) {
            return def;
        }
        return JsonAccess.requireBoolean(origin, path, obj, key);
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
            // 以下行为组件在下方统一解码
            case "sentry_gun" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, SENTRY_KEYS);
                JsonAccess.requirePresent(origin, path, obj, "type", "id");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                double range = optionalDouble(origin, path, obj, "range", 1.0, 256.0, 24.0);
                int interval = optionalInt(origin, path, obj, "fire_interval_ticks", 1, 1200, 10);
                double damage = optionalDouble(origin, path, obj, "damage", 0.0, 10000.0, 6.0);
                double minRange = optionalDouble(origin, path, obj, "min_range", 0.0, 256.0, 0.0);
                boolean living = optionalBoolean(origin, path, obj, "target_living", true);
                boolean vehicles = optionalBoolean(origin, path, obj, "target_vehicles", true);
                boolean los = optionalBoolean(origin, path, obj, "require_line_of_sight", true);
                if (minRange >= range) {
                    JsonAccess.fail(origin, JsonAccess.child(path, "min_range"), "min_range 必须小于 range");
                }
                return new EquipmentComponent.SentryGun(id, range, interval, damage, minRange, living, vehicles, los);
            }
            case "motion_sensor" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, MOTION_KEYS);
                JsonAccess.requirePresent(origin, path, obj, "type", "id");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                double range = optionalDouble(origin, path, obj, "range", 1.0, 256.0, 12.0);
                int interval = optionalInt(origin, path, obj, "scan_interval_ticks", 1, 1200, 10);
                double minSpeed = optionalDouble(origin, path, obj, "min_speed", 0.0, 16.0, 0.08);
                boolean living = optionalBoolean(origin, path, obj, "detect_living", true);
                boolean vehicles = optionalBoolean(origin, path, obj, "detect_vehicles", true);
                boolean hostileOnly = optionalBoolean(origin, path, obj, "hostile_only", true);
                int alertCooldown = optionalInt(origin, path, obj, "alert_cooldown_ticks", 0, 1200, 20);
                return new EquipmentComponent.MotionSensor(id, range, interval, minSpeed, living, vehicles,
                        hostileOnly, alertCooldown);
            }
            case "placed_aps" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, APS_KEYS);
                JsonAccess.requirePresent(origin, path, obj, "type", "id");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                double detectRadius = optionalDouble(origin, path, obj, "detect_radius", 0.5, 64.0, 6.0);
                double interceptRadius = optionalDouble(origin, path, obj, "intercept_radius", 0.5, 64.0, 4.0);
                int cooldown = optionalInt(origin, path, obj, "cooldown_ticks", 0, 1200, 20);
                int ammoMax = optionalInt(origin, path, obj, "ammo_max", 1, 64, 4);
                int reloadTicks = optionalInt(origin, path, obj, "reload_ticks", 1, 7200, 120);
                double approachAngle = optionalDouble(origin, path, obj, "approach_angle_deg", 1.0, 180.0, 75.0);
                if (interceptRadius > detectRadius) {
                    JsonAccess.fail(origin, JsonAccess.child(path, "intercept_radius"), "intercept_radius 不能大于 detect_radius");
                }
                return new EquipmentComponent.PlacedAps(id, detectRadius, interceptRadius, cooldown,
                        ammoMax, reloadTicks, approachAngle);
            }
            case "medical" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, MEDICAL_KEYS);
                JsonAccess.requirePresent(origin, path, obj, "type", "id", "heal_amount");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                double heal = optionalDouble(origin, path, obj, "heal_amount", 0.0, 1000.0, 6.0);
                int uses = optionalInt(origin, path, obj, "uses", 1, 64, 4);
                int cooldown = optionalInt(origin, path, obj, "reuse_cooldown_ticks", 0, 1200, 20);
                return new EquipmentComponent.Medical(id, heal, uses, cooldown);
            }
            case "counter_battery_radar" -> {
                JsonAccess.requireOnlyKeys(origin, path, obj, RADAR_KEYS);
                JsonAccess.requirePresent(origin, path, obj, "type", "id");
                String id = JsonAccess.requirePartId(origin, path, obj, "id");
                double range = optionalDouble(origin, path, obj, "range", 8.0, 1024.0, 128.0);
                double minAltitude = optionalDouble(origin, path, obj, "min_altitude", 0.0, 256.0, 5.0);
                double minCaliber = optionalDouble(origin, path, obj, "min_caliber", 0.0, 1000.0, 25.0);
                int markDuration = optionalInt(origin, path, obj, "mark_duration_ticks", 1, 1200, 100);
                int cooldown = optionalInt(origin, path, obj, "cooldown_ticks", 0, 7200, 140);
                return new EquipmentComponent.CounterBatteryRadar(id, range, minAltitude, minCaliber,
                        markDuration, cooldown);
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
        if (definition.hidden()) {
            obj.addProperty("hidden", true);
        }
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
            if (definition.lifetimeTicks() != null) {
                obj.addProperty("lifetime_ticks", definition.lifetimeTicks());
            }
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
        } else if (component instanceof EquipmentComponent.SentryGun sentry) {
            obj.addProperty("range", sentry.range());
            obj.addProperty("fire_interval_ticks", sentry.fireIntervalTicks());
            obj.addProperty("damage", sentry.damage());
            obj.addProperty("min_range", sentry.minRange());
            obj.addProperty("target_living", sentry.targetLiving());
            obj.addProperty("target_vehicles", sentry.targetVehicles());
            obj.addProperty("require_line_of_sight", sentry.requireLineOfSight());
        } else if (component instanceof EquipmentComponent.MotionSensor motion) {
            obj.addProperty("range", motion.range());
            obj.addProperty("scan_interval_ticks", motion.scanIntervalTicks());
            obj.addProperty("min_speed", motion.minSpeed());
            obj.addProperty("detect_living", motion.detectLiving());
            obj.addProperty("detect_vehicles", motion.detectVehicles());
            obj.addProperty("hostile_only", motion.hostileOnly());
            obj.addProperty("alert_cooldown_ticks", motion.alertCooldownTicks());
        } else if (component instanceof EquipmentComponent.PlacedAps aps) {
            obj.addProperty("detect_radius", aps.detectRadius());
            obj.addProperty("intercept_radius", aps.interceptRadius());
            obj.addProperty("cooldown_ticks", aps.cooldownTicks());
            obj.addProperty("ammo_max", aps.ammoMax());
            obj.addProperty("reload_ticks", aps.reloadTicks());
            obj.addProperty("approach_angle_deg", aps.approachAngleDeg());
        } else if (component instanceof EquipmentComponent.Medical medical) {
            obj.addProperty("heal_amount", medical.healAmount());
            obj.addProperty("uses", medical.uses());
            obj.addProperty("reuse_cooldown_ticks", medical.reuseCooldownTicks());
        } else if (component instanceof EquipmentComponent.CounterBatteryRadar radar) {
            obj.addProperty("range", radar.range());
            obj.addProperty("min_altitude", radar.minAltitude());
            obj.addProperty("min_caliber", radar.minCaliber());
            obj.addProperty("mark_duration_ticks", radar.markDurationTicks());
            obj.addProperty("cooldown_ticks", radar.cooldownTicks());
        }
        return obj;
    }
}
