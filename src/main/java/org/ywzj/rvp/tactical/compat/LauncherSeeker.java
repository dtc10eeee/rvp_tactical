package org.ywzj.rvp.tactical.compat;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.guidance.RVP_SeekerTargetFilter;
import org.ywzj.rvp.util.RVP_AimPointResolver;
import org.ywzj.rvp.weapon.data.RVP_GuidanceData;
import org.ywzj.rvp.weapon.data.RVP_GuidanceDataIR;
import org.ywzj.rvp.weapon.data.RVP_Range;
import org.ywzj.rvp.weapon.data.RVP_WeaponData;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import org.ywzj.vehicle.entity.vehicle.FixedWingVehicle;
import org.ywzj.vehicle.entity.vehicle.RotaryWingVehicle;

/**
 * 单兵红外寻的锁定：沿用 RVP 武器 JSON 的导引头包络（锁距范围、锁定半角、锁定驻留刻）与归属过滤，
 * 客户端做 HUD 进度、服务端 tick 做权威锁定并在发射时复核；不依赖载具 WeaponUnit。
 */
public final class LauncherSeeker {

    private static final float MIN_HALF_ANGLE_DEG = 2.0F;
    private static final float LOCKED_HALF_ANGLE_DEG = 12.0F;

    public record LockState(int targetId, int dwellTicks, int requiredTicks, boolean locked) {
        public static final LockState EMPTY = new LockState(-1, 0, 0, false);
    }

    public record Result(@Nullable Entity target, @Nullable LockState state, float progress, boolean locked,
                         double distance, int requiredTicks) {
        public static final Result NONE = new Result(null, null, 0.0F, false, 0.0D, 0);
    }

    private LauncherSeeker() {}

    public static Result update(Level level, Entity holder, LauncherSpec spec, RVP_WeaponData data,
                                @Nullable LockState previous) {
        RVP_GuidanceData guidance = data == null ? null : data.getGuidanceData();
        if (level == null || holder == null || guidance == null) {
            return Result.NONE;
        }
        int requiredTicks = Math.max(1, RVP_GuidanceDataIR.resolveLockDwellTick(guidance));
        float halfAngle = Math.max(MIN_HALF_ANGLE_DEG, guidance.getMaxLockHalfAngle());
        float lockedHalfAngle = Math.max(halfAngle, LOCKED_HALF_ANGLE_DEG);
        double maxRange = maxRange(guidance.getLockTargetDistanceRange(), 256.0D);
        RVP_Range<Float> range = guidance.getLockTargetDistanceRange();
        Vec3 eye = holder.getEyePosition();
        Vec3 look = holder.getViewVector(1.0F).normalize();
        AABB box = holder.getBoundingBox().inflate(maxRange);

        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        double bestDistance = 0.0D;
        double bestAngle = 0.0D;
        boolean previousStillValid = false;

        // 已锁定目标优先保持：允许稍大的追踪半角，其余规则不变。
        if (previous != null && previous.locked()) {
            Entity prev = level.getEntity(previous.targetId());
            if (prev != null && isValidCandidate(level, holder, spec, prev)) {
                Entity root = root(prev);
                Vec3 center = aimPoint(root);
                double dist = center.distanceTo(eye);
                double angle = angleDeg(look, center.subtract(eye));
                if (rangeAllows(range, dist) && !blocked(level, holder, eye, center)
                        && angle <= lockedHalfAngle) {
                    return new Result(root, new LockState(root.getId(), requiredTicks, requiredTicks, true),
                            1.0F, true, dist, requiredTicks);
                }
                previousStillValid = true;
            }
        }
        if (previousStillValid) {
            previous = null;
        }

        for (Entity entity : level.getEntities(holder, box,
                candidate -> candidate != null && candidate.isAlive() && isValidCategory(spec, candidate)
                        && RVP_SeekerTargetFilter.allows(holder, null, candidate))) {
            Entity root = root(entity);
            Vec3 center = aimPoint(root);
            double dist = center.distanceTo(eye);
            if (!rangeAllows(range, dist)) {
                continue;
            }
            Vec3 toTarget = center.subtract(eye);
            if (toTarget.lengthSqr() < 1.0E-6D) {
                continue;
            }
            double angle = angleDeg(look, toTarget);
            if (angle > halfAngle) {
                continue;
            }
            if (blocked(level, holder, eye, center)) {
                continue;
            }
            double score = angle / Math.max(halfAngle, 1.0F) + dist / Math.max(maxRange, 1.0D);
            if (score < bestScore) {
                bestScore = score;
                best = root;
                bestDistance = dist;
                bestAngle = angle;
            }
        }
        if (best == null) {
            return Result.NONE;
        }
        int dwell = previous != null && previous.targetId() == best.getId() ? previous.dwellTicks() + 1 : 1;
        boolean locked = dwell >= requiredTicks;
        LockState state = new LockState(best.getId(), dwell, requiredTicks, locked);
        float progress = Mth.clamp((float) dwell / (float) requiredTicks, 0.0F, 1.0F);
        return new Result(best, state, progress, locked, bestDistance, requiredTicks);
    }

