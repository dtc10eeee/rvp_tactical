package org.ywzj.rvp.tactical.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 包清单（{@code data/<namespace>/tactical/manifest.json}）。
 *
 * @param schemaVersion 当前 1
 * @param revision      作者维护的正整数，独立于网络协议与服务器重载代次
 * @param requires      依赖的包 namespace → 要求的最低 revision，保持声明顺序
 */
public record PackManifest(int schemaVersion, int revision, Map<String, Integer> requires) {

    public PackManifest {
        requires = requires == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(requires));
    }
}
