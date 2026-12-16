package org.ywzj.rvp.tactical.server;

import java.util.List;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;

/** 服务端当前一代道具目录的只读快照持有者（主线程发布，其他线程可见）。 */
public final class ServerEquipmentCatalog {

    private static volatile EquipmentCatalog current = EquipmentCatalog.build(0, List.of(), null);
    private static volatile int generation = 0;

    private ServerEquipmentCatalog() {}

    public static EquipmentCatalog current() {
        return current;
    }

    /** 下一次发布的代次（下一个正整数）。 */
    public static synchronized int nextGeneration() {
        return generation + 1;
    }

    public static synchronized void publish(EquipmentCatalog catalog) {
        current = catalog;
        generation = catalog.generation();
    }
}
