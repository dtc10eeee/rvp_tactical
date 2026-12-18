package org.ywzj.rvp.tactical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.ywzj.rvp.tactical.data.DisplayCodec;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.data.EquipmentKind;
import org.ywzj.rvp.tactical.data.ManifestCodec;
import org.ywzj.rvp.tactical.data.StrictJson;

/** 校验工程根目录 rvp_gadget/ 内容包（data/ 与 assets/）的数据与数值要求。 */
class ProjectContentPackTest {

    private static final Path PACK = Path.of("rvp_gadget");

    private static String read(String relative) throws IOException {
        return Files.readString(PACK.resolve(relative), StandardCharsets.UTF_8);
    }

    private static JsonObject json(String relative) throws IOException {
        return StrictJson.parse(relative, read(relative)).getAsJsonObject();
    }

    private static void assertExplosion(JsonObject weapon, int radius) {
        JsonObject explosion = weapon.getAsJsonObject("detonate_data").getAsJsonObject("explosion_data");
        assertEquals(true, explosion.get("explode").getAsBoolean());
        assertEquals(500, explosion.get("damage").getAsInt(), "爆炸伤害应为 uav_c4 原值 1000 的一半");
        assertEquals(radius, explosion.get("radius").getAsInt());
        assertEquals(true, explosion.get("destroy_block").getAsBoolean());
        assertEquals(4, explosion.get("destroy_radius").getAsInt(), "方块破坏半径独立为 4");
        JsonObject factor = explosion.getAsJsonObject("explosion_damage_factor");
        assertEquals(0.0857, factor.get("player").getAsDouble());
        assertEquals(0.0857, factor.get("living").getAsDouble());
        assertEquals(1.0, factor.get("vehicle_default").getAsDouble());
        JsonObject vehicles = factor.getAsJsonObject("vehicles");
        assertEquals(0.9, vehicles.get("ywzj_vehicle:tracked_vehicle").getAsDouble());
        assertEquals(1.2, vehicles.get("ywzj_vehicle:wheeled_vehicle").getAsDouble());
        assertEquals(2.0, vehicles.get("ywzj_vehicle:vessel_vehicle").getAsDouble());
    }

    @Test
    void equipmentDefinitionsValid() throws IOException {
        var manifest = ManifestCodec.decode("manifest.json", read("data/rvp_gadget/tactical/manifest.json"));
        var c4 = new EquipmentCatalog.EquipmentFile("c4.json", read("data/rvp_gadget/equipment/c4.json"));
        var mine = new EquipmentCatalog.EquipmentFile("at_mine.json", read("data/rvp_gadget/equipment/at_mine.json"));
        EquipmentCatalog catalog = EquipmentCatalog.build(1, List.of(new EquipmentCatalog.PackInput(
                "rvp_gadget", manifest, List.of(c4, mine), List.of())), null);

        EquipmentDefinition c4Def = catalog.definition(new ResourceLocation("rvp_gadget:c4")).orElseThrow();
        assertTrue(c4Def.isNative());
        assertEquals(EquipmentKind.THROWABLE, c4Def.kind());
        assertEquals(new ResourceLocation("rvp_gadget:c4"), c4Def.rvpWeapon());
        assertEquals(new ResourceLocation("rvp_gadget:equipment/c4"), c4Def.structureModel());

        EquipmentDefinition mineDef = catalog.definition(new ResourceLocation("rvp_gadget:at_mine")).orElseThrow();
        assertTrue(mineDef.isNative());
        assertEquals(EquipmentKind.PLACEABLE, mineDef.kind());
        assertEquals(new ResourceLocation("rvp_gadget:at_mine"), mineDef.rvpWeapon());
        assertEquals(new ResourceLocation("rvp_gadget:equipment/at_mine"), mineDef.structureModel());
    }

