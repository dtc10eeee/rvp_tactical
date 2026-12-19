package org.ywzj.rvp.tactical.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.ywzj.rvp.tactical.data.EquipmentCodec;

import static org.junit.jupiter.api.Assertions.*;

class LauncherPresentationTest {
    private static final Path PACK = Path.of("rvp_gadget");
    private static final String ASSETS = "assets/rvp_gadget/";

    private static JsonObject read(String file) throws Exception {
        return JsonParser.parseString(Files.readString(PACK.resolve(file))).getAsJsonObject();
    }

    @Test
    void equippedReloadClipsAndInsertEventsUseServerDuration() throws Exception {
        for (String id : new String[]{"javelin", "fim92", "pzf3", "hvm2", "m72a1", "sraw", "g84"}) {
            JsonObject data = read("data/rvp_gadget/equipment/" + id + ".json").getAsJsonObject("launcher");
            int ticks = data.get("reload_ticks").getAsInt();
            JsonObject animation = data.getAsJsonObject("animations");
            String clipName = animation.getAsJsonObject("clips").get("reload").getAsString();
            String path = read(ASSETS + "display/equipment/" + id + ".json").get("animations")
                    .getAsString().split(":")[1];
            JsonObject clip = read(ASSETS + "animations/bedrock/" + path + ".json")
                    .getAsJsonObject("animations").getAsJsonObject(clipName);
            double duration = clip.get("animation_length").getAsDouble();
            double insert = animation.getAsJsonObject("events").get("reload_insert").getAsDouble();
            double seconds = ticks / 20.0;
            assertEquals(seconds, animation.getAsJsonObject("events").get("reload_complete").getAsDouble(), 1e-6);
            double insertAt = seconds * insert / duration;
            assertEquals(seconds * (id.equals("pzf3") ? .36 : id.equals("g84") ? .33 : .49), insertAt, 0.0001);
            assertTrue(LauncherAnimationTime.sample(insertAt - 0.01, duration, false, ticks) < insert);
            assertTrue(LauncherAnimationTime.sample(insertAt + 0.01, duration, false, ticks) >= insert);
            assertEquals(duration, LauncherAnimationTime.sample(seconds + 1, duration, false, ticks));
            double previous = 0;
            for (int frame = 1; frame <= 144 * seconds; frame++) {
                double next = LauncherAnimationTime.sample(frame / 144.0, duration, false, ticks);
                assertTrue(next > previous);
                previous = next;
            }
            assertEquals(duration, previous, 0.000001);
        }
    }

    @Test
    void animationReversesAndIdleLoopsWithoutAdvancingGameState() {
        assertEquals(0.75 * 0.37, LauncherAnimationTime.reverse(0.115, 0.46, 0.37), 1e-6);
        assertEquals(0.0, LauncherAnimationTime.reverse(5, 0.46, 0.37));
        assertEquals(0.02, LauncherAnimationTime.sample(2.22, 2.2, true, 0), 1e-6);
        assertEquals(0.5, LauncherAnimationTime.reloadFraction(2, 80));
    }

    @Test
    void windowAndLampsFitAcrossAspectRatiosAndGuiScale() {
        assertEquals(14, CluLayout.Lamp.values().length);
        for (int[] screen : new int[][]{{854,480},{1280,720},{1920,1080},{3440,1440},{3840,2160},{1024,768},{720,1280}}) {
            float full = CluLayout.scale(screen[0], screen[1]);
            double stroke = CluLayout.stroke(2, screen[0], screen[1]) * full;
            assertTrue(stroke >= 0.999 && stroke <= 3.0);
            for (int gui = 1; gui <= 4; gui++) {
                int width = (int) Math.ceil(screen[0] / (double) gui);
                int height = (int) Math.ceil(screen[1] / (double) gui);
                float scale = CluLayout.scale(width, height);
                assertEquals(full, scale * gui, 0.005);
                for (var lamp : CluLayout.Lamp.values()) {
                    assertTrue((Math.abs(lamp.x) + 77) * scale <= width * 0.5);
                    assertTrue((Math.abs(lamp.y) + 77) * scale <= height * 0.5);
                    assertTrue(Math.abs(lamp.x) - 77 >= CluLayout.HALF_W
                            || Math.abs(lamp.y) - 77 >= CluLayout.HALF_H);
                }
            }
        }
    }

    @Test
    void equipmentHudScalesAndClearsHotbar() {
        for (int[] screen : new int[][]{{854,480},{1024,768},{1920,1080},{1920,991},{3440,1440},{3840,2160},{720,1280}}) {
            var full = EquipmentHudLayout.fit(screen[0], screen[1]);
            for (int gui = 1; gui <= 8; gui++) {
                int width = (screen[0] + gui - 1) / gui;
                int height = (screen[1] + gui - 1) / gui;
                if (width < 320 || height < 240) continue;
                var bar = EquipmentHudLayout.fit(width, height);
                float bottom = bar.y() + bar.scale() * EquipmentHudLayout.HEIGHT;
                assertTrue(bar.x() >= 0 && bar.y() >= 0 && bottom <= height);
                assertTrue(bar.x() + bar.scale() * EquipmentHudLayout.WIDTH <= width);
                assertTrue(bar.x() >= width * .5 + 126 || bottom <= height - 64);
                assertEquals(full.scale(), bar.scale() * gui, .016);
            }
        }
        for (double fov : new double[]{45, 70, 90, 110}) {
            for (double zoom : new double[]{1, 4, 8}) {
                double scoped = EquipmentHudLayout.zoomFov(fov, zoom);
                assertEquals(zoom, Math.tan(Math.toRadians(fov / 2)) / Math.tan(Math.toRadians(scoped / 2)), 1e-6);
            }
        }
    }