    public static boolean isValidCategory(LauncherSpec spec, Entity candidate) {
        Entity root = root(candidate);
        List<String> targets = spec.lockTargets();
        boolean air = root instanceof FixedWingVehicle || root instanceof RotaryWingVehicle;
        boolean vehicle = root instanceof AbstractVehicle;
        boolean living = root instanceof LivingEntity && !(root instanceof AbstractVehicle);
        for (String category : targets) {
            switch (category) {
                case "air_vehicle" -> {
                    if (air) {
                        return true;
                    }
                }
                case "ground_vehicle" -> {
                    if (vehicle && !air) {
                        return true;
                    }
                }
                case "any_vehicle" -> {
                    if (vehicle) {
                        return true;
                    }
                }
                case "living" -> {
                    if (living) {
                        return true;
                    }
                }
                default -> {
                }
            }
        }
        return false;
    }

    private static boolean isValidCandidate(Level level, Entity holder, LauncherSpec spec, Entity entity) {
        return entity.isAlive() && isValidCategory(spec, entity)
                && RVP_SeekerTargetFilter.allows(holder, null, entity);
    }

    public static Entity root(Entity entity) {
        Entity current = entity;
        int guard = 0;
        while (current instanceof PartEntity<?> part && guard++ < 8) {
            current = part.getParent();
        }
        return current;
    }

    public static Vec3 aimPoint(Entity target) {
        Vec3 fallback = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
        try {
            return RVP_AimPointResolver.resolveLargestObbCenter(target, fallback);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean blocked(Level level, Entity holder, Vec3 eye, Vec3 center) {
        Vec3 delta = center.subtract(eye);
        double dist = delta.length();
        if (dist < 0.5D) {
            return false;
        }
        HitResult hit = level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, holder));
        if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult) {
            return hit.getLocation().distanceToSqr(eye) < (dist - 0.35D) * (dist - 0.35D);
        }
        return false;
    }

    private static double angleDeg(Vec3 look, Vec3 toTarget) {
        double len = toTarget.length();
        if (len < 1.0E-6D) {
            return 0.0D;
        }
        double dot = Mth.clamp(look.dot(toTarget.scale(1.0D / len)), -1.0D, 1.0D);
        return Math.toDegrees(Math.acos(dot));
    }

    private static boolean rangeAllows(@Nullable RVP_Range<Float> range, double distance) {
        if (range == null) {
            return true;
        }
        try {
            return range.contains((float) distance);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static double maxRange(@Nullable RVP_Range<Float> range, double fallback) {
        if (range == null) {
            return fallback;
        }
        double max = 0.0D;
        boolean unbounded = false;
        for (RVP_Range.Interval<Float> interval : range.intervals()) {
            if (interval.upper() == null) {
                unbounded = true;
            } else {
                max = Math.max(max, interval.upper());
            }
        }
        if (unbounded) {
            return Math.max(fallback, 512.0D);
        }
        return max > 0.0D ? Math.min(max, 512.0D) : fallback;
    }
}
