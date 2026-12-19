package org.ywzj.rvp.tactical.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import org.ywzj.rvp.client.util.RVP_LangHelper;
import org.ywzj.rvp.guidance.RVP_EnumGuidanceType;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentClientCatalog;
import org.ywzj.rvp.tactical.data.EquipmentLang;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.rvp.tactical.data.LauncherSpecs;
import org.ywzj.rvp.weapon.data.RVP_DamageDecayRuleData;
import org.ywzj.rvp.weapon.data.RVP_DeploymentData;
import org.ywzj.rvp.weapon.data.RVP_EnumWeaponKind;
import org.ywzj.rvp.weapon.data.RVP_EnumSubmunitionPayloadKind;
import org.ywzj.rvp.weapon.data.RVP_EnumSubmunitionTrigger;
import org.ywzj.rvp.weapon.data.RVP_Explosion;
import org.ywzj.rvp.weapon.data.RVP_GuidanceData;
import org.ywzj.rvp.weapon.data.RVP_GuidanceDataIR;
import org.ywzj.rvp.weapon.data.RVP_NapalmData;
import org.ywzj.rvp.weapon.data.RVP_Range;
import org.ywzj.rvp.weapon.data.RVP_SubmunitionData;
import org.ywzj.rvp.weapon.data.RVP_SubmunitionPayloadData;
import org.ywzj.rvp.weapon.data.RVP_SubmunitionReleaseData;
import org.ywzj.rvp.weapon.data.RVP_WeaponData;

/** 发射器与发射器弹药的物品提示：默认紧凑，按住左 Shift 展开完整属性。 */
final class LauncherTooltips {

    private static final int COLOR_LABEL = 0xAAAAAA;
    private static final int COLOR_VALUE = 0xFFFFFF;
    private static final int COLOR_DIRECT = 0xFF5555;
    private static final int COLOR_EXPLOSION = 0xFFAA00;
    private static final int COLOR_GUIDANCE = 0x55FFFF;
    private static final int COLOR_AMMO = 0x55FF55;
    private static final int COLOR_TIME = 0xFFDD55;
    private static final int COLOR_HEADER = 0xFFAA00;
    private static final int COLOR_GOOD = 0x55FF55;
    private static final int COLOR_MUTED = 0x777777;
    private static final int COLOR_HINT = 0xFFDD55;
    private static final int COLOR_SLOW_SEVERE = 0xFF5555;
    private static final int COLOR_SLOW_MODERATE = 0xFF8800;
    private static final int COLOR_SLOW_MILD = 0xFFDD55;

    private LauncherTooltips() {}

    static void appendLauncher(List<Component> tooltip, ResourceLocation defId, LauncherSpec spec, boolean shift) {
        String descKey = "tooltip." + defId.getNamespace() + "." + defId.getPath() + ".desc";
        if (!shift) {
            appendAmmoName(tooltip, spec);
            appendGuidanceSummary(tooltip, spec);
            appendWarheadSummary(tooltip, spec);
            appendMoveSpeed(tooltip, spec);
            appendCompactTiming(tooltip, spec);
            appendCompactModes(tooltip, spec);
            if (spec.requireScope()) {
                tooltip.add(kvText("tooltip.rvp_gadget.label.require_scope",
                        Component.translatable("tooltip.rvp_gadget.yes").withStyle(style(COLOR_EXPLOSION))));
            }
            tooltip.add(Component.translatable("tooltip.rvp_gadget.shift_hint").withStyle(style(COLOR_HINT)));
            return;
        }
        appendAmmoName(tooltip, spec);
        appendLauncherDetails(tooltip, spec);
        for (LauncherSpec.FireMode mode : spec.fireModes()) {
            appendWeaponDetails(tooltip, mode.weapon(), mode);
        }
        appendDescription(tooltip, descKey, descWidth());
        tooltip.add(kv("tooltip.rvp_gadget.label.id",
                Component.literal(defId.toString()).withStyle(style(COLOR_MUTED))));
    }