    @Test
    void reloadTracksAndSightAlignment() throws Exception {
        for (String id : new String[]{"pzf3", "fim92", "hvm2"}) {
            var display = read(ASSETS + "display/equipment/" + id + ".json");
            String path = display.get("animations").getAsString().split(":")[1];
            var clip = read(ASSETS + "animations/bedrock/" + path + ".json").getAsJsonObject("animations")
                    .getAsJsonObject("animation." + id + ".reload");
            var bones = clip.getAsJsonObject("bones");
            if (id.equals("pzf3")) {
                assertEquals("body", bone(equippedModel(id), "hand_r").get("parent").getAsString());
                // 右手相对握把可有固定偏移，不能随送弹动作漂移。
                assertEquals(1, bones.getAsJsonObject("hand_r").getAsJsonObject("position").size());
                // 托弹入镜时，手掌与弹体保持相同的横向、竖向运动。
                var hand = bones.getAsJsonObject("hand_l").getAsJsonObject("position");
                var round = bones.getAsJsonObject("missile").getAsJsonObject("position");
                for (String time : round.keySet()) {
                    if (Double.parseDouble(time) < 2.16 || Double.parseDouble(time) > 3.69) continue;
                    var offset = vectorAt(hand, time).sub(vectorAt(round, time));
                    assertEquals(0, offset.x, .001);
                    assertEquals(.46, offset.y, .001);
                }
            } else {
                assertFalse(bones.has("tube") || bones.has("missile"));
                assertTrue(bones.has("hand_l") && bones.has("hand_r"));
                var travel = bones.getAsJsonObject("weapon").getAsJsonObject("position");
                assertEquals(0, sample(travel, 0).length(), .001);
                var angles = bones.getAsJsonObject("weapon").getAsJsonObject("rotation");
                double rate = clip.get("animation_length").getAsDouble() / (id.equals("hvm2") ? 8 : 6);
                // 前送前横斜托筒，甩出后迅速下落，新筒回到画面。
                assertTrue(Math.abs(sample(angles, .95 * rate).y) > 55);
                assertTrue(sample(travel, 1.65 * rate).y < -16);
                assertTrue(sample(travel, 2.15 * rate).y > -5);
                if (id.equals("hvm2")) {
                    var model = equippedModel(id);
                    assertEquals("optic_pack", bone(model, "hand_l").get("parent").getAsString());
                    assertEquals("optic_pack", bone(model, "scope").get("parent").getAsString());
                    var pack = bones.getAsJsonObject("optic_pack").getAsJsonObject("position");
                    assertTrue(sample(pack, 3.4).x < -6);
                    assertEquals(0, sample(pack, 5.6).length(), .001);
                } else {
                    var model = equippedModel(id);
                    var copy = model.deepCopy();
                    ScopeLensMesh.prepare(model);
                    assertEquals(copy, model);
                    assertEquals(98, faces(bone(model, ScopeLensMesh.GLASS)).size());
                    assertEquals(230, faces(bone(model, "scope")).size());
                    var hinge = bones.getAsJsonObject(ScopeLensMesh.GLASS).getAsJsonObject("rotation");
                    assertEquals(88, sample(hinge, 2.6 * rate).y, .01);
                    assertEquals(0, sample(hinge, 4.7 * rate).y, .01);
                }
            }
        }
        var model = equippedModel("javelin");
        assertEquals(14.3, bone(model, "root").getAsJsonArray("rotation").get(0).getAsDouble(), .01);
        assertEquals(1.10, bone(model, "hand_r").getAsJsonArray("pivot").get(0).getAsDouble(), .7);
        assertEquals(-1.84, bone(model, "hand_l").getAsJsonArray("pivot").get(0).getAsDouble(), .7);
    }

    @Test
    void javelinRightHandStaysOnTubeUntilSeated() throws Exception {
        var model = equippedModel("javelin");
        assertEquals("tube", bone(model, "hand_r").get("parent").getAsString());
        assertEquals("weapon", bone(model, "hand_l").get("parent").getAsString());
        var display = read(ASSETS + "display/equipment/javelin.json");
        var path = display.get("animations").getAsString().split(":")[1];
        var clip = read(ASSETS + "animations/bedrock/" + path + ".json").getAsJsonObject("animations")
                .getAsJsonObject("animation.javelin.reload");
        double rate = clip.get("animation_length").getAsDouble() / 6;
        var tracks = clip.getAsJsonObject("bones");
        var hand = tracks.getAsJsonObject("hand_r").getAsJsonObject("position");
        var tube = tracks.getAsJsonObject("tube").getAsJsonObject("position");
        var grip = sample(hand, 3.4 * rate);
        assertTrue(grip.length() > 4);
        assertTrue(sample(tube, 3.4 * rate).x > 4);
        for (String key : tube.keySet()) {
            if (vectorAt(tube, key).length() > .001) assertEquals(grip, vectorAt(hand, key));
        }
        assertEquals(sample(hand, 0), sample(hand, 6 * rate));
    }

    private static JsonObject equippedClips(String id) throws Exception {
        String path = read(ASSETS + "display/equipment/" + id + ".json").get("animations").getAsString().split(":")[1];
        return read(ASSETS + "animations/bedrock/" + path + ".json").getAsJsonObject("animations");
    }

