package org.ywzj.rvp.tactical.client;

/** 发射器目录同步回调：当前仅作为扩展点（配置本体由 LauncherSpecs 保存）。 */
public final class ClientLauncherCatalog {

    private ClientLauncherCatalog() {}

    public static void onCatalogUpdated() {
        LauncherClientState.onCatalogUpdated();
    }
}