    @Test
    void displaysAndAssetsPresent() throws IOException {
        EquipmentDisplay c4 = DisplayCodec.decode("c4 display", read("assets/rvp_gadget/display/equipment/c4.json"));
        assertEquals(new ResourceLocation("rvp_gadget:equipment/c4"), c4.model());
        assertEquals(new ResourceLocation("rvp_gadget:textures/equipment/c4.png"), c4.texture());
        assertEquals(new ResourceLocation("rvp_gadget:textures/item/c4.png"), c4.icon());

        EquipmentDisplay mine = DisplayCodec.decode("at_mine display", read("assets/rvp_gadget/display/equipment/at_mine.json"));
        assertEquals(new ResourceLocation("rvp_gadget:equipment/at_mine"), mine.model());
        assertEquals(new ResourceLocation("rvp_gadget:textures/equipment/at_mine.png"), mine.texture());
        assertEquals(new ResourceLocation("rvp_gadget:textures/item/at_mine.png"), mine.icon());

        // 弹体自身 RVP 渲染用空模型，模型由本模组客户端实体渲染器按挂点/实体绘制
        assertEquals("rvp_gadget:equipment/blank_weapon_tri15",
                json("assets/rvp_gadget/display/weapon/c4.json").get("model").getAsString());
        assertEquals("rvp_gadget:equipment/blank_weapon_tri15",
                json("assets/rvp_gadget/display/weapon/at_mine.json").get("model").getAsString());
        assertTrue(Files.isRegularFile(PACK.resolve("assets/rvp_gadget/models/bedrock/equipment/blank_weapon_tri15.json")));
        assertTrue(Files.isRegularFile(PACK.resolve("assets/rvp_gadget/textures/equipment/blank.png")));

        for (String asset : List.of(
                "assets/rvp_gadget/models/bedrock/equipment/c4.json",
                "assets/rvp_gadget/models/bedrock/equipment/at_mine.json",
                "assets/rvp_gadget/textures/equipment/c4.png",
                "assets/rvp_gadget/textures/equipment/at_mine.png",
                "assets/rvp_gadget/textures/item/c4.png",
                "assets/rvp_gadget/textures/item/at_mine.png")) {
            assertTrue(Files.isRegularFile(PACK.resolve(asset)), "缺少资源文件 " + asset);
        }
        // 模型文件本身必须是严格合法 JSON
        json("assets/rvp_gadget/models/bedrock/equipment/c4.json");
        json("assets/rvp_gadget/models/bedrock/equipment/at_mine.json");
        // 压炸/弹药命中判定用结构模型（LV 结构模型目录 data/<ns>/models/bedrock/*.structure.json）
        json("data/rvp_gadget/models/bedrock/equipment/at_mine.structure.json");
        json("data/rvp_gadget/models/bedrock/equipment/c4.structure.json");
        // 工程内容包元数据（仅工程内记录版本；jar 内不再带外部扩展包）
        JsonObject meta = json("pack.meta.json");
        assertEquals("rvp_gadget", meta.get("namespace").getAsString());
        assertTrue(Files.isRegularFile(PACK.resolve("pack.mcmeta")), "缺少内容包 pack.mcmeta");

        assertTrue(read("assets/rvp_gadget/lang/zh_cn.json").contains("equipment.rvp_gadget.c4"));
        assertTrue(read("assets/rvp_gadget/lang/zh_cn.json").contains("equipment.rvp_gadget.at_mine"));
        assertTrue(Files.notExists(Path.of("limitless_vehicle")), "道具不应再放进 limitless_vehicle 载具包目录");
    }

    @Test
    void c4WeaponValues() throws IOException {
        JsonObject weapon = json("data/rvp_gadget/weapons/c4.json");
        assertEquals("rvp:bomb", weapon.get("type").getAsString());
        assertExplosion(weapon, 10);
        assertEquals(0.6D, json("data/rvp_gadget/equipment/c4.json").getAsJsonObject("throw")
                .get("speed_blocks_per_tick").getAsDouble(), "C4 降速投掷");
        assertEquals(0.6D, weapon.getAsJsonObject("projectile_data").get("velocity").getAsDouble());
        assertEquals(-0.06D, weapon.getAsJsonObject("projectile_data").get("gravity").getAsDouble(), "C4 增大重力下坠");
        assertEquals("none", weapon.getAsJsonObject("effects_data").get("trajectory_particle").getAsString(),
                "C4 不应有飞行尾迹粒子");
        JsonObject deployment = weapon.getAsJsonObject("deployment_data");
        assertEquals(true, deployment.get("enabled").getAsBoolean());
        assertEquals(true, deployment.get("stick_to_block").getAsBoolean());
        assertEquals(true, deployment.get("stick_to_vehicle").getAsBoolean());
        assertEquals(false, deployment.get("proximity_trigger").getAsBoolean());
        assertEquals(false, deployment.get("deploy_on_spawn").getAsBoolean());
        assertEquals(true, deployment.get("chain_detonation").getAsBoolean());
        assertEquals(0, weapon.getAsJsonObject("fuse_data").get("entity_collision_safe_tick").getAsInt());
        JsonObject tactical = weapon.getAsJsonObject("tactical_data");
        assertEquals(true, tactical.get("remote_detonatable").getAsBoolean(), "C4 由武器层属性允许遥控起爆");
    }

