package org.ywzj.rvp.tactical.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** 发射器配置块（equipment JSON 的 {@code launcher} 字段）的严格编解码。 */
final class LauncherCodec {

    private static final Set<String> KEYS = Set.of(
            "fire_modes", "default_mode", "magazine_size", "reload_ticks", "fire_interval_ticks", "prepare_ticks",
            "ammo_item", "zoom_levels", "default_zoom_index", "thermal", "lock", "muzzle_offset", "backblast",
            "animations", "ui", "hip_fire", "require_scope", "move_speed_factor");
    /** 基础散布、移动增量和腾空增量，均为度。 */
    private static final Set<String> HIP_FIRE_KEYS = Set.of("base", "movement", "airborne");
    private static final Set<String> MODE_KEYS = Set.of("id", "name_key", "rvp_weapon", "min_range", "laser_designator", "command_guidance");
    private static final Set<String> THERMAL_KEYS = Set.of("available", "default_on");
    private static final Set<String> LOCK_KEYS = Set.of("required", "targets");
    private static final Set<String> BACKBLAST_KEYS = Set.of("enabled", "length", "damage", "particle_count");
    private static final Set<String> ANIM_KEYS = Set.of("clips", "events");
    private static final Set<String> CLIP_KEYS = Set.of("idle", "equip", "aim_in", "aim_out", "fire", "reload", "holster");
    private static final Set<String> EVENT_KEYS = Set.of("scope_ready", "launch", "reload_sound", "reload_insert", "reload_complete");
    private static final Set<String> UI_KEYS = Set.of("scope", "lock", "contacts");
    private static final Set<String> SCOPE_KEYS = Set.of("layout", "day", "overlay");
    private static final Set<String> CONTACTS_KEYS = Set.of("range");
    private static final Set<String> LOCK_UI_KEYS = Set.of("brackets", "seeker");
    private static final Set<String> BRACKET_KEYS = Set.of(
            "min_half_w", "min_half_h", "max_half_w", "max_half_h", "corner_w", "corner_h", "line_width",
            "color", "locked_color", "blink_ticks", "crosshair_from");
    private static final Set<String> SEEKER_KEYS = Set.of(
            "max_radius", "progress_radius", "locked_radius", "thickness",
            "color", "locked_color", "pulse_period_ticks");
    private static final Set<String> LAYOUTS = Set.of(LauncherSpec.LAYOUT_CLU, LauncherSpec.LAYOUT_SEEKER, LauncherSpec.LAYOUT_OPTIC, LauncherSpec.LAYOUT_IRON);
    private static final Pattern TEXTURE = Pattern.compile("^[a-z0-9_.-]+:textures/.+[.]png$");
    private static final Set<String> TARGET_CATEGORIES = Set.of("air_vehicle", "ground_vehicle", "any_vehicle", "living");

    private LauncherCodec() {}