    @Test
    void handsKeepTheirGripAcrossAimAndReloadTransitions() throws Exception {
        for (String id : List.of("g84", "m72a1", "javelin", "sraw", "pzf3", "hvm2", "fim92")) {
            var clips = equippedClips(id);
            String prefix = "animation." + id + ".";
            for (String side : List.of("hand_l", "hand_r")) {
                var rest = clips.getAsJsonObject(prefix + "idle").getAsJsonObject("bones").getAsJsonObject(side);
                for (String channel : List.of("position", "rotation")) {
                    var base = sample(rest.getAsJsonObject(channel), 0);
                    for (String name : List.of("aim_in", "aim_out", "fire", "equip", "holster", "reload")) {
                        var clip = clips.getAsJsonObject(prefix + name);
                        var track = clip.getAsJsonObject("bones").getAsJsonObject(side).getAsJsonObject(channel);
                        assertEquals(0, base.distance(sample(track, 0)), .001, id + name);
                        assertEquals(0, base.distance(sample(track, clip.get("animation_length").getAsDouble())), .001, id + name);
                        if (!name.equals("reload")) assertEquals(1, track.size(), id + name);
                    }
                }
            }
        }
    }

    /** 复现第一人称手臂的局部变换，检查握把下段是否在拳心内。 */
    private static Matrix4d palm(JsonObject model, JsonObject bones, boolean right, double time) {
        String side = right ? "hand_r" : "hand_l";
        var track = bones.getAsJsonObject(side);
        var p = vector(bone(model, side).getAsJsonArray("pivot")).add(sample(track.getAsJsonObject("position"), time));
        var r = sample(track.getAsJsonObject("rotation"), time).mul(Math.PI / 180);
        return new Matrix4d().translation(-p.x, p.y, p.z).rotateZYX(r.z, -r.y, -r.x)
                .translate(0, -.55, 0).rotateY(Math.toRadians(right ? 24 : -33))
                .rotateX(Math.toRadians(right ? 38 : 43)).scale(.96);
    }

    @Test
    void aimGraspsLowerHandlesAndSeparatesSupportHand() throws Exception {
        for (String id : List.of("javelin", "sraw")) {
            var model = equippedModel(id);
            var arms = equippedClips(id).getAsJsonObject("animation." + id + ".aim_in").getAsJsonObject("bones");
            var right = palm(model, arms, true, 0);
            var left = palm(model, arms, false, 0);
            if (id.equals("sraw")) {
                assertTrue(left.m32() - right.m32() > 7);
                continue;
            }
            assertTrue(left.m30() - right.m30() > 5.5);
            for (var hand : List.of(right, left)) {
                var grip = hand.invert().transformPosition(new Vector3d(hand == right ? -1.10 : 1.84, -1.28, 0));
                assertTrue(Math.abs(grip.x) < 1.5 && Math.abs(grip.y) < 2 && Math.abs(grip.z) < 2, grip::toString);
            }
        }
    }

    @Test
    void m72ReleasesOldTubeAndPullsFromRearCollar() throws Exception {
        var model = equippedModel("m72a1");
        var tracks = equippedClips("m72a1").getAsJsonObject("animation.m72a1.reload").getAsJsonObject("bones");
        var rear = tracks.getAsJsonObject("rear").getAsJsonObject("position");
        assertEquals("rear", bone(model, "hand_r").get("parent").getAsString());
        for (boolean right : List.of(true, false)) {
            assertTrue(palm(model, tracks, right, .92).m31() < -7);
        }
        assertTrue(sample(rear, 2.2).z - sample(rear, 3).z > 5);
        for (double t = 2.2; t <= 2.95; t += .025) {
            assertEquals(-8, palm(model, tracks, true, t).m32(), .25);
        }
    }

    @Test
    void g84PushesFromInFrontOfTheNose() throws Exception {
        var model = equippedModel("g84");
        var tracks = equippedClips("g84").getAsJsonObject("animation.g84.reload").getAsJsonObject("bones");
        var round = tracks.getAsJsonObject("missile").getAsJsonObject("position");
        var vertices = bone(model, "missile").getAsJsonObject("poly_mesh").getAsJsonArray("positions");
        double tip = 0, tail = Double.POSITIVE_INFINITY;
        for (int i = 0; i < vertices.size(); i++) {
            double z = vector(vertices, i).z;
            tip = Math.max(tip, z);
            tail = Math.min(tail, z);
        }
        assertTrue(tip - tail > 15);
        for (String key : round.keySet()) {
            double t = Double.parseDouble(key);
            if (t < 3.35 || t > 4.35) continue;
            var hand = palm(model, tracks, false, t);
            double nose = tip + vectorAt(round, key).z;
            assertEquals(nose + 1.92, hand.m32(), .32);
            for (int x : new int[]{-2, 2}) for (int y : new int[]{-10, 2}) {
                double z = hand.transformPosition(new Vector3d(x, y, -2)).z;
                assertTrue(z > 9.63 && z > nose - .1, key);
            }
        }
    }

    private static Vector3d sample(JsonObject track, double seconds) {
        var closest = track.keySet().stream().min(java.util.Comparator.comparingDouble(
                k -> Math.abs(Double.parseDouble(k) - seconds))).orElseThrow();
        return vectorAt(track, closest);
    }

    private static Vector3d vectorAt(JsonObject positions, String time) {
        var v = positions.getAsJsonArray(time);
        return new Vector3d(v.get(0).getAsDouble(), v.get(1).getAsDouble(), v.get(2).getAsDouble());
    }