    @Test
    void atMineWeaponValues() throws IOException {
        JsonObject weapon = json("data/rvp_gadget/weapons/at_mine.json");
        assertEquals("rvp:bomb", weapon.get("type").getAsString());
        assertExplosion(weapon, 15);
        JsonObject deployment = weapon.getAsJsonObject("deployment_data");
        assertEquals(true, deployment.get("enabled").getAsBoolean());
        // 压炸由 RVP 的 AABB 接近触发（proximity_trigger + trigger_radius），OBB 仅用于被弹药命中
        assertEquals(true, deployment.get("proximity_trigger").getAsBoolean());
        assertEquals(1.0, deployment.get("trigger_radius").getAsDouble());
        assertEquals(20, deployment.get("arm_ticks").getAsInt());
        assertEquals(true, deployment.get("chain_detonation").getAsBoolean(), "地雷需可被殉爆/带动周围殉爆");
        assertEquals(true, deployment.get("stick_to_block").getAsBoolean(), "放置到地面吸附");
        assertEquals(true, deployment.get("stick_to_vehicle").getAsBoolean(), "可贴放到载具上");
        assertEquals(false, deployment.get("deploy_on_spawn").getAsBoolean(), "靠首刻碰撞吸附/贴附进入待发态");
        assertEquals(false, deployment.get("owner_immune").getAsBoolean(), "压炸地雷不应免疫任何车辆（含己方）");
        JsonArray targets = deployment.getAsJsonArray("trigger_targets");
        assertEquals(1, targets.size());
        assertEquals("vehicle", targets.get(0).getAsString());
        assertFalse(weapon.getAsJsonObject("fuse_data").has("entity_collision_safe_tick"));
        JsonObject tactical = weapon.getAsJsonObject("tactical_data");
        assertEquals(false, tactical.get("remote_detonatable").getAsBoolean(), "地雷不受遥控起爆器控制");
    }

