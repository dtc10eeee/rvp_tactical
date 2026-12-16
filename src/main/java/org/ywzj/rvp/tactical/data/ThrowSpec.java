package org.ywzj.rvp.tactical.data;

/**
 * 投掷式道具的投掷参数。
 *
 * @param speedBlocksPerTick 投掷初速，单位格/游戏刻，必须为 (0, 16] 的有限数
 * @param inheritMotion      是否把玩家当前运动并入初速
 */
public record ThrowSpec(double speedBlocksPerTick, boolean inheritMotion) {
}