    @Test
    void frameContractsContinuouslyAndStaysInWindow() {
        for (double x : new double[]{-310, 0, 310}) {
            for (double y : new double[]{-250, 0, 250}) {
                double last = 999;
                for (int i = 0; i <= 120; i++) {
                    var frame = CluLayout.frame(x, y, 50, 20, i / 120.0, 22, 16, 64, 64);
                    assertTrue(Math.abs(frame.x()) + frame.halfWidth() < CluLayout.HALF_W);
                    assertTrue(Math.abs(frame.y()) + frame.halfHeight() < CluLayout.HALF_H);
                    assertTrue(frame.halfWidth() <= last && frame.halfHeight() > 0);
                    last = frame.halfWidth();
                }
            }
        }
    }

    private static JsonObject bone(JsonObject model, String name) {
        for (JsonElement bone : model.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
            if (name.equals(bone.getAsJsonObject().get("name").getAsString())) return bone.getAsJsonObject();
        }
        return null;
    }

    private static JsonArray faces(JsonObject bone) {
        return bone.getAsJsonObject("poly_mesh").getAsJsonArray("polys");
    }

    @Test
    void onlyGlassIslandIsSeparatedWithoutLosingUvsOrDuplicatingFaces() throws Exception {
        // 原版模型仍支持旧配置，由加载器分离镜片。
        JsonObject model = read(ASSETS + "models/bedrock/launcher/fim92_smooth.json");
        JsonObject scope = bone(model, "scope");
        Map<JsonElement, Integer> counts = new HashMap<>();
        for (var face : faces(scope)) counts.merge(face, 1, Integer::sum);
        ScopeLensMesh.prepare(model);
        ScopeLensMesh.prepare(model);
        JsonObject glass = bone(model, ScopeLensMesh.GLASS);
        assertNotNull(glass);
        assertEquals("scope", glass.get("parent").getAsString());
        assertEquals(53, faces(glass).size());
        assertEquals(124, faces(scope).size());
        for (var key : new String[]{"positions", "normals", "uvs", "normalized_uvs"}) {
            assertEquals(scope.getAsJsonObject("poly_mesh").get(key), glass.getAsJsonObject("poly_mesh").get(key));
        }
        for (var face : faces(scope)) counts.merge(face, -1, Integer::sum);
        for (var face : faces(glass)) counts.merge(face, -1, Integer::sum);
        assertTrue(counts.values().stream().allMatch(value -> value == 0));
        JsonObject other = read(ASSETS + "models/bedrock/launcher/javelin.json");
        JsonObject original = other.deepCopy();
        ScopeLensMesh.prepare(other);
        assertEquals(original, other);
    }

    @Test
    void unlockedOpticsAndMotionRoundTrip() throws Exception {
        for (String id : new String[]{"hvm2", "pzf3"}) {
            JsonObject data = read("data/rvp_gadget/equipment/" + id + ".json").getAsJsonObject("launcher");
            var spec = EquipmentCodec.decodeLauncher(id, data.toString());
            assertFalse(spec.lockRequired());
            assertEquals(id.equals("hvm2"), spec.defaultFireMode().laserDesignator());
            assertEquals(id.equals("hvm2") ? 160 : 120, spec.reloadTicks());
            assertEquals("optic", spec.ui().scope().layout());
            assertEquals(java.util.List.of(id.equals("hvm2") ? 8.0 : 4.0), spec.zoomLevels());
            assertEquals(id.equals("hvm2"), spec.thermalAvailable());
            assertFalse(spec.thermalDefaultOn());
            assertEquals(spec, EquipmentCodec.decodeLauncher(id, EquipmentCodec.encodeLauncher(spec)));
            var tex = javax.imageio.ImageIO.read(PACK.resolve(ASSETS + spec.ui().scope().dayTexture().getPath()).toFile());
            assertEquals(2048, tex.getWidth());
            assertEquals(512, tex.getHeight());
            assertEquals(0, tex.getRGB(1024, 256) >>> 24);
            assertEquals(255, tex.getRGB(768, 0) >>> 24);
            // 按中心分划本身验收，避免旧文件名与实际用途相反时误配。
            boolean sparse = id.equals("hvm2");
            assertEquals(sparse ? 0xffffffff : 0, tex.getRGB(1024, 216));
            assertEquals(sparse ? 0 : 0xff000000, tex.getRGB(1024, 325));
            var hip = spec.hipFire();
            assertTrue(hip.spread(0, true) < hip.spread(.15, true));
            assertTrue(hip.spread(.15, true) < hip.spread(.15, false));
            assertEquals(hip.radius(5, 70, 1080), hip.radius(5, 70, 360) * 3, 1e-5);
            data.add("hip_fire", JsonParser.parseString("{\"base\":4,\"movement\":3,\"airborne\":5}"));
            var custom = EquipmentCodec.decodeLauncher(id, data.toString());
            assertEquals(12, custom.hipFire().spread(1, false));
            assertEquals(custom, EquipmentCodec.decodeLauncher(id, EquipmentCodec.encodeLauncher(custom)));
        }
    }