    @Test
    void selfManagedDeviceContentValid() throws IOException {
        for (String name : List.of("sentry_gun", "motion_sensor", "placed_aps", "medkit_placed",
                "counter_battery_radar")) {
            var definition = org.ywzj.rvp.tactical.data.EquipmentCodec.decode(name + ".json",
                    new ResourceLocation("rvp_gadget:" + name), read("data/rvp_gadget/equipment/" + name + ".json"));
            assertEquals(EquipmentKind.DEVICE, definition.kind());
            assertFalse(definition.isNative(), "自管设备不能作为 RVP 弹药实体");
            assertTrue(definition.hidden(), "暂缺专属模型的设备应先从创造栏隐藏");
            assertTrue(definition.lifetimeTicks() != null);
            assertTrue(definition.components().stream().anyMatch(
                    org.ywzj.rvp.tactical.data.EquipmentComponent::isBehavior));
            var decoded = org.ywzj.rvp.tactical.data.EquipmentCodec.decode("re-encoded", definition.id(),
                    org.ywzj.rvp.tactical.data.EquipmentCodec.encode(definition).toString());
            assertEquals(definition.components().size(), decoded.components().size());
            assertTrue(Files.isRegularFile(PACK.resolve("assets/rvp_gadget/display/equipment/" + name + ".json")));
            assertTrue(Files.isRegularFile(PACK.resolve("assets/rvp_gadget/textures/item/" + name + ".png")));
        }
        var direct = org.ywzj.rvp.tactical.data.EquipmentCodec.decode("medkit_direct.json",
                new ResourceLocation("rvp_gadget:medkit_direct"), read("data/rvp_gadget/equipment/medkit_direct.json"));
        assertEquals(EquipmentKind.CONSUMABLE, direct.kind());
        assertTrue(direct.hidden(), "暂缺专属模型的设备应先从创造栏隐藏");
        assertNull(direct.lifetimeTicks());
        assertEquals(1, direct.components().size());
        var medical = (org.ywzj.rvp.tactical.data.EquipmentComponent.Medical) direct.components().get(0);
        assertEquals(6.0D, medical.healAmount());
        var radarDef = org.ywzj.rvp.tactical.data.EquipmentCodec.decode("counter_battery_radar.json",
                new ResourceLocation("rvp_gadget:counter_battery_radar"),
                read("data/rvp_gadget/equipment/counter_battery_radar.json"));
        var radar = (org.ywzj.rvp.tactical.data.EquipmentComponent.CounterBatteryRadar)
                radarDef.components().get(0);
        assertEquals(5.0D, radar.minAltitude());
        assertEquals(25.0D, radar.minCaliber());
        assertEquals(100, radar.markDurationTicks());
        assertEquals(140, radar.cooldownTicks());
        assertTrue(Files.isRegularFile(PACK.resolve("assets/rvp_gadget/models/bedrock/equipment/at_mine.json")));
        for (String name : List.of("sentry_gun", "motion_sensor", "placed_aps", "medkit_placed",
                "medkit_direct", "counter_battery_radar")) {
            assertEquals("rvp_gadget:equipment/at_mine",
                    json("assets/rvp_gadget/display/equipment/" + name + ".json").get("model").getAsString(),
                    "暂缺专属模型的设备先统一复用地雷模型");
        }
    }

