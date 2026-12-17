package org.ywzj.rvp.tactical.data;

import java.util.Set;
import com.google.gson.JsonObject;

/**
 * 武器层（{@code data/<ns>/weapons/*.json}）上的附属行为属性，写在顶层可选对象 {@code tactical_data} 中，
 * RVP 反序列化忽略未知键。缺省或未写按 false 处理，不影响其他 RVP 武器。
 *
 * @param remoteDetonatable 是否允许被遥控起爆器引爆（如 C4 炸药）
 */
public record WeaponTraits(boolean remoteDetonatable) {

    public static final WeaponTraits NONE = new WeaponTraits(false);
    public static final String KEY = "tactical_data";
    private static final Set<String> KEYS = Set.of("remote_detonatable");

    /** 解析武器 JSON 顶层对象中的 {@code tactical_data}；未配置返回 NONE，字段类型不对抛出校验异常。 */
    public static WeaponTraits fromWeaponJson(String origin, JsonObject weaponJson) {
        if (!weaponJson.has(KEY)) {
            return NONE;
        }
        String path = JsonAccess.child("", KEY);
        JsonObject obj = JsonAccess.requireObject(origin, path, weaponJson.get(KEY));
        JsonAccess.requireOnlyKeys(origin, path, obj, KEYS);
        boolean remote = obj.has("remote_detonatable")
                && JsonAccess.requireBoolean(origin, path, obj, "remote_detonatable");
        return new WeaponTraits(remote);
    }
}