    static void appendEquipment(List<Component> tooltip, ResourceLocation defId, boolean shift) {
        EquipmentClientCatalog.Meta meta = EquipmentClientCatalog.meta(defId);
        RVP_WeaponData data = meta == null ? null : resolveWeaponData(meta.weaponId());
        if (data == null) {
            return;
        }
        RVP_DeploymentData deployment = data.getDeploymentData();
        if (!shift) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.damage", coreDamage(data)));
            if (deployment != null && deployment.isEnabled()) {
                tooltip.add(kvText("tooltip.rvp_gadget.label.detonation", literal(detonationText(deployment, meta))));
                tooltip.add(kvText("tooltip.rvp_gadget.label.attach", literal(attachText(deployment))));
            }
            tooltip.add(Component.translatable("tooltip.rvp_gadget.shift_hint").withStyle(style(COLOR_HINT)));
            return;
        }
        tooltip.add(section("tooltip.rvp_gadget.section.explosive"));
        if (deployment != null && deployment.isEnabled()) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.attach", literal(attachText(deployment))));
            tooltip.add(kvText("tooltip.rvp_gadget.label.arm_time", literal(deployment.getArmTicks() <= 0
                    ? tr("tooltip.rvp_gadget.arm.immediate") : seconds(deployment.getArmTicks()))));
            tooltip.add(kvText("tooltip.rvp_gadget.label.trigger", literal(deployment.isProximityTrigger()
                    ? proximityText(deployment) : "-")));
            tooltip.add(kvText("tooltip.rvp_gadget.label.remote", Component.translatable(meta.remoteDetonatable()
                    ? "tooltip.rvp_gadget.yes" : "tooltip.rvp_gadget.no")
                    .withStyle(style(meta.remoteDetonatable() ? COLOR_GOOD : COLOR_MUTED))));
            tooltip.add(kvText("tooltip.rvp_gadget.label.chain", Component.translatable(deployment.isChainDetonation()
                    ? "tooltip.rvp_gadget.yes" : "tooltip.rvp_gadget.no")
                    .withStyle(style(deployment.isChainDetonation() ? COLOR_GOOD : COLOR_MUTED))));
        }
        RVP_Explosion explosion = data.getExplosionData();
        if (explosion != null && explosion.explode && explosion.destroyBlock) {
            Float destroy = explosion.getDestroyRadius();
            float radius = destroy == null ? explosion.radius : destroy;
            tooltip.add(kvText("tooltip.rvp_gadget.label.block_destroy",
                    Component.translatable("tooltip.rvp_gadget.yes").withStyle(style(COLOR_GOOD))
                            .append(Component.literal(" (" + tr("tooltip.rvp_gadget.label.radius") + " "
                                    + fmt(radius) + " " + tr("tooltip.rvp_gadget.unit.block") + ")")
                                    .withStyle(style(COLOR_VALUE)))));
        }
        appendWeaponDetails(tooltip, meta.weaponId(), null);
        appendDescription(tooltip, defId);
        tooltip.add(kv("tooltip.rvp_gadget.label.id",
                Component.literal(defId.toString()).withStyle(style(COLOR_MUTED))));
    }

    private static String detonationText(RVP_DeploymentData deployment, EquipmentClientCatalog.Meta meta) {
        List<String> parts = new ArrayList<>();
        if (deployment.isProximityTrigger()) {
            parts.add(proximityText(deployment));
        }
        if (meta.remoteDetonatable()) {
            parts.add(tr("tooltip.rvp_gadget.trigger.remote"));
        }
        return parts.isEmpty() ? "-" : String.join(" / ", parts);
    }

    private static String proximityText(RVP_DeploymentData deployment) {
        List<String> targets = new ArrayList<>();
        for (String target : deployment.getTriggerTargets()) {
            targets.add(tr("tooltip.rvp_gadget.target." + target));
        }
        String text = tr("tooltip.rvp_gadget.trigger.proximity") + " (" + tr("tooltip.rvp_gadget.label.radius") + " "
                + fmt(deployment.getTriggerRadius()) + " " + tr("tooltip.rvp_gadget.unit.block");
        if (!targets.isEmpty()) {
            text += " · " + String.join(" / ", targets);
        }
        return text + ")";
    }

    private static String attachText(RVP_DeploymentData deployment) {
        List<String> parts = new ArrayList<>();
        if (deployment.isStickToBlock()) {
            parts.add(tr("tooltip.rvp_gadget.attach.block"));
        }
        if (deployment.isStickToVehicle()) {
            parts.add(tr("tooltip.rvp_gadget.attach.vehicle"));
        }
        return parts.isEmpty() ? tr("tooltip.rvp_gadget.attach.none") : String.join(" / ", parts);
    }

    static boolean appendAmmo(List<Component> tooltip, Item item, boolean shift) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        List<Map.Entry<ResourceLocation, LauncherSpec>> users = new ArrayList<>();
        for (Map.Entry<ResourceLocation, LauncherSpec> entry : LauncherSpecs.all().entrySet()) {
            if (entry.getValue().ammoItem().equals(itemId)) {
                users.add(entry);
            }
        }
        if (users.isEmpty()) {
            return false;
        }
        List<String> launcherNames = new ArrayList<>();
        for (Map.Entry<ResourceLocation, LauncherSpec> user : users) {
            launcherNames.add(Component.translatable(EquipmentLang.key(user.getKey())).getString());
        }
        tooltip.add(kvText("tooltip.rvp_gadget.label.launcher",
                Component.literal(String.join(" / ", launcherNames)).withStyle(style(COLOR_AMMO))));
        LauncherSpec primary = users.get(0).getValue();
        if (!shift) {
            appendGuidanceSummary(tooltip, primary);
            appendCompactModes(tooltip, primary);
            appendWarheadSummary(tooltip, primary);
            tooltip.add(Component.translatable("tooltip.rvp_gadget.shift_hint").withStyle(style(COLOR_HINT)));
            return true;
        }
        Set<ResourceLocation> seen = new LinkedHashSet<>();
        for (Map.Entry<ResourceLocation, LauncherSpec> user : users) {
            LauncherSpec spec = user.getValue();
            for (LauncherSpec.FireMode mode : spec.fireModes()) {
                if (seen.add(mode.weapon())) {
                    appendWeaponDetails(tooltip, mode.weapon(), spec.fireModes().size() > 1 ? mode : null);
                }
            }
        }
        return true;
    }

    private static void appendLauncherDetails(List<Component> tooltip, LauncherSpec spec) {
        tooltip.add(section("tooltip.rvp_gadget.section.launcher"));
        tooltip.add(kvText("tooltip.rvp_gadget.label.reload",
                Component.literal(seconds(spec.reloadTicks())).withStyle(style(COLOR_TIME))
                        .append(Component.literal(" (" + spec.reloadTicks() + " " + tr("tooltip.rvp_gadget.unit.tick") + ")")
                                .withStyle(style(COLOR_MUTED)))));
        tooltip.add(kvText("tooltip.rvp_gadget.label.magazine", literal(spec.magazineSize())));
        tooltip.add(kvText("tooltip.rvp_gadget.label.fire_interval", time(spec.fireIntervalTicks())));
        if (spec.scopeReadyTicks() > 0) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.scope_ready", time(spec.scopeReadyTicks())));
        }
        tooltip.add(kvText("tooltip.rvp_gadget.label.zoom", literal(zoomText(spec))));
        MutableComponent thermal = spec.thermalAvailable()
                ? Component.translatable("tooltip.rvp_gadget.thermal.available")
                : Component.translatable("tooltip.rvp_gadget.thermal.none");
        if (spec.thermalAvailable()) {
            thermal.append(Component.literal(" ("));
            thermal.append(Component.translatable(spec.thermalDefaultOn()
                    ? "tooltip.rvp_gadget.thermal.default_on" : "tooltip.rvp_gadget.thermal.default_off"));
            thermal.append(Component.literal(")"));
        }
        thermal.withStyle(style(spec.thermalAvailable() ? COLOR_GOOD : COLOR_MUTED));
        tooltip.add(kvText("tooltip.rvp_gadget.label.thermal", thermal));
        if (spec.lockRequired()) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.lock", Component.translatable("tooltip.rvp_gadget.lock.required")
                    .withStyle(style(COLOR_EXPLOSION))));
            if (!spec.lockTargets().isEmpty()) {
                List<String> targets = new ArrayList<>();
                for (String target : spec.lockTargets()) {
                    targets.add(tr("tooltip.rvp_gadget.target." + target));
                }
                tooltip.add(kvText("tooltip.rvp_gadget.label.lock_targets", literal(String.join(" / ", targets))));
            }
        } else {
            tooltip.add(kvText("tooltip.rvp_gadget.label.lock", Component.translatable("tooltip.rvp_gadget.lock.none")
                    .withStyle(style(COLOR_GOOD))));
        }
        LauncherSpec.HipFire hip = spec.hipFire();
        if (hip != null) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.hip_fire", literal(deg(hip.base())
                    + " (" + tr("tooltip.rvp_gadget.label.move") + " +" + deg(hip.movement())
                    + " / " + tr("tooltip.rvp_gadget.label.air") + " +" + deg(hip.airborne()) + ")")));
        }
        if (spec.requireScope()) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.require_scope", Component.translatable("tooltip.rvp_gadget.yes")
                    .withStyle(style(COLOR_EXPLOSION))));
        }
        if (spec.fireModes().size() > 1) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.modes", literal(modesText(spec))));
        }
    }

    private static void appendAmmoName(List<Component> tooltip, LauncherSpec spec) {
        Item item = BuiltInRegistries.ITEM.get(spec.ammoItem());
        tooltip.add(kvText("tooltip.rvp_gadget.label.ammo", Component.translatable(item.getDescriptionId())
                .withStyle(style(COLOR_AMMO))));
    }

    private static void appendGuidanceSummary(List<Component> tooltip, LauncherSpec spec) {
        Set<String> labels = new LinkedHashSet<>();
        RVP_WeaponData firstData = null;
        for (LauncherSpec.FireMode mode : spec.fireModes()) {
            RVP_WeaponData data = resolveWeaponData(mode.weapon());
            if (data == null) {
                continue;
            }
            if (firstData == null) {
                firstData = data;
            }
            labels.add(guidanceLabel(data.getGuidanceData().getGuidanceType()));
        }
        if (!labels.isEmpty()) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.guidance", Component.literal(String.join(" / ", labels))
                    .withStyle(style(COLOR_GUIDANCE))));
        }
        if (firstData != null && spec.lockRequired()) {
            tooltip.add(lockSummary(firstData));
        }
    }

    private static Component lockSummary(RVP_WeaponData data) {
        RVP_GuidanceData guidance = data.getGuidanceData();
        List<String> parts = new ArrayList<>();
        float lockRange = maxFinite(guidance.getLockTargetDistanceRange());
        if (lockRange > 0) {
            parts.add(tr("tooltip.rvp_gadget.label.lock_range") + " " + fmt(lockRange) + " " + tr("tooltip.rvp_gadget.unit.block"));
        }
        if (guidance.getGuidanceType() == RVP_EnumGuidanceType.IR) {
            int dwell = RVP_GuidanceDataIR.resolveLockDwellTick(guidance);
            parts.add(tr("tooltip.rvp_gadget.label.lock_time") + " " + fmt(dwell / 20.0D) + " " + tr("tooltip.rvp_gadget.unit.second"));
        }
        return kvText("tooltip.rvp_gadget.label.lock", literal(parts.isEmpty() ? "-" : String.join(" · ", parts)));
    }

    private static void appendWarheadSummary(List<Component> tooltip, LauncherSpec spec) {
        LauncherSpec.FireMode defaultMode = spec.defaultFireMode();
        RVP_WeaponData data = defaultMode == null ? null : resolveWeaponData(defaultMode.weapon());
        if (data == null) {
            return;
        }
        RVP_SubmunitionData submunition = data.getSubmunitionData();
        List<RVP_SubmunitionPayloadData> tandem = tandemPayloads(submunition);
        if (!tandem.isEmpty()) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.stage1", coreDamage(data)));
            RVP_SubmunitionPayloadData payload = tandem.get(0);
            RVP_WeaponData stage2 = resolveWeaponData(payload.resolveWeaponId(defaultMode.weapon()));
            if (stage2 != null) {
                tooltip.add(kvText("tooltip.rvp_gadget.label.stage2", coreDamage(stage2)));
            }
        } else {
            tooltip.add(kvText("tooltip.rvp_gadget.label.warhead", coreDamage(data)));
        }
        if (submunition.isEnabled() && tandem.isEmpty()) {
            for (RVP_SubmunitionReleaseData release : submunition.getReleases()) {
                if (!release.hasPayloads()) {
                    continue;
                }
                String trigger = triggerText(release);
                List<String> names = new ArrayList<>();
                for (RVP_SubmunitionPayloadData payload : release.getPayloads()) {
                    if (payload.getCount() <= 0) {
                        continue;
                    }
                    RVP_WeaponData payloadData = payload.getKind() == RVP_EnumSubmunitionPayloadKind.RVP_WEAPON
                            ? resolveWeaponData(payload.resolveWeaponId(defaultMode.weapon())) : null;
                    String name = payloadData == null ? String.valueOf(payload.resolveEntityType())
                            : RVP_LangHelper.resolveWeaponName(payloadData);
                    names.add(name + " ×" + payload.getCount());
                }
                if (!names.isEmpty()) {
                    tooltip.add(kvText("tooltip.rvp_gadget.label.release",
                            literal(trigger + ": " + String.join(", ", names))));
                }
            }
        }
    }

    private static void appendCompactTiming(List<Component> tooltip, LauncherSpec spec) {
        tooltip.add(kvText("tooltip.rvp_gadget.label.reload",
                Component.literal(seconds(spec.reloadTicks())).withStyle(style(COLOR_TIME))));
    }

    private static void appendCompactModes(List<Component> tooltip, LauncherSpec spec) {
        if (spec.fireModes().size() <= 1) {
            return;
        }
        tooltip.add(kvText("tooltip.rvp_gadget.label.modes", literal(modesText(spec))));
    }

    private static String modesText(LauncherSpec spec) {
        List<String> modes = new ArrayList<>();
        for (LauncherSpec.FireMode mode : spec.fireModes()) {
            String label = Component.translatable(mode.nameKey()).getString();
            if (mode.minRange() > 0) {
                label += " (" + tr("tooltip.rvp_gadget.label.min_range") + " " + fmt(mode.minRange())
                        + " " + tr("tooltip.rvp_gadget.unit.block") + ")";
            }
            modes.add(label);
        }
        return String.join(" / ", modes);
    }

    private static void appendMoveSpeed(List<Component> tooltip, LauncherSpec spec) {
        double factor = spec.moveSpeedFactor();
        if (factor >= 0.999D) {
            return;
        }
        int percent = (int) Math.round((1.0D - factor) * 100.0D);
        int color = factor <= 0.7D ? COLOR_SLOW_SEVERE : factor <= 0.8D ? COLOR_SLOW_MODERATE : COLOR_SLOW_MILD;
        MutableComponent value = Component.literal("-" + percent + "%").withStyle(style(color));
        value.append(Component.literal(" (" + tr("tooltip.rvp_gadget.label.slow") + ")").withStyle(style(color)));
        tooltip.add(kvText("tooltip.rvp_gadget.label.move_speed", value));
    }

    static void appendDescription(List<Component> tooltip, ResourceLocation defId) {
        appendDescription(tooltip, "tooltip." + defId.getNamespace() + "." + defId.getPath() + ".desc", descWidth());
    }

    private static void appendDescription(List<Component> tooltip, String key, int width) {
        if (!I18n.exists(key)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Style white = Style.EMPTY.withColor(COLOR_VALUE);
        Component text = Component.translatable(key).withStyle(white);
        for (FormattedCharSequence sequence : mc.font.split(text, width)) {
            tooltip.add(Component.literal(sequenceText(sequence)).withStyle(white));
        }
    }

    private static String sequenceText(FormattedCharSequence sequence) {
        StringBuilder builder = new StringBuilder();
        sequence.accept((index, style, codePoint) -> {
            builder.appendCodePoint(codePoint);
            return true;
        });
        return builder.toString();
    }

    private static void appendWeaponDetails(List<Component> tooltip, ResourceLocation weaponId,
                                            LauncherSpec.FireMode mode) {
        RVP_WeaponData data = resolveWeaponData(weaponId);
        if (data == null) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.warhead",
                    Component.literal(weaponId.toString()).withStyle(style(COLOR_MUTED))));
            return;
        }
        String weaponName = RVP_LangHelper.resolveWeaponName(data);
        String header = mode == null ? weaponName
                : Component.translatable(mode.nameKey()).getString() + " · " + weaponName;
        tooltip.add(sectionText(header));
        RVP_GuidanceData guidance = data.getGuidanceData();
        tooltip.add(kvText("tooltip.rvp_gadget.label.guidance",
                Component.literal(guidanceLabel(guidance.getGuidanceType())).withStyle(style(COLOR_GUIDANCE))));
        appendSpeedLine(tooltip, data);
        appendGravityLine(tooltip, data);
        appendDamageAndSubmunition(tooltip, weaponId, data, mode);
    }

    private static void appendSpeedLine(List<Component> tooltip, RVP_WeaponData data) {
        float initial = data.getProjectileVelocity() * 20.0F;
        float max = data.getProjectileData().getMaxSpeed() * 20.0F;
        String text = tr("tooltip.rvp_gadget.label.initial_speed") + " " + fmt(initial);
        if (max > initial + 0.01F) {
            text += " / " + tr("tooltip.rvp_gadget.label.max_speed") + " " + fmt(max);
        }
        tooltip.add(kvText("tooltip.rvp_gadget.label.speed",
                literal(text + " " + tr("tooltip.rvp_gadget.unit.blocks_per_second"))));
    }

    private static void appendGravityLine(List<Component> tooltip, RVP_WeaponData data) {
        float gravity = data.getProjectileData().getGravity();
        tooltip.add(kvText("tooltip.rvp_gadget.label.gravity", literal(fmt(gravity))));
    }

    private static void appendDamageAndSubmunition(List<Component> tooltip, ResourceLocation weaponId,
                                                   RVP_WeaponData data, LauncherSpec.FireMode mode) {
        RVP_SubmunitionData submunition = data.getSubmunitionData();
        boolean tandem = !tandemPayloads(submunition).isEmpty();
        String warheadKey = tandem ? "tooltip.rvp_gadget.label.stage1"
                : data.getWeaponKind() == RVP_EnumWeaponKind.BOMB
                ? "tooltip.rvp_gadget.label.damage" : "tooltip.rvp_gadget.label.warhead";
        tooltip.add(kvText(warheadKey, coreDamage(data)));
        appendDistanceDecay(tooltip, data, "tooltip.rvp_gadget.label.damage_decay");
        if (!submunition.isEnabled()) {
            appendMinRange(tooltip, mode);
            return;
        }
        for (RVP_SubmunitionReleaseData release : submunition.getReleases()) {
            if (!release.hasPayloads()) {
                continue;
            }
            String trigger = triggerText(release);
            if (tandem) {
                tooltip.add(sectionInline("tooltip.rvp_gadget.label.tandem", trigger));
            } else {
                tooltip.add(kvText("tooltip.rvp_gadget.label.release", literal(trigger)));
            }
            for (RVP_SubmunitionPayloadData payload : release.getPayloads()) {
                if (payload.getCount() <= 0) {
                    continue;
                }
                if (payload.getKind() != RVP_EnumSubmunitionPayloadKind.RVP_WEAPON) {
                    tooltip.add(indent(kvText("tooltip.rvp_gadget.label.payload",
                            literal(String.valueOf(payload.resolveEntityType()) + " ×" + payload.getCount()))));
                    continue;
                }
                RVP_WeaponData payloadData = resolveWeaponData(payload.resolveWeaponId(weaponId));
                if (payloadData == null) {
                    continue;
                }
                if (tandem) {
                    tooltip.add(kvText("tooltip.rvp_gadget.label.stage2", coreDamage(payloadData)));
                    appendDistanceDecay(tooltip, payloadData, "tooltip.rvp_gadget.label.stage2_decay");
                } else {
                    tooltip.add(kvText("tooltip.rvp_gadget.label.payload",
                            Component.literal(RVP_LangHelper.resolveWeaponName(payloadData) + " ×" + payload.getCount())
                                    .withStyle(style(COLOR_AMMO))));
                    tooltip.add(indent(kvText("tooltip.rvp_gadget.label.warhead", coreDamage(payloadData))));
                    appendDistanceDecay(tooltip, payloadData, "tooltip.rvp_gadget.label.stage2_decay");
                    RVP_NapalmData napalm = payloadData.getDetonateData().getNapalmData();
                    if (napalm != null) {
                        RVP_Explosion explosion = payloadData.getExplosionData();
                        float radius = napalm.resolveAreaRadius(explosion == null ? 0 : explosion.radius);
                        List<String> parts = new ArrayList<>();
                        parts.add(tr("tooltip.rvp_gadget.label.napalm_radius") + " " + fmt(radius) + " "
                                + tr("tooltip.rvp_gadget.unit.block"));
                        parts.add(tr("tooltip.rvp_gadget.label.duration") + " " + seconds(napalm.getAreaDurationTicks()));
                        if (napalm.getBurn() != null) {
                            parts.add(tr("tooltip.rvp_gadget.label.burn_damage") + " "
                                    + fmt(napalm.getBurn().getTotalDamage()) + " / "
                                    + seconds(napalm.getBurn().getDurationTicks()));
                        }
                        tooltip.add(indent(kvText("tooltip.rvp_gadget.label.napalm", literal(String.join(" · ", parts)))));
                    }
                }
            }
        }
        appendMinRange(tooltip, mode);
    }

    private static void appendMinRange(List<Component> tooltip, LauncherSpec.FireMode mode) {
        if (mode != null && mode.minRange() > 0) {
            tooltip.add(kvText("tooltip.rvp_gadget.label.min_range",
                    Component.literal(fmt(mode.minRange()) + " " + tr("tooltip.rvp_gadget.unit.block"))
                            .withStyle(style(COLOR_EXPLOSION))));
        }
    }

    private static void appendDistanceDecay(List<Component> tooltip, RVP_WeaponData data, String labelKey) {
        List<String> parts = new ArrayList<>();
        for (RVP_DamageDecayRuleData rule : data.getCollisionData().getDamageDecayRules()) {
            if (rule.isAngleDomain()) {
                continue;
            }
            String type = rule.getType().toLowerCase(Locale.ROOT);
            if (!"linear".equals(type) && !"constant".equals(type) && !"segmented".equals(type)) {
                continue;
            }
            float start = rule.evaluateSample(rule.getStartDistance());
            float end = rule.evaluateSample(rule.getBandEnd());
            parts.add(fmt(rule.getStartDistance()) + "~" + fmt(rule.getBandEnd()) + " "
                    + tr("tooltip.rvp_gadget.unit.block") + " → "
                    + fmt(start * 100.0F) + "%~" + fmt(end * 100.0F) + "%");
        }
        if (!parts.isEmpty()) {
            tooltip.add(kvText(labelKey, literal(String.join(" · ", parts))));
        }
    }

    private static Component coreDamage(RVP_WeaponData data) {
        MutableComponent result = Component.empty();
        boolean hasPart = false;
        float direct = data.getDirectDamage();
        if (direct > 0) {
            result.append(Component.translatable("tooltip.rvp_gadget.label.direct").withStyle(style(COLOR_LABEL)));
            result.append(Component.literal(" " + fmt(direct)).withStyle(style(COLOR_DIRECT)));
            hasPart = true;
        }
        RVP_Explosion explosion = data.getExplosionData();
        if (explosion != null && explosion.explode) {
            if (hasPart) {
                result.append(Component.literal(" · ").withStyle(style(COLOR_MUTED)));
            }
            result.append(Component.translatable("tooltip.rvp_gadget.label.explosion").withStyle(style(COLOR_LABEL)));
            result.append(Component.literal(" " + fmt(explosion.damage)).withStyle(style(COLOR_EXPLOSION)));
            result.append(Component.literal(" (" + tr("tooltip.rvp_gadget.label.radius") + " " + fmt(explosion.radius) + ")")
                    .withStyle(style(COLOR_LABEL)));
            hasPart = true;
        }
        if (!hasPart) {
            result.append(Component.literal("-").withStyle(style(COLOR_MUTED)));
        }
        return result;
    }

    private static List<RVP_SubmunitionPayloadData> tandemPayloads(RVP_SubmunitionData submunition) {
        List<RVP_SubmunitionPayloadData> result = new ArrayList<>();
        if (submunition == null || !submunition.isEnabled()) {
            return result;
        }
        for (RVP_SubmunitionReleaseData release : submunition.getReleases()) {
            if (!isImpactTrigger(release)) {
                continue;
            }
            for (RVP_SubmunitionPayloadData payload : release.getPayloads()) {
                if (payload.getKind() == RVP_EnumSubmunitionPayloadKind.RVP_WEAPON && payload.getCount() > 0) {
                    result.add(payload);
                }
            }
        }
        return result;
    }

    private static boolean isImpactTrigger(RVP_SubmunitionReleaseData release) {
        Set<RVP_EnumSubmunitionTrigger> triggers = release.getTriggers();
        return triggers.contains(RVP_EnumSubmunitionTrigger.ON_ENTITY_HIT)
                || triggers.contains(RVP_EnumSubmunitionTrigger.ON_BLOCK_HIT)
                || triggers.contains(RVP_EnumSubmunitionTrigger.ON_APS_INTERCEPT)
                || triggers.contains(RVP_EnumSubmunitionTrigger.ON_IMPACT)
                || triggers.contains(RVP_EnumSubmunitionTrigger.ON_FUSE);
    }

    private static String triggerText(RVP_SubmunitionReleaseData release) {
        Set<RVP_EnumSubmunitionTrigger> triggers = release.getTriggers();
        List<String> parts = new ArrayList<>();
        if (triggers.contains(RVP_EnumSubmunitionTrigger.IN_FLIGHT)) {
            parts.add(tr("tooltip.rvp_gadget.label.in_flight") + " " + seconds(release.getDelayTick())
                    + " " + tr("tooltip.rvp_gadget.label.after"));
        }
        if (triggers.contains(RVP_EnumSubmunitionTrigger.ON_ENTITY_HIT)) {
            parts.add(tr("tooltip.rvp_gadget.trigger.entity_hit"));
        }
        if (triggers.contains(RVP_EnumSubmunitionTrigger.ON_BLOCK_HIT)) {
            parts.add(tr("tooltip.rvp_gadget.trigger.block_hit"));
        }
        if (triggers.contains(RVP_EnumSubmunitionTrigger.ON_APS_INTERCEPT)) {
            parts.add(tr("tooltip.rvp_gadget.trigger.aps_intercept"));
        }
        if (triggers.contains(RVP_EnumSubmunitionTrigger.ON_IMPACT) && parts.isEmpty()) {
            parts.add(tr("tooltip.rvp_gadget.trigger.impact"));
        }
        if (triggers.contains(RVP_EnumSubmunitionTrigger.ON_FUSE) && parts.isEmpty()) {
            parts.add(tr("tooltip.rvp_gadget.trigger.fuse"));
        }
        return String.join(" / ", parts);
    }

    private static String guidanceLabel(RVP_EnumGuidanceType type) {
        String key = "tooltip.rvp_gadget.guidance." + type.name().toLowerCase(Locale.ROOT);
        return I18n.exists(key) ? tr(key) : type.name();
    }

    private static String zoomText(LauncherSpec spec) {
        List<String> levels = new ArrayList<>();
        for (double zoom : spec.zoomLevels()) {
            levels.add(fmt(zoom) + "×");
        }
        return String.join(" / ", levels);
    }

    private static float maxFinite(RVP_Range<Float> range) {
        if (range == null || range.intervals().isEmpty()) {
            return 0;
        }
        RVP_Range.Interval<Float> first = range.intervals().get(0);
        return first.upper() == null ? 0 : first.upper();
    }

    private static RVP_WeaponData resolveWeaponData(ResourceLocation id) {
        return RVPEquipmentAdapter.resolveWeapon(id).map(RVPEquipmentAdapter.ResolvedWeapon::data).orElse(null);
    }

    private static MutableComponent section(String key) {
        return Component.translatable(key).withStyle(style(COLOR_HEADER)).withStyle(ChatFormatting.BOLD);
    }

    private static MutableComponent sectionText(String text) {
        return Component.literal("· " + text).withStyle(style(COLOR_HEADER));
    }

    private static MutableComponent sectionInline(String key, String value) {
        return Component.translatable(key).withStyle(style(COLOR_HEADER))
                .append(Component.literal(": " + value).withStyle(style(COLOR_VALUE)));
    }

    private static MutableComponent kv(String key, Component value) {
        return Component.translatable(key).withStyle(style(COLOR_LABEL))
                .append(Component.literal(": ").withStyle(style(COLOR_MUTED)))
                .append(value);
    }

    private static MutableComponent kvText(String key, Component value) {
        return kv(key, value);
    }

    private static MutableComponent literal(Object value) {
        return Component.literal(String.valueOf(value)).withStyle(style(COLOR_VALUE));
    }

    private static MutableComponent time(int ticks) {
        return Component.literal(seconds(ticks)).withStyle(style(COLOR_TIME));
    }

    private static MutableComponent indent(MutableComponent line) {
        return Component.literal("  ").append(line);
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private static Style style(int color) {
        return Style.EMPTY.withColor(color);
    }

    private static String seconds(int ticks) {
        return fmt(ticks / 20.0D) + " " + tr("tooltip.rvp_gadget.unit.second");
    }

    private static String deg(double value) {
        return fmt(value) + "°";
    }

    private static String fmt(double value) {
        double rounded = Math.rint(value);
        if (Math.abs(value - rounded) < 1.0E-4D) {
            return String.valueOf((long) rounded);
        }
        String text = String.format(Locale.ROOT, "%.2f", value);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.endsWith(".")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    private static int descWidth() {
        try {
            int guiWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
            return Math.max(120, Math.min(220, guiWidth - 32));
        } catch (RuntimeException ignored) {
            return 200;
        }
    }
}