    @Test
    void roundReferencesAndTandemDamage() throws Exception {
        JsonObject first = read("data/rvp_gadget/weapons/pzf3_round.json");
        assertEquals("NONE", first.getAsJsonObject("guidance_data").get("guidance_type").getAsString());
        var projectile = first.getAsJsonObject("projectile_data");
        assertEquals(4.5, projectile.get("velocity").getAsDouble());
        assertEquals(-0.02, projectile.get("gravity").getAsDouble());
        assertTrue(projectile.get("constant_speed").getAsBoolean());
        // 母弹需继续执行本次命中的爆炸结算。
        assertEquals("continue", first.getAsJsonObject("submunition_data").getAsJsonArray("releases")
                .get(0).getAsJsonObject().get("parent_action").getAsString());
        String payload = first.getAsJsonObject("submunition_data").getAsJsonArray("releases").get(0)
                .getAsJsonObject().getAsJsonArray("payloads").get(0).getAsJsonObject().get("weapon_id").getAsString();
        assertEquals("rvp_gadget:pzf3_warhead", payload);
        for (int i = 0; i <= 1; i++) {
            var weapon = i == 0 ? first : read("data/rvp_gadget/weapons/pzf3_warhead.json");
            var blast = weapon.getAsJsonObject("detonate_data").getAsJsonObject("explosion_data");
            assertEquals(i == 0 ? 100 : 500, weapon.getAsJsonObject("collision_data").get("direct_damage").getAsInt());
            assertEquals(i == 0 ? 2 : 5, blast.get("radius").getAsInt());
            assertEquals(i == 0 ? 20 : 40, blast.get("damage").getAsInt());
        }
        for (String file : new String[]{"javelin_top", "javelin_direct"}) {
            var data = read("data/rvp_gadget/weapons/" + file + ".json");
            assertEquals(100, data.getAsJsonObject("collision_data").get("direct_damage").getAsInt());
            assertEquals("rvp_gadget:javelin_warhead", data.getAsJsonObject("submunition_data").getAsJsonArray("releases")
                    .get(0).getAsJsonObject().getAsJsonArray("payloads").get(0).getAsJsonObject().get("weapon_id").getAsString());
            var threshold = data.getAsJsonObject("guidance_data").get("loft_overhead_min_launch_distance");
            if (file.equals("javelin_top")) assertEquals(50, threshold.getAsInt());
            else assertNull(threshold);
        }
        assertEquals(400, read("data/rvp_gadget/weapons/javelin_warhead.json")
                .getAsJsonObject("collision_data").get("direct_damage").getAsInt());
        assertEquals("LBR", read("data/rvp_gadget/weapons/hvm2_round.json")
                .getAsJsonObject("guidance_data").get("guidance_type").getAsString());
    }

    private static JsonObject equippedModel(String id) throws Exception {
        var display = read(ASSETS + "display/equipment/" + id + ".json");
        return read(ASSETS + "models/bedrock/" + display.get("model").getAsString().split(":")[1] + ".json");
    }

    private static Vector3d vector(JsonArray table, int index) {
        return vector(table.get(index).getAsJsonArray());
    }

    private static Vector3d vector(JsonArray v) {
        return new Vector3d(v.get(0).getAsDouble(), v.get(1).getAsDouble(), v.get(2).getAsDouble());
    }

    @Test
    void equippedMeshesUseSixtyDegreeCornerNormals() throws Exception {
        for (String id : new String[]{"pzf3", "hvm2", "javelin", "fim92", "sraw", "g84", "m72a1"}) {
            var bones = equippedModel(id).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            for (var value : bones) {
                var bone = value.getAsJsonObject();
                if (!bone.has("poly_mesh")) continue;
                var mesh = bone.getAsJsonObject("poly_mesh");
                var positions = mesh.getAsJsonArray("positions");
                var polygons = faces(bone);
                List<Vector3d> directions = new ArrayList<>();
                Map<Integer, List<Vector3d>> adjacent = new HashMap<>();
                for (var polygon : polygons) {
                    var corners = polygon.getAsJsonArray();
                    int[] indices = new int[corners.size()];
                    for (int i = 0; i < indices.length; i++) indices[i] = corners.get(i).getAsJsonArray().get(0).getAsInt();
                    // Bedrock 坐标已反射 X。第四角与首角重合的三角面只计入一次。
                    var p = vector(positions, indices[0]);
                    var face = vector(positions, indices[2]).sub(p).cross(vector(positions, indices[1]).sub(p)).normalize();
                    directions.add(face);
                    java.util.Arrays.stream(indices).distinct().forEach(v ->
                            adjacent.computeIfAbsent(v, k -> new ArrayList<>()).add(face));
                }
                for (int i = 0; i < polygons.size(); i++) {
                    var face = directions.get(i);
                    for (var item : polygons.get(i).getAsJsonArray()) {
                        var corner = item.getAsJsonArray();
                        var expected = new Vector3d();
                        for (var near : adjacent.get(corner.get(0).getAsInt())) {
                            if (near.dot(face) >= 0.5 - 1e-10) expected.add(near);
                        }
                        var normal = vector(mesh.getAsJsonArray("normals"), corner.get(1).getAsInt());
                        // Meshy 用四位小数合并同向法线。
                        assertEquals(0, expected.normalize().distance(normal), 0.0002,
                                id + "/" + bone.get("name").getAsString() + " face " + i);
                    }
                }
            }
        }
    }