    static LauncherSpec decode(String origin, String basePath, JsonElement element) {
        JsonObject obj = JsonAccess.requireObject(origin, basePath, element);
        JsonAccess.requireOnlyKeys(origin, basePath, obj, KEYS);
        JsonAccess.requirePresent(origin, basePath, obj,
                "fire_modes", "default_mode", "reload_ticks", "ammo_item");

        JsonArray modesArray = JsonAccess.requireArray(origin, JsonAccess.child(basePath, "fire_modes"),
                JsonAccess.requireField(origin, basePath, obj, "fire_modes"));
        if (modesArray.isEmpty() || modesArray.size() > 8) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "fire_modes"), "fire_modes 数量必须在 1..8");
        }
        List<LauncherSpec.FireMode> modes = new ArrayList<>();
        Set<String> modeIds = new LinkedHashSet<>();
        for (int i = 0; i < modesArray.size(); i++) {
            String modePath = JsonAccess.index(JsonAccess.child(basePath, "fire_modes"), i);
            JsonObject modeObj = JsonAccess.requireObject(origin, modePath, modesArray.get(i));
            JsonAccess.requireOnlyKeys(origin, modePath, modeObj, MODE_KEYS);
            JsonAccess.requirePresent(origin, modePath, modeObj, "id", "name_key", "rvp_weapon");
            String modeId = JsonAccess.requireString(origin, modePath, modeObj, "id");
            if (!modeId.matches("^[a-z][a-z0-9_]{0,31}$")) {
                JsonAccess.fail(origin, JsonAccess.child(modePath, "id"), "模式 id 必须匹配 ^[a-z][a-z0-9_]{0,31}$: " + modeId);
            }
            if (!modeIds.add(modeId)) {
                JsonAccess.fail(origin, JsonAccess.child(modePath, "id"), "模式 id 重复: " + modeId);
            }
            String nameKey = JsonAccess.requireString(origin, modePath, modeObj, "name_key");
            if (nameKey.isBlank() || nameKey.length() > 128) {
                JsonAccess.fail(origin, JsonAccess.child(modePath, "name_key"), "name_key 长度必须在 1..128");
            }
            ResourceLocation weapon = JsonAccess.requireId(origin, modePath, modeObj, "rvp_weapon");
            double minRange = modeObj.has("min_range")
                    ? JsonAccess.requireDoubleValue(origin, JsonAccess.child(modePath, "min_range"),
                    modeObj.get("min_range"), 0.0, false, 1024.0)
                    : 0.0D;
            boolean laser = modeObj.has("laser_designator")
                    && JsonAccess.requireBoolean(origin, modePath, modeObj, "laser_designator");
            boolean command = modeObj.has("command_guidance")
                    && JsonAccess.requireBoolean(origin, modePath, modeObj, "command_guidance");
            if (command && laser) JsonAccess.fail(origin, modePath, "指令制导与激光照射不能同时启用");
            modes.add(new LauncherSpec.FireMode(modeId, nameKey, weapon, minRange, laser, command));
        }
        String defaultMode = JsonAccess.requireString(origin, basePath, obj, "default_mode");
        if (!modeIds.contains(defaultMode)) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "default_mode"), "default_mode 不在 fire_modes 中: " + defaultMode);
        }

        int magazine = obj.has("magazine_size")
                ? JsonAccess.requireInt(origin, basePath, obj, "magazine_size", 1, 1)
                : 1;
        int reloadTicks = JsonAccess.requireInt(origin, basePath, obj, "reload_ticks", 1, 1200);
        int fireInterval = obj.has("fire_interval_ticks")
                ? JsonAccess.requireInt(origin, basePath, obj, "fire_interval_ticks", 1, 1200)
                : 10;
        int prepareTicks = obj.has("prepare_ticks")
                ? JsonAccess.requireInt(origin, basePath, obj, "prepare_ticks", 0, 200)
                : 0;
        ResourceLocation ammoItem = JsonAccess.requireId(origin, basePath, obj, "ammo_item");

        List<Double> zoomLevels = new ArrayList<>();
        if (obj.has("zoom_levels")) {
            String zoomPath = JsonAccess.child(basePath, "zoom_levels");
            JsonArray array = JsonAccess.requireArray(origin, zoomPath, obj.get("zoom_levels"));
            if (array.isEmpty() || array.size() > 8) {
                JsonAccess.fail(origin, zoomPath, "zoom_levels 数量必须在 1..8");
            }
            for (int i = 0; i < array.size(); i++) {
                zoomLevels.add(JsonAccess.requireDoubleValue(origin, JsonAccess.index(zoomPath, i),
                        array.get(i), 1.0, false, 32.0));
            }
        } else {
            zoomLevels.add(1.0D);
        }
        int defaultZoom = obj.has("default_zoom_index")
                ? JsonAccess.requireInt(origin, basePath, obj, "default_zoom_index", 0, zoomLevels.size() - 1)
                : 0;

        boolean thermalAvailable = false;
        boolean thermalDefaultOn = false;
        if (obj.has("thermal")) {
            String thermalPath = JsonAccess.child(basePath, "thermal");
            JsonObject thermal = JsonAccess.requireObject(origin, thermalPath, obj.get("thermal"));
            JsonAccess.requireOnlyKeys(origin, thermalPath, thermal, THERMAL_KEYS);
            JsonAccess.requirePresent(origin, thermalPath, thermal, "available");
            thermalAvailable = JsonAccess.requireBoolean(origin, thermalPath, thermal, "available");
            thermalDefaultOn = thermal.has("default_on")
                    && JsonAccess.requireBoolean(origin, thermalPath, thermal, "default_on");
            if (thermalDefaultOn && !thermalAvailable) {
                JsonAccess.fail(origin, JsonAccess.child(thermalPath, "default_on"), "热成像不可用时不能默认开启");
            }
        }

        boolean lockRequired = true;
        List<String> lockTargets = new ArrayList<>();
        if (obj.has("lock")) {
            String lockPath = JsonAccess.child(basePath, "lock");
            JsonObject lock = JsonAccess.requireObject(origin, lockPath, obj.get("lock"));
            JsonAccess.requireOnlyKeys(origin, lockPath, lock, LOCK_KEYS);
            if (lock.has("required")) {
                lockRequired = JsonAccess.requireBoolean(origin, lockPath, lock, "required");
            }
            if (lock.has("targets")) {
                String targetsPath = JsonAccess.child(lockPath, "targets");
                JsonArray targets = JsonAccess.requireArray(origin, targetsPath, lock.get("targets"));
                if (targets.isEmpty() || targets.size() > 4) {
                    JsonAccess.fail(origin, targetsPath, "targets 数量必须在 1..4");
                }
                for (int i = 0; i < targets.size(); i++) {
                    String value = JsonAccess.requireStringValue(origin, JsonAccess.index(targetsPath, i), targets.get(i));
                    if (!TARGET_CATEGORIES.contains(value)) {
                        JsonAccess.fail(origin, JsonAccess.index(targetsPath, i), "未知目标类别: " + value);
                    }
                    lockTargets.add(value);
                }
            } else {
                lockTargets.add("any_vehicle");
            }
        } else {
            lockRequired = false;
        }

        LauncherSpec.HipFire hip = LauncherSpec.HipFire.DEFAULT;
        if (obj.has("hip_fire")) {
            String path = JsonAccess.child(basePath, "hip_fire");
            JsonObject fields = JsonAccess.requireObject(origin, path, obj.get("hip_fire"));
            JsonAccess.requireOnlyKeys(origin, path, fields, HIP_FIRE_KEYS);
            hip = new LauncherSpec.HipFire(
                    doubleField(origin, path, fields, "base", 0, 20, hip.base()),
                    doubleField(origin, path, fields, "movement", 0, 20, hip.movement()),
                    doubleField(origin, path, fields, "airborne", 0, 20, hip.airborne()));
        }

        LauncherSpec.Vec3 muzzle = new LauncherSpec.Vec3(0.0D, 0.0D, 0.0D);
        if (obj.has("muzzle_offset")) {
            muzzle = decodeVec3(origin, JsonAccess.child(basePath, "muzzle_offset"), obj.get("muzzle_offset"));
        }

        LauncherSpec.Backblast backblast = new LauncherSpec.Backblast(false, 0.0D, 0.0D, 0);
        if (obj.has("backblast")) {
            String backPath = JsonAccess.child(basePath, "backblast");
            JsonObject back = JsonAccess.requireObject(origin, backPath, obj.get("backblast"));
            JsonAccess.requireOnlyKeys(origin, backPath, back, BACKBLAST_KEYS);
            boolean enabled = back.has("enabled") && JsonAccess.requireBoolean(origin, backPath, back, "enabled");
            double length = back.has("length")
                    ? JsonAccess.requireDoubleValue(origin, JsonAccess.child(backPath, "length"),
                    back.get("length"), 0.0, false, 16.0)
                    : 0.0D;
            double damage = back.has("damage")
                    ? JsonAccess.requireDoubleValue(origin, JsonAccess.child(backPath, "damage"),
                    back.get("damage"), 0.0, false, 200.0)
                    : 0.0D;
            int particles = back.has("particle_count")
                    ? JsonAccess.requireInt(origin, backPath, back, "particle_count", 0, 256)
                    : 0;
            backblast = new LauncherSpec.Backblast(enabled, length, damage, particles);
        }

        Map<String, String> clips = new LinkedHashMap<>();
        Map<String, Double> events = new LinkedHashMap<>();
        if (obj.has("animations")) {
            String animPath = JsonAccess.child(basePath, "animations");
            JsonObject anim = JsonAccess.requireObject(origin, animPath, obj.get("animations"));
            JsonAccess.requireOnlyKeys(origin, animPath, anim, ANIM_KEYS);
            if (anim.has("clips")) {
                JsonObject clipsObj = JsonAccess.requireObject(origin, JsonAccess.child(animPath, "clips"), anim.get("clips"));
                JsonAccess.requireOnlyKeys(origin, JsonAccess.child(animPath, "clips"), clipsObj, CLIP_KEYS);
                for (String key : CLIP_KEYS) {
                    if (clipsObj.has(key)) {
                        clips.put(key, JsonAccess.requireString(origin, JsonAccess.child(animPath, "clips") + "/" + key, clipsObj, key));
                    }
                }
            }
            if (anim.has("events")) {
                JsonObject eventsObj = JsonAccess.requireObject(origin, JsonAccess.child(animPath, "events"), anim.get("events"));
                JsonAccess.requireOnlyKeys(origin, JsonAccess.child(animPath, "events"), eventsObj, EVENT_KEYS);
                for (String key : EVENT_KEYS) {
                    if (eventsObj.has(key)) {
                        events.put(key, JsonAccess.requireDoubleValue(origin,
                                JsonAccess.child(animPath, "events") + "/" + key,
                                eventsObj.get(key), 0.0, false, 30.0));
                    }
                }
            }
        }

        LauncherSpec.UiSpec ui = null;
        if (obj.has("ui")) {
            ui = decodeUi(origin, JsonAccess.child(basePath, "ui"), obj.get("ui"));
        }
        boolean requireScope = obj.has("require_scope")
                && JsonAccess.requireBoolean(origin, basePath, obj, "require_scope");
        double moveSpeedFactor = doubleField(origin, basePath, obj, "move_speed_factor", 0.05, 1.0, 1.0D);
        return new LauncherSpec(modes, defaultMode, magazine, reloadTicks, fireInterval, prepareTicks, ammoItem,
                zoomLevels, defaultZoom, thermalAvailable, thermalDefaultOn, lockRequired, lockTargets, hip,
                muzzle, backblast, new LauncherSpec.AnimationSpec(clips, events), ui, requireScope, moveSpeedFactor);
    }

    private static LauncherSpec.Vec3 decodeVec3(String origin, String path, JsonElement element) {
        JsonArray array = JsonAccess.requireArray(origin, path, element);
        if (array.size() != 3) {
            JsonAccess.fail(origin, path, "必须是恰好 3 个数字的数组");
        }
        double[] values = new double[3];
        for (int i = 0; i < 3; i++) {
            values[i] = JsonAccess.requireDoubleValue(origin, JsonAccess.index(path, i),
                    array.get(i), -8.0, false, 8.0);
        }
        return new LauncherSpec.Vec3(values[0], values[1], values[2]);
    }

    private static LauncherSpec.UiSpec decodeUi(String origin, String basePath, JsonElement element) {
        JsonObject obj = JsonAccess.requireObject(origin, basePath, element);
        JsonAccess.requireOnlyKeys(origin, basePath, obj, UI_KEYS);
        JsonAccess.requirePresent(origin, basePath, obj, "scope");
        String scopePath = JsonAccess.child(basePath, "scope");
        JsonObject scope = JsonAccess.requireObject(origin, scopePath, obj.get("scope"));
        JsonAccess.requireOnlyKeys(origin, scopePath, scope, SCOPE_KEYS);
        JsonAccess.requirePresent(origin, scopePath, scope, "layout");
        String layout = JsonAccess.requireString(origin, scopePath, scope, "layout");
        if (!LAYOUTS.contains(layout)) {
            JsonAccess.fail(origin, JsonAccess.child(scopePath, "layout"),
                    "layout 只接受 " + LAYOUTS + ": " + layout);
        }
        boolean iron = LauncherSpec.LAYOUT_IRON.equals(layout);
        if (iron && (scope.has("day") || scope.has("overlay"))) {
            JsonAccess.fail(origin, scopePath, "机瞄不接受镜片纹理");
        }
        ResourceLocation day = iron ? null : decodeTexture(origin, JsonAccess.child(scopePath, "day"),
                JsonAccess.requireString(origin, scopePath, scope, "day"));
        ResourceLocation overlay = scope.has("overlay")
                ? decodeTexture(origin, JsonAccess.child(scopePath, "overlay"),
                JsonAccess.requireString(origin, scopePath, scope, "overlay"))
                : null;
        if (LauncherSpec.LAYOUT_CLU.equals(layout) && overlay == null) {
            JsonAccess.fail(origin, JsonAccess.child(scopePath, "overlay"), "clu 布局必须提供状态图标叠加片 overlay");
        }

        LauncherSpec.Contacts contacts = new LauncherSpec.Contacts(512.0D);
        if (obj.has("contacts")) {
            String contactsPath = JsonAccess.child(basePath, "contacts");
            JsonObject c = JsonAccess.requireObject(origin, contactsPath, obj.get("contacts"));
            JsonAccess.requireOnlyKeys(origin, contactsPath, c, CONTACTS_KEYS);
            double range = c.has("range")
                    ? JsonAccess.requireDoubleValue(origin, JsonAccess.child(contactsPath, "range"),
                    c.get("range"), 0.0, false, 2048.0)
                    : 512.0D;
            contacts = new LauncherSpec.Contacts(range);
        }

        LauncherSpec.LockUi lock = null;
        if (obj.has("lock")) {
            String lockPath = JsonAccess.child(basePath, "lock");
            JsonObject lockObj = JsonAccess.requireObject(origin, lockPath, obj.get("lock"));
            JsonAccess.requireOnlyKeys(origin, lockPath, lockObj, LOCK_UI_KEYS);
            LauncherSpec.Brackets brackets = null;
            if (lockObj.has("brackets")) {
                String path = JsonAccess.child(lockPath, "brackets");
                JsonObject b = JsonAccess.requireObject(origin, path, lockObj.get("brackets"));
                JsonAccess.requireOnlyKeys(origin, path, b, BRACKET_KEYS);
                brackets = new LauncherSpec.Brackets(
                        doubleField(origin, path, b, "min_half_w", 1.0, 512.0, 22.0),
                        doubleField(origin, path, b, "min_half_h", 1.0, 512.0, 16.0),
                        doubleField(origin, path, b, "max_half_w", 1.0, 1024.0, 64.0),
                        doubleField(origin, path, b, "max_half_h", 1.0, 1024.0, 64.0),
                        doubleField(origin, path, b, "corner_w", 1.0, 256.0, 12.0),
                        doubleField(origin, path, b, "corner_h", 1.0, 256.0, 12.0),
                        intField(origin, path, b, "line_width", 1, 16, 2),
                        colorField(origin, path, b, "color", 0xFF6CFF8A),
                        colorField(origin, path, b, "locked_color", 0xFFFF4040),
                        intField(origin, path, b, "blink_ticks", 0, 40, 3),
                        doubleField(origin, path, b, "crosshair_from", 0.0, 1.0, 0.5));
            }
            LauncherSpec.SeekerCircle seeker = null;
            if (lockObj.has("seeker")) {
                String path = JsonAccess.child(lockPath, "seeker");
                JsonObject s = JsonAccess.requireObject(origin, path, lockObj.get("seeker"));
                JsonAccess.requireOnlyKeys(origin, path, s, SEEKER_KEYS);
                seeker = new LauncherSpec.SeekerCircle(
                        doubleField(origin, path, s, "max_radius", 2.0, 256.0, 15.0),
                        doubleField(origin, path, s, "progress_radius", 1.0, 256.0, 8.0),
                        doubleField(origin, path, s, "locked_radius", 1.0, 256.0, 15.0),
                        doubleField(origin, path, s, "thickness", 0.001, 0.5, 0.03),
                        colorField(origin, path, s, "color", 0xFFFFFFFF),
                        colorField(origin, path, s, "locked_color", 0xFFFF0000),
                        intField(origin, path, s, "pulse_period_ticks", 2, 40, 10));
            }
            lock = new LauncherSpec.LockUi(brackets, seeker);
        }
        return new LauncherSpec.UiSpec(new LauncherSpec.ScopeUi(layout, day, overlay), lock, contacts);
    }

    private static ResourceLocation decodeTexture(String origin, String path, String raw) {
        if (!TEXTURE.matcher(raw).matches()) {
            JsonAccess.fail(origin, path, "贴图必须是 <namespace>:textures/....png: " + raw);
        }
        return JsonAccess.parseId(origin, path, raw);
    }

    private static double doubleField(String origin, String path, JsonObject obj, String key, double min, double max, double def) {
        if (!obj.has(key)) {
            return def;
        }
        return JsonAccess.requireDoubleValue(origin, JsonAccess.child(path, key), obj.get(key), min, false, max);
    }

    private static int intField(String origin, String path, JsonObject obj, String key, int min, int max, int def) {
        if (!obj.has(key)) {
            return def;
        }
        return JsonAccess.requireInt(origin, path, obj, key, min, max);
    }

    private static int colorField(String origin, String path, JsonObject obj, String key, int def) {
        if (!obj.has(key)) {
            return def;
        }
        String raw = JsonAccess.requireString(origin, path, obj, key).trim();
        String hex = raw.startsWith("#") ? raw.substring(1) : raw;
        if (hex.length() == 6) {
            hex = "FF" + hex;
        }
        if (hex.length() != 8) {
            JsonAccess.fail(origin, JsonAccess.child(path, key), "颜色必须是 #RRGGBB 或 #AARRGGBB: " + raw);
        }
        try {
            return (int) Long.parseLong(hex, 16);
        } catch (NumberFormatException e) {
            JsonAccess.fail(origin, JsonAccess.child(path, key), "非法颜色: " + raw);
            return def;
        }
    }

    static JsonObject encode(LauncherSpec spec) {
        JsonObject obj = new JsonObject();
        JsonArray modes = new JsonArray();
        for (LauncherSpec.FireMode mode : spec.fireModes()) {
            JsonObject m = new JsonObject();
            m.addProperty("id", mode.id());
            m.addProperty("name_key", mode.nameKey());
            m.addProperty("rvp_weapon", mode.weapon().toString());
            if (mode.minRange() > 0.0D) {
                m.addProperty("min_range", mode.minRange());
            }
            if (mode.commandGuidance()) m.addProperty("command_guidance", true);
            if (mode.laserDesignator()) m.addProperty("laser_designator", true);
            modes.add(m);
        }
        obj.add("fire_modes", modes);
        obj.addProperty("default_mode", spec.defaultMode());
        obj.addProperty("magazine_size", spec.magazineSize());
        obj.addProperty("reload_ticks", spec.reloadTicks());
        obj.addProperty("fire_interval_ticks", spec.fireIntervalTicks());
        obj.addProperty("prepare_ticks", spec.prepareTicks());
        obj.addProperty("ammo_item", spec.ammoItem().toString());
        JsonArray zooms = new JsonArray();
        for (double zoom : spec.zoomLevels()) {
            zooms.add(zoom);
        }
        obj.add("zoom_levels", zooms);
        obj.addProperty("default_zoom_index", spec.defaultZoomIndex());
        JsonObject thermal = new JsonObject();
        thermal.addProperty("available", spec.thermalAvailable());
        thermal.addProperty("default_on", spec.thermalDefaultOn());
        obj.add("thermal", thermal);
        JsonObject lock = new JsonObject();
        lock.addProperty("required", spec.lockRequired());
        JsonArray targets = new JsonArray();
        for (String target : spec.lockTargets()) {
            targets.add(target);
        }
        if (!targets.isEmpty()) lock.add("targets", targets);
        obj.add("lock", lock);
        if (!spec.hipFire().equals(LauncherSpec.HipFire.DEFAULT)) {
            JsonObject hip = new JsonObject();
            hip.addProperty("base", spec.hipFire().base());
            hip.addProperty("movement", spec.hipFire().movement());
            hip.addProperty("airborne", spec.hipFire().airborne());
            obj.add("hip_fire", hip);
        }
        JsonArray muzzle = new JsonArray();
        muzzle.add(spec.muzzleOffset().x());
        muzzle.add(spec.muzzleOffset().y());
        muzzle.add(spec.muzzleOffset().z());
        obj.add("muzzle_offset", muzzle);
        JsonObject backblast = new JsonObject();
        backblast.addProperty("enabled", spec.backblast().enabled());
        backblast.addProperty("length", spec.backblast().length());
        backblast.addProperty("damage", spec.backblast().damage());
        backblast.addProperty("particle_count", spec.backblast().particleCount());
        obj.add("backblast", backblast);
        JsonObject animations = new JsonObject();
        JsonObject clips = new JsonObject();
        for (Map.Entry<String, String> entry : spec.animations().clips().entrySet()) {
            clips.addProperty(entry.getKey(), entry.getValue());
        }
        animations.add("clips", clips);
        JsonObject events = new JsonObject();
        for (Map.Entry<String, Double> entry : spec.animations().events().entrySet()) {
            events.addProperty(entry.getKey(), entry.getValue());
        }
        animations.add("events", events);
        obj.add("animations", animations);
        if (spec.ui() != null) {
            obj.add("ui", encodeUi(spec.ui()));
        }
        if (spec.requireScope()) {
            obj.addProperty("require_scope", true);
        }
        if (spec.moveSpeedFactor() != 1.0D) {
            obj.addProperty("move_speed_factor", spec.moveSpeedFactor());
        }
        return obj;
    }

    private static JsonObject encodeUi(LauncherSpec.UiSpec ui) {
        JsonObject obj = new JsonObject();
        JsonObject scope = new JsonObject();
        scope.addProperty("layout", ui.scope().layout());
        if (ui.scope().dayTexture() != null) scope.addProperty("day", ui.scope().dayTexture().toString());
        if (ui.scope().overlayTexture() != null) {
            scope.addProperty("overlay", ui.scope().overlayTexture().toString());
        }
        obj.add("scope", scope);
        if (ui.contacts() != null) {
            JsonObject contacts = new JsonObject();
            contacts.addProperty("range", ui.contacts().range());
            obj.add("contacts", contacts);
        }
        if (ui.lock() != null) {
            JsonObject lock = new JsonObject();
            LauncherSpec.Brackets br = ui.lock().brackets();
            if (br != null) {
                JsonObject b = new JsonObject();
                b.addProperty("min_half_w", br.minHalfWidth());
                b.addProperty("min_half_h", br.minHalfHeight());
                b.addProperty("max_half_w", br.maxHalfWidth());
                b.addProperty("max_half_h", br.maxHalfHeight());
                b.addProperty("corner_w", br.cornerWidth());
                b.addProperty("corner_h", br.cornerHeight());
                b.addProperty("line_width", br.lineWidth());
                b.addProperty("color", String.format("#%08X", br.color()));
                b.addProperty("locked_color", String.format("#%08X", br.lockedColor()));
                b.addProperty("blink_ticks", br.blinkTicks());
                b.addProperty("crosshair_from", br.crosshairFrom());
                lock.add("brackets", b);
            }
            LauncherSpec.SeekerCircle seeker = ui.lock().seeker();
            if (seeker != null) {
                JsonObject s = new JsonObject();
                s.addProperty("max_radius", seeker.maxRadius());
                s.addProperty("progress_radius", seeker.progressRadius());
                s.addProperty("locked_radius", seeker.lockedRadius());
                s.addProperty("thickness", seeker.thickness());
                s.addProperty("color", String.format("#%08X", seeker.color()));
                s.addProperty("locked_color", String.format("#%08X", seeker.lockedColor()));
                s.addProperty("pulse_period_ticks", seeker.pulsePeriodTicks());
                lock.add("seeker", s);
            }
            obj.add("lock", lock);
        }
        return obj;
    }
}
