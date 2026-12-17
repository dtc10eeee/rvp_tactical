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
            "animations", "ui");
    private static final Set<String> MODE_KEYS = Set.of("id", "name_key", "rvp_weapon");
    private static final Set<String> THERMAL_KEYS = Set.of("available", "default_on");
    private static final Set<String> LOCK_KEYS = Set.of("required", "targets");
    private static final Set<String> BACKBLAST_KEYS = Set.of("enabled", "length", "damage", "particle_count");
    private static final Set<String> ANIM_KEYS = Set.of("clips", "events");
    private static final Set<String> CLIP_KEYS = Set.of("idle", "equip", "aim_in", "aim_out", "fire", "reload", "holster");
    private static final Set<String> EVENT_KEYS = Set.of("scope_ready", "launch", "reload_insert", "reload_complete");
    private static final Set<String> UI_KEYS = Set.of("scope", "lock");
    private static final Set<String> SCOPE_KEYS = Set.of("day", "thermal");
    private static final Set<String> LOCK_UI_KEYS = Set.of("brackets", "bar", "distance", "frames");
    private static final Set<String> BRACKET_KEYS = Set.of(
            "min_half_w", "min_half_h", "max_half_w", "max_half_h", "corner_w", "corner_h", "line_width",
            "color", "locked_color", "blink_ticks", "crosshair_from", "show_from");
    private static final Set<String> BAR_KEYS = Set.of(
            "width", "height", "offset_x", "offset_y", "bg_color", "fill_color");
    private static final Set<String> DISTANCE_KEYS = Set.of("format", "offset_x", "offset_y", "color");
    private static final Set<String> FRAME_KEYS = Set.of("until", "texture", "size");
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
            modes.add(new LauncherSpec.FireMode(modeId, nameKey, weapon));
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
        if (thermalAvailable && (ui == null || ui.scope().thermalTexture() == null)) {
            JsonAccess.fail(origin, JsonAccess.child(basePath, "ui"),
                    "thermal.available=true 时 ui.scope.thermal 必须提供热成像贴图");
        }
        return new LauncherSpec(modes, defaultMode, magazine, reloadTicks, fireInterval, prepareTicks, ammoItem,
                zoomLevels, defaultZoom, thermalAvailable, thermalDefaultOn, lockRequired, lockTargets,
                muzzle, backblast, new LauncherSpec.AnimationSpec(clips, events), ui);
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
        JsonAccess.requirePresent(origin, scopePath, scope, "day");
        ResourceLocation day = decodeTexture(origin, JsonAccess.child(scopePath, "day"),
                JsonAccess.requireString(origin, scopePath, scope, "day"));
        ResourceLocation thermal = scope.has("thermal")
                ? decodeTexture(origin, JsonAccess.child(scopePath, "thermal"),
                JsonAccess.requireString(origin, scopePath, scope, "thermal"))
                : null;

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
                        doubleField(origin, path, b, "min_half_w", 1.0, 512.0, 25.0),
                        doubleField(origin, path, b, "min_half_h", 1.0, 512.0, 15.0),
                        doubleField(origin, path, b, "max_half_w", 1.0, 1024.0, 70.0),
                        doubleField(origin, path, b, "max_half_h", 1.0, 1024.0, 70.0),
                        doubleField(origin, path, b, "corner_w", 1.0, 256.0, 10.0),
                        doubleField(origin, path, b, "corner_h", 1.0, 256.0, 6.0),
                        intField(origin, path, b, "line_width", 1, 16, 2),
                        colorField(origin, path, b, "color", 0xFF3CFF8C),
                        colorField(origin, path, b, "locked_color", 0xFFFFD24A),
                        intField(origin, path, b, "blink_ticks", 0, 40, 6),
                        doubleField(origin, path, b, "crosshair_from", 0.0, 1.0, 0.5),
                        doubleField(origin, path, b, "show_from", 0.0, 1.0, 0.0));
            }
            LauncherSpec.Bar bar = null;
            if (lockObj.has("bar")) {
                String path = JsonAccess.child(lockPath, "bar");
                JsonObject b = JsonAccess.requireObject(origin, path, lockObj.get("bar"));
                JsonAccess.requireOnlyKeys(origin, path, b, BAR_KEYS);
                bar = new LauncherSpec.Bar(
                        intField(origin, path, b, "width", 1, 1024, 40),
                        intField(origin, path, b, "height", 1, 64, 5),
                        intField(origin, path, b, "offset_x", -2048, 2048, 0),
                        intField(origin, path, b, "offset_y", -2048, 2048, 40),
                        colorField(origin, path, b, "bg_color", 0xFF202A24),
                        colorField(origin, path, b, "fill_color", 0xFF3CFF8C));
            }
            LauncherSpec.DistanceText distance = null;
            if (lockObj.has("distance")) {
                String path = JsonAccess.child(lockPath, "distance");
                JsonObject d = JsonAccess.requireObject(origin, path, lockObj.get("distance"));
                JsonAccess.requireOnlyKeys(origin, path, d, DISTANCE_KEYS);
                String format = d.has("format")
                        ? JsonAccess.requireString(origin, path, d, "format")
                        : "[%.1f]";
                if (!format.contains("%.1f")) {
                    JsonAccess.fail(origin, JsonAccess.child(path, "format"), "format 必须包含 %.1f");
                }
                distance = new LauncherSpec.DistanceText(format,
                        intField(origin, path, d, "offset_x", -2048, 2048, 0),
                        intField(origin, path, d, "offset_y", -2048, 2048, 30),
                        colorField(origin, path, d, "color", 0xFF3CFF8C));
            }
            List<LauncherSpec.Frame> frames = new ArrayList<>();
            if (lockObj.has("frames")) {
                String path = JsonAccess.child(lockPath, "frames");
                JsonArray array = JsonAccess.requireArray(origin, path, lockObj.get("frames"));
                if (array.isEmpty() || array.size() > 32) {
                    JsonAccess.fail(origin, path, "frames 数量必须在 1..32");
                }
                double lastUntil = -1.0D;
                for (int i = 0; i < array.size(); i++) {
                    String framePath = JsonAccess.index(path, i);
                    JsonObject f = JsonAccess.requireObject(origin, framePath, array.get(i));
                    JsonAccess.requireOnlyKeys(origin, framePath, f, FRAME_KEYS);
                    JsonAccess.requirePresent(origin, framePath, f, "until", "texture");
                    double until = JsonAccess.requireDoubleValue(origin, JsonAccess.child(framePath, "until"),
                            JsonAccess.requireField(origin, framePath, f, "until"), 0.0, true, 1.0);
                    if (until <= lastUntil) {
                        JsonAccess.fail(origin, JsonAccess.child(framePath, "until"), "frames 的 until 必须严格递增");
                    }
                    lastUntil = until;
                    ResourceLocation texture = decodeTexture(origin, JsonAccess.child(framePath, "texture"),
                            JsonAccess.requireString(origin, framePath, f, "texture"));
                    double size = f.has("size")
                            ? JsonAccess.requireDoubleValue(origin, JsonAccess.child(framePath, "size"),
                            f.get("size"), 8.0, false, 2048.0)
                            : 128.0D;
                    frames.add(new LauncherSpec.Frame(until, texture, size));
                }
                if (lastUntil < 1.0D) {
                    JsonAccess.fail(origin, JsonAccess.child(path, "last/until"), "frames 最后一档 until 必须为 1.0");
                }
            }
            lock = new LauncherSpec.LockUi(brackets, bar, distance, frames);
        }
        return new LauncherSpec.UiSpec(new LauncherSpec.ScopeUi(day, thermal), lock);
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
        lock.add("targets", targets);
        obj.add("lock", lock);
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
        return obj;
    }

    private static JsonObject encodeUi(LauncherSpec.UiSpec ui) {
        JsonObject obj = new JsonObject();
        JsonObject scope = new JsonObject();
        scope.addProperty("day", ui.scope().dayTexture().toString());
        if (ui.scope().thermalTexture() != null) {
            scope.addProperty("thermal", ui.scope().thermalTexture().toString());
        }
        obj.add("scope", scope);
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
                b.addProperty("show_from", br.showFrom());
                lock.add("brackets", b);
            }
            if (ui.lock().bar() != null) {
                LauncherSpec.Bar bar = ui.lock().bar();
                JsonObject b = new JsonObject();
                b.addProperty("width", bar.width());
                b.addProperty("height", bar.height());
                b.addProperty("offset_x", bar.offsetX());
                b.addProperty("offset_y", bar.offsetY());
                b.addProperty("bg_color", String.format("#%08X", bar.backgroundColor()));
                b.addProperty("fill_color", String.format("#%08X", bar.fillColor()));
                lock.add("bar", b);
            }
            if (ui.lock().distance() != null) {
                LauncherSpec.DistanceText d = ui.lock().distance();
                JsonObject o = new JsonObject();
                o.addProperty("format", d.format());
                o.addProperty("offset_x", d.offsetX());
                o.addProperty("offset_y", d.offsetY());
                o.addProperty("color", String.format("#%08X", d.color()));
                lock.add("distance", o);
            }
            if (!ui.lock().frames().isEmpty()) {
                JsonArray frames = new JsonArray();
                for (LauncherSpec.Frame frame : ui.lock().frames()) {
                    JsonObject f = new JsonObject();
                    f.addProperty("until", frame.until());
                    f.addProperty("texture", frame.texture().toString());
                    f.addProperty("size", frame.size());
                    frames.add(f);
                }
                lock.add("frames", frames);
            }
            obj.add("lock", lock);
        }
        return obj;
    }
}