    @Test
    void launcherMeshesAndOpticHandedness() throws Exception {
        for (String id : new String[]{"pzf3", "hvm2", "javelin"}) {
            var display = read(ASSETS + "display/equipment/" + id + ".json");
            var file = display.get("model").getAsString().split(":")[1];
            var model = read(ASSETS + "models/bedrock/" + file + ".json");
            var bones = model.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            int triangles = 0;
            Map<String, Float> pivots = new HashMap<>();
            for (var value : bones) {
                var bone = value.getAsJsonObject();
                pivots.put(bone.get("name").getAsString(), bone.getAsJsonArray("pivot").get(0).getAsFloat());
                if (!bone.has("poly_mesh")) continue;
                var mesh = bone.getAsJsonObject("poly_mesh");
                for (var face : mesh.getAsJsonArray("polys")) {
                    var q = face.getAsJsonArray();
                    triangles += q.size() == 3 || q.get(0).equals(q.get(3)) ? 1 : 2;
                }
            }
            assertTrue(triangles > 0);
            if (id.equals("pzf3")) {
                assertTrue(triangles <= 11000);
                assertTrue(pivots.containsKey("missile"));
                var texture = display.get("texture").getAsString();
                assertEquals(texture, read(ASSETS + "display/weapon/pzf3_round.json").get("texture").getAsString());
                var atlas = javax.imageio.ImageIO.read(PACK.resolve(ASSETS + texture.split(":")[1]).toFile());
                assertTrue(atlas.getWidth() <= 2048 && atlas.getHeight() <= 2048);
            } else {
                // SBM 的 X 镜像叠加第一人称的 180 度旋转，持握时目镜应在筒身左侧。
                assertTrue(pivots.get(id.equals("javelin") ? "clu" : "scope") < pivots.get("tube"));
            }
        }
    }

    @Test
    void handheldModesRoundTripAndHaveCompleteAssets() throws Exception {
        var sounds = read(ASSETS + "sounds.json");
        for (String id : List.of("sraw", "m72a1", "g84", "hvm2", "javelin", "fim92", "pzf3")) {
            var data = read("data/rvp_gadget/equipment/" + id + ".json").getAsJsonObject("launcher");
            var spec = EquipmentCodec.decodeLauncher(id, data.toString());
            assertEquals(spec, EquipmentCodec.decodeLauncher(id, EquipmentCodec.encodeLauncher(spec)));
            assertEquals(id.equals("sraw"), spec.defaultFireMode().commandGuidance());
            assertEquals(id.equals("m72a1"), spec.ironSight());
            var display = read(ASSETS + "display/equipment/" + id + ".json");
            var clipPath = display.get("animations").getAsString().split(":")[1];
            var animations = read(ASSETS + "animations/bedrock/" + clipPath + ".json").getAsJsonObject("animations");
            for (var clip : spec.animations().clips().values()) assertTrue(animations.has(clip), clip);
            for (String key : List.of("texture", "icon")) {
                assertTrue(Files.isRegularFile(PACK.resolve(ASSETS + display.get(key).getAsString().split(":")[1])));
            }
            String sound = sounds.getAsJsonObject("launcher_" + id + "_reload")
                    .getAsJsonArray("sounds").get(0).getAsString().split(":")[1];
            assertTrue(Files.size(PACK.resolve(ASSETS + "sounds/" + sound + ".ogg")) > 4096);
            if (spec.ironSight()) {
                assertNull(spec.ui().scope().dayTexture());
                assertEquals(List.of(1.25), spec.zoomLevels());
                assertEquals(80, spec.reloadTicks());
                var model = equippedModel(id);
                var sight = bone(model, "scope").getAsJsonArray("pivot");
                var verts = bone(model, "body").getAsJsonObject("poly_mesh").getAsJsonArray("positions");
                // 标尺顶端的左右两个顶点夹住机瞄轴线，保持实际网格和镜头同心。
                for (int side : new int[]{-1, 1}) {
                    boolean found = false;
                    for (int i = 0; i < verts.size(); i++) {
                        var v = vector(verts, i);
                        if (v.z > 12 && Math.abs(v.x - sight.get(0).getAsDouble() - side * .042) < .001
                                && Math.abs(v.y - sight.get(1).getAsDouble()) < .001) found = true;
                    }
                    assertTrue(found);
                }
            } else {
                assertNotNull(spec.ui().scope().dayTexture());
            }
        }
    }

    @Test
    void launcherMovementPenaltyAndWeaponTuning() throws Exception {
        for (String id : List.of("fim92", "hvm2", "m72a1")) {
            var spec = EquipmentCodec.decodeLauncher(id,
                    read("data/rvp_gadget/equipment/" + id + ".json").getAsJsonObject("launcher").toString());
            assertEquals(0.8D, spec.moveSpeedFactor(), 1.0E-9D, id + " 手持减速 20%");
        }
        for (String id : List.of("javelin", "pzf3", "sraw", "g84")) {
            var spec = EquipmentCodec.decodeLauncher(id,
                    read("data/rvp_gadget/equipment/" + id + ".json").getAsJsonObject("launcher").toString());
            assertEquals(0.7D, spec.moveSpeedFactor(), 1.0E-9D, id + " 手持减速 30%");
        }
        var sraw = read("data/rvp_gadget/weapons/sraw_round.json").getAsJsonObject("projectile_data");
        assertEquals(0.12D, sraw.getAsJsonObject("turning_factor").get("[[1,inf]]").getAsDouble(), 1.0E-9D);
        assertEquals(10.0D, sraw.get("rvp_maxg").getAsDouble(), 1.0E-9D);
        assertEquals(3.0D, sraw.get("rvp_turn_rate_limit").getAsDouble(), 1.0E-9D);
        var g84 = read("data/rvp_gadget/weapons/g84_round.json");
        var g84Projectile = g84.getAsJsonObject("projectile_data");
        assertEquals(0.12D, g84Projectile.getAsJsonObject("turning_factor").get("[[1,inf]]").getAsDouble(), 1.0E-9D);
        assertEquals(10.0D, g84Projectile.get("rvp_maxg").getAsDouble(), 1.0E-9D);
        assertEquals(0.8D, g84Projectile.get("rvp_turn_rate_limit").getAsDouble(), 1.0E-9D);
        var g84Guidance = g84.getAsJsonObject("guidance_data");
        assertEquals(1, g84Guidance.get("hitl_max_turn_deg_per_tick").getAsInt());
        var videoModes = g84Guidance.getAsJsonArray("hitl_video_modes");
        assertEquals(1, videoModes.size());
        assertEquals("BW", videoModes.get(0).getAsString());
        for (var factor : List.of(
                g84.getAsJsonObject("collision_data").getAsJsonObject("direct_damage_factor"),
                g84.getAsJsonObject("detonate_data").getAsJsonObject("explosion_data")
                        .getAsJsonObject("explosion_damage_factor"))) {
            assertEquals(1.0D, factor.get("vehicle_default").getAsDouble(), 1.0E-9D);
            var vehicles = factor.getAsJsonObject("vehicles");
            assertEquals(0.5D, vehicles.get("ywzj_vehicle:rotary_wing_vehicle").getAsDouble(), 1.0E-9D);
            assertEquals(0.5D, vehicles.get("ywzj_vehicle:fixed_wing_vehicle").getAsDouble(), 1.0E-9D);
        }
    }