    @Test
    void launcherContentValid() throws IOException {
        EquipmentDefinition fim92 = org.ywzj.rvp.tactical.data.EquipmentCodec.decode("fim92.json",
                new ResourceLocation("rvp_gadget:fim92"), read("data/rvp_gadget/equipment/fim92.json"));
        EquipmentDefinition javelin = org.ywzj.rvp.tactical.data.EquipmentCodec.decode("javelin.json",
                new ResourceLocation("rvp_gadget:javelin"), read("data/rvp_gadget/equipment/javelin.json"));
        assertEquals(EquipmentKind.LAUNCHER, fim92.kind());
        assertEquals(EquipmentKind.LAUNCHER, javelin.kind());
        assertEquals("ir", fim92.launcher().defaultMode());
        assertEquals("rvp_gadget:fim92_missile", fim92.launcher().fireModes().get(0).weapon().toString());
        assertEquals("rvp_gadget:ammo_fim92", fim92.launcher().ammoItem().toString());
        assertFalse(fim92.launcher().thermalAvailable());
        assertEquals("top", javelin.launcher().defaultMode());
        assertEquals(2, javelin.launcher().fireModes().size());
        assertEquals("rvp_gadget:javelin_top", javelin.launcher().mode("top").weapon().toString());
        assertEquals("rvp_gadget:javelin_direct", javelin.launcher().mode("direct").weapon().toString());
        assertEquals("rvp_gadget:ammo_javelin", javelin.launcher().ammoItem().toString());
        assertTrue(javelin.launcher().thermalAvailable());
        assertTrue(javelin.launcher().ui().lock().brackets() != null);
        assertTrue(fim92.launcher().ui().lock().seeker() != null);
        assertEquals(org.ywzj.rvp.tactical.data.LauncherSpec.LAYOUT_CLU,
                javelin.launcher().ui().scope().layout());
        assertEquals(org.ywzj.rvp.tactical.data.LauncherSpec.LAYOUT_SEEKER,
                fim92.launcher().ui().scope().layout());
        assertTrue(javelin.launcher().ui().scope().overlayTexture() != null);
        assertEquals(512.0D, javelin.launcher().ui().contacts().range());
        assertEquals(15.0D, fim92.launcher().ui().lock().seeker().maxRadius());
        assertEquals(8.0D, fim92.launcher().ui().lock().seeker().progressRadius());
        assertEquals(40.0D, javelin.launcher().mode("direct").minRange());
        assertEquals(120, fim92.launcher().reloadTicks());
        assertEquals(120, javelin.launcher().reloadTicks());
        assertEquals(20, json("data/rvp_gadget/weapons/fim92_missile.json")
                .getAsJsonObject("guidance_data").get("seeker_lock_dwell_tick").getAsInt());
        assertEquals(40, json("data/rvp_gadget/weapons/javelin_top.json")
                .getAsJsonObject("guidance_data").get("seeker_lock_dwell_tick").getAsInt());
        assertEquals(40, json("data/rvp_gadget/weapons/javelin_direct.json")
                .getAsJsonObject("guidance_data").get("seeker_lock_dwell_tick").getAsInt());
        assertTrue(read("data/rvp_gadget/equipment/javelin.json").contains("\"clips\""));
        // 往返编码保持发射器配置
        var encoded = org.ywzj.rvp.tactical.data.EquipmentCodec.encode(javelin);
        var decoded = org.ywzj.rvp.tactical.data.EquipmentCodec.decode("re-encoded", javelin.id(), encoded.toString());
        assertEquals(2, decoded.launcher().fireModes().size());
        assertEquals(javelin.launcher().reloadTicks(), decoded.launcher().reloadTicks());
        assertEquals(javelin.launcher().ui().scope().layout(), decoded.launcher().ui().scope().layout());
        assertEquals(javelin.launcher().ui().scope().dayTexture(),
                decoded.launcher().ui().scope().dayTexture());
        assertEquals(javelin.launcher().ui().scope().overlayTexture(),
                decoded.launcher().ui().scope().overlayTexture());
        assertEquals(javelin.launcher().ui().contacts().range(),
                decoded.launcher().ui().contacts().range());
        assertEquals(javelin.launcher().mode("direct").minRange(),
                decoded.launcher().mode("direct").minRange());
        // 武器与资源引用
        assertEquals("rvp:missile", json("data/rvp_gadget/weapons/fim92_missile.json").get("type").getAsString());
        JsonObject javelinTop = json("data/rvp_gadget/weapons/javelin_top.json");
        JsonObject javelinDirect = json("data/rvp_gadget/weapons/javelin_direct.json");
        assertTrue(javelinTop.getAsJsonObject("guidance_data").has("loft_height_above_target"));
        assertFalse(javelinDirect.getAsJsonObject("guidance_data").has("loft_height_above_target"));
        assertEquals("rvp_gadget:javelin_warhead",
                javelinTop.getAsJsonObject("submunition_data").getAsJsonArray("releases").get(0)
                        .getAsJsonObject().getAsJsonArray("payloads").get(0).getAsJsonObject()
                        .get("weapon_id").getAsString());
        for (String asset : List.of(
                "assets/rvp_gadget/models/bedrock/launcher/fim92.json",
                "assets/rvp_gadget/models/bedrock/launcher/javelin.json",
                "assets/rvp_gadget/models/bedrock/missile/fim92_missile.json",
                "assets/rvp_gadget/models/bedrock/missile/javelin_missile.json",
                "assets/rvp_gadget/animations/bedrock/launcher/fim92.json",
                "assets/rvp_gadget/animations/bedrock/launcher/javelin.json",
                "assets/rvp_gadget/textures/equipment/fim92.png",
                "assets/rvp_gadget/textures/equipment/javelin.png",
                "assets/rvp_gadget/textures/item/fim92.png",
                "assets/rvp_gadget/textures/item/javelin.png",
                "assets/rvp_gadget/textures/item/fim92_missile.png",
                "assets/rvp_gadget/textures/item/javelin_missile.png",
                "assets/rvp_gadget/textures/gui/launcher/fim92_scope.png",
                "assets/rvp_gadget/textures/gui/launcher/javelin_scope.png",
                "assets/rvp_gadget/textures/gui/launcher/javelin_scope_overlay.png",
                "assets/rvp_gadget/models/item/ammo_fim92.json",
                "assets/rvp_gadget/models/item/ammo_javelin.json",
                "assets/rvp_gadget/sounds.json")) {
            assertTrue(Files.isRegularFile(PACK.resolve(asset)), "缺少资源文件 " + asset);
        }
    }
}