    @Test
    void newLauncherPayloadsAndHandheldView() throws Exception {
        var g84Launcher = EquipmentCodec.decodeLauncher("g84",
                read("data/rvp_gadget/equipment/g84.json").getAsJsonObject("launcher").toString());
        assertTrue(g84Launcher.requireScope(), "G84 必须开镜才能发射");
        assertEquals(7, g84Launcher.scopeReadyTicks());
        var srawLauncher = EquipmentCodec.decodeLauncher("sraw",
                read("data/rvp_gadget/equipment/sraw.json").getAsJsonObject("launcher").toString());
        assertFalse(srawLauncher.requireScope());
        var sraw = read("data/rvp_gadget/weapons/sraw_round.json");
        assertEquals("SACLOS", sraw.getAsJsonObject("guidance_data").get("guidance_type").getAsString());
        assertEquals(3, sraw.getAsJsonObject("projectile_data").get("max_speed").getAsDouble());
        assertEquals(100, sraw.getAsJsonObject("collision_data").get("direct_damage").getAsInt());
        var payload = sraw.getAsJsonObject("submunition_data").getAsJsonArray("releases").get(0).getAsJsonObject()
                .getAsJsonArray("payloads").get(0).getAsJsonObject().get("weapon_id").getAsString();
        assertEquals("rvp_gadget:sraw_warhead", payload);
        assertEquals(400, read("data/rvp_gadget/weapons/sraw_warhead.json")
                .getAsJsonObject("collision_data").get("direct_damage").getAsInt());
        var rocket = read("data/rvp_gadget/weapons/m72a1_round.json");
        assertFalse(rocket.has("submunition_data"));
        assertEquals(8, rocket.getAsJsonObject("projectile_data").get("velocity").getAsDouble());
        assertEquals(-.01, rocket.getAsJsonObject("projectile_data").get("gravity").getAsDouble());
        assertEquals(350, rocket.getAsJsonObject("collision_data").get("direct_damage").getAsInt());
        assertTrue(rocket.getAsJsonObject("collision_data").getAsJsonObject("direct_damage_factor")
                .getAsJsonObject("vehicles").get("ywzj_vehicle:wheeled_vehicle").getAsDouble() > 1);
        var explosion = rocket.getAsJsonObject("detonate_data").getAsJsonObject("explosion_data");
        assertEquals(4, explosion.get("radius").getAsInt());
        assertEquals(30, explosion.get("damage").getAsInt());
        var tv = read("data/rvp_gadget/weapons/g84_round.json");
        var guidance = tv.getAsJsonObject("guidance_data");
        assertEquals("HITL_CLOS_TV", guidance.get("guidance_type").getAsString());
        assertTrue(guidance.get("hitl_handheld").getAsBoolean());
        assertTrue(guidance.getAsJsonObject("hitl_remote_view").get("enabled").getAsBoolean());
        assertEquals(400, tv.getAsJsonObject("collision_data").get("direct_damage").getAsInt());
        var projectile = tv.getAsJsonObject("projectile_data");
        assertEquals(2, projectile.get("max_speed").getAsInt());
        assertEquals(512, projectile.get("self_destruct_distance").getAsInt());
        assertTrue(projectile.get("self_destruct_explode").getAsBoolean());
    }

    @Test
    void railStaysWithLauncherAndOpticsStayOnLeft() throws Exception {
        var model = equippedModel("hvm2");
        var body = bone(model, "sight_body").getAsJsonObject("poly_mesh").getAsJsonArray("positions");
        var pack = bone(model, "optic_pack").getAsJsonObject("poly_mesh").getAsJsonArray("positions");
        var fixed = new java.util.HashSet<Vector3d>();
        for (int i = 0; i < body.size(); i++) fixed.add(vector(body, i));
        for (int i = 0; i < pack.size(); i++) assertFalse(fixed.contains(vector(pack, i)));
        for (String id : List.of("hvm2", "sraw", "g84")) {
            assertTrue(bone(equippedModel(id), "scope").getAsJsonArray("pivot").get(0).getAsDouble() < 0);
        }
    }

    @Test
    void javelinUsesShooterToneAndOnlyDelaysItsOwnReload() throws Exception {
        var sounds = read(ASSETS + "sounds.json");
        assertEquals("rvp_gadget:launcher/mchr_lockon", sounds.getAsJsonObject("launcher_javelin_locking")
                .getAsJsonArray("sounds").get(0).getAsString());
        assertFalse(sounds.has("launcher_javelin_locked"));
        for (var id : List.of("javelin", "hvm2", "fim92", "pzf3", "m72a1", "sraw", "g84")) {
            String asset = id.equals("javelin") ? "mchr_fim92_reload" : id + "_field_reload";
            assertEquals("rvp_gadget:launcher/" + asset, sounds.getAsJsonObject("launcher_" + id + "_reload")
                    .getAsJsonArray("sounds").get(0).getAsString());
            var data = read("data/rvp_gadget/equipment/" + id + ".json").getAsJsonObject("launcher");
            var spec = EquipmentCodec.decodeLauncher(id, data.toString());
            double time = spec.eventTime("reload_sound", 0);
            if (id.equals("javelin")) {
                double duration = equippedClips(id).getAsJsonObject("animation.javelin.reload")
                        .get("animation_length").getAsDouble();
                assertEquals(1.0, time * spec.reloadTicks() / 20 / duration, .001);
            } else assertEquals(0, time);
        }
    }

    @Test
    void javelinSearchAcceleratesThenStartsOneLoopPerLock() {
        var cadence = new JavelinLockSound.Cadence();
        assertTrue(cadence.advance(7, 1, 40, false));
        for (int t = 2; t <= 7; t++) assertFalse(cadence.advance(7, t, 40, false));
        assertTrue(cadence.advance(7, 8, 40, false));
        assertTrue(cadence.advance(9, 35, 40, false));
        assertFalse(cadence.advance(9, 36, 40, false));
        assertFalse(cadence.advance(9, 37, 40, false));
        assertTrue(cadence.advance(9, 38, 40, false));
        assertTrue(cadence.advance(9, 40, 40, true));
        assertFalse(cadence.advance(9, 40, 40, true));
        cadence.reset();
        assertTrue(cadence.advance(9, 1, 40, false));
    }

    @Test
    void g84BodyKeepsSourceTopologyAndConsistentWinding() throws Exception {
        var triangles = faces(bone(equippedModel("g84"), "body"));
        assertEquals(6455 * 2 + 806, triangles.size());
        record Edge(int a, int b) {}
        var edges = new java.util.HashSet<Edge>();
        for (var polygon : triangles) {
            var face = polygon.getAsJsonArray();
            assertEquals(face.get(0), face.get(3));
            for (int i = 0; i < 3; i++) {
                int a = face.get(i).getAsJsonArray().get(0).getAsInt();
                int b = face.get((i + 1) % 3).getAsJsonArray().get(0).getAsInt();
                assertTrue(edges.add(new Edge(a, b)), () -> "Repeated directed edge " + a + " -> " + b);
            }
        }
        assertEquals(1688, edges.stream().filter(e -> !edges.contains(new Edge(e.b(), e.a()))).count());
    }

    @Test
    void m72BodyHasNoFloatingSlatsAboveTheTube() throws Exception {
        var points = bone(equippedModel("m72a1"), "body").getAsJsonObject("poly_mesh").getAsJsonArray("positions");
        for (int i = 0; i < points.size(); i++) {
            var v = vector(points, i);
            assertFalse(Math.abs(Math.abs(v.x) - .32) < .0001 && v.y >= 2.56 && v.y <= 2.607
                    && (v.z < -.86 && v.z >= -.94 || v.z >= 8.46 && v.z <= 8.535 || v.z >= 11.9 && v.z <= 11.975));
        }
    }

    @Test
    void everyDisplayMeshUsesOnlyNondegenerateTriangles() throws Exception {
        var models = new java.util.HashSet<String>();
        try (var displays = Files.walk(PACK.resolve(ASSETS + "display"))) {
            for (Path path : displays.filter(p -> p.toString().endsWith(".json")).toList()) {
                var display = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                if (!display.has("model")) continue;
                String model = display.get("model").getAsString();
                if (model.startsWith("rvp_gadget:")) models.add(model.substring("rvp_gadget:".length()));
            }
        }
        assertFalse(models.isEmpty());
        for (String model : models) {
            var file = read(ASSETS + "models/bedrock/" + model + ".json");
            int count = 0;
            for (var geo : file.getAsJsonArray("minecraft:geometry")) {
                for (var value : geo.getAsJsonObject().getAsJsonArray("bones")) {
                    var bone = value.getAsJsonObject();
                    String part = model + "/" + bone.get("name").getAsString();
                    assertTrue(!bone.has("cubes") || bone.getAsJsonArray("cubes").isEmpty(), part);
                    if (!bone.has("poly_mesh")) continue;
                    var mesh = bone.getAsJsonObject("poly_mesh");
                    var vertices = mesh.getAsJsonArray("positions");
                    var seen = new java.util.HashSet<List<Integer>>();
                    for (var polygon : faces(bone)) {
                        var face = polygon.getAsJsonArray();
                        assertTrue(face.size() == 3 || face.size() == 4 && face.get(0).equals(face.get(3)), part);
                        int a = face.get(0).getAsJsonArray().get(0).getAsInt();
                        int b = face.get(1).getAsJsonArray().get(0).getAsInt();
                        int c = face.get(2).getAsJsonArray().get(0).getAsInt();
                        var origin = vector(vertices, a);
                        assertTrue(vector(vertices, b).sub(origin).cross(vector(vertices, c).sub(origin))
                                .lengthSquared() > 1e-18, part);
                        // 允许双面薄片，拒绝同向重复面。循环移位不改变绕序。
                        assertTrue(seen.add(a < b && a < c ? List.of(a, b, c)
                                : b < c ? List.of(b, c, a) : List.of(c, a, b)), part);
                        count++;
                    }
                }
            }
            assertTrue(count > 0, model);
        }
    }
}
