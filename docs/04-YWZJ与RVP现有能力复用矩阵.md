# 04　YWZJ 与 RVP 现有能力复用矩阵

[返回总览](README.md) · [RVP 调用边界](08-RVP接口适配方案.md) · [模型与缓存](09-SBM模型渲染适配方案.md)

**首期优先复用 RVP 原生实体。** 现有上下文重载可传入初始运动。未核到能直接满足 C4 和反坦克地雷全部需求的生命周期契约。见 [08](08-RVP接口适配方案.md) 和 [13](13-投掷与放置道具专项调研.md)。本体的读、写、存档和同步路径单列于 [15](15-YWZJ数据驱动与双向序列化.md)。[14](14-公开API与BFMC重生信标.md) 核查 1.20.1 的 BFMC 部署与授权。

## 取证范围与读表方法

本页按 2026-12-14 本地源码和已有 JAR 静态核查。行号以工作区文件为准，未启动游戏。下列前缀同时表示源码目录与 Java 包根，表内路径省略 `.java`，例如 `V/api/YwzjVehicleAPI:39` 对应 `org.ywzj.vehicle.api.YwzjVehicleAPI` 第 39 行。带 `$` 的内部类与外层类同文件。

|前缀|源码根|分支与提交|
|---|---|---|
|V|[ywzj_vehicle/src/main/java/org/ywzj/vehicle](../../ywzj_vehicle/src/main/java/org/ywzj/vehicle)|`1.20.1-dev@6170a2261d4d`|
|R|[ywzj_rvp/src/main/java/org/ywzj/rvp](../../ywzj_rvp/src/main/java/org/ywzj/rvp)|`master@1959f6789b66`|
|P|[ywzj_rvp/limitless_vehicle](../../ywzj_rvp/limitless_vehicle)|只读根权威包。以磁盘内容为准，不能由主仓提交号推断资产版本|
|B|[bfmc-core/src/main/java/top/tv90/bfmc](../../bfmc-core/src/main/java/top/tv90/bfmc)|`main@ef7fd59f7fd5`|

**直接调用**表示指定条件下有现成公开入口。**需要适配**表示有可调用的底层能力或可参照的模式，需自行保证上下文。**需要上游扩展**只用于坚持某项特定语义、现有接口无法满足的情况。**需要新建**表示由附属模组自行负责。Java 的 `public` 只保证可见性，`api` 以外的实现类仍要锁定版本验证。表中的私有方法仅作证据。

## 1　包发现、注册、数据与重载

|能力|现有入口及证据|实际前提、依赖与缺口|结论|
|---|---|---|---|
|外部内容包|`V/YwzjVehicle:31–32`、`V/all/AllEvents$AllModEvents.onAddPackFinders:63–69`、`V/resource/VehiclePackLoader.loadPacks/getVehiclePacks:77–94,124–164,263–265`|本体在启动时扫描 `limitless_vehicle` 并向 Forge 加入 RepositorySource。取已发现的列表作只读输入，勿再次调用含默认包检查的 `scanVehiclePacks()`。新增物理包按重启处理|直接调用|
|包校验与子包|`V/resource/VehiclePackLoader:169–253` 的 `readMeta/buildVehiclePacks/checkDependencies`，`P/rvp/vehicle_pack.meta.json:1–10`、`P/rvp_fixed_weapons/vehicle_pack.meta.json:1–10`|源码检查首层目录或小写 `.zip` 根的 `vehicle_pack.meta.json`，namespace 重复时后遇到的条目被跳过。`dependencies` 查 Forge `ModList` 中的 Mod 版本。两个样本的 namespace 各异，子包描述写了依赖主包，描述文本不执行检查|需要新建子包依赖、循环和跨包引用校验|
|JSON 扫描|`V/util/ResourceScanner.scanDirectory:61–105`|接收 `ResourceManager`、目录或 `FileToIdConverter` 和 Gson，按资源 ID 返回映射。单个解析失败会记日志后跳过，已被资源优先级遮蔽的定义也不能靠返回值判重。要求整批失败保旧时，需先查资源栈、严格解析并收集错误|需要适配|
|物品注册和实例|`V/all/AllItems.registerItem/register:17–27,40–50`、`V/item/VehicleSpawnItem.createInstance/use:36–43,64–90`。`R/RVP_MOD:49–58`、`R/all/RVP_Items.register:14–29`、`R/item/RVP_FireSupportTerminalItem.use/getName:26–55`|固定注册项 + ItemStack NBT 绑定定义。RVP 终端由服务端发实例 UUID，显示名缓存不授权。`R/firesupport/server/RVP_FireSupportTerminalIdentity.isTerminal:108–110` 只接受自己的注册项|需要新建独立 DeferredRegister 与实例标签。复用绑定模式|
|服务端索引|`V/custom/CommonAssetsManager.onReload/vehicleWeaponManager:34–57,116–118`、`V/custom/VehicleWeaponManager.prepare/apply/getIndex:66–94,100–143`|依次注册结构、武器、载具监听器，完成后换管理器。`weapons` 按 `type` 解析，缺 namespace 补的是本体命名空间。未知类型或坏条目可能无索引。`INSTANCE` 为空时读客户端缓存，独服授权必须在有效服务端阶段|直接调用本体索引，延后检查外键|
|公开武器查询|`V/api/YwzjVehicleAPI.getVehicleWeaponManager:33–41` → `V/api/custom/IVehicleWeaponManager.getIndex:14–21` → `V/custom/weapon/VehicleWeaponIndex.data:17–24`。`R/all/RVP_WeaponTypes:29–100`|配置类型在 `rvp` 命名空间注册，反序列化绑定 kind。`deserialize` 为包内方法。按完整 ID 查 Optional，核对 `data() instanceof RVP_WeaponData`，不自己解析或改写上游对象|直接调用|
|候选提交|`R/firesupport/config/RVP_FireSupportProfileManager.tryPublish/snapshot/publishPreparedCandidates:36–101`、`R/firesupport/server/RVP_FireSupportProfileSyncService.onDatapackSync:17–29`|RVP 先保存候选，在 ServerStarted 或 OnDatapackSync 时用同轮索引交叉校验，解析器拒绝则沿用上版。它的快照专属火力支援，且扫描器跳过的文件不一定能进入校验|需要新建道具快照，复用时序|
|创造栏|`V/all/AllTabs.register:43–83`、`R/resource/RVP_VehiclePackInstaller.ensureInstalled:48–75`、`R/resource/RVP_PackTabInjector.injectIfNeeded:48–81`|本体按包 namespace 建页，默认内容取载具数据。RVP 特定安装路径会补扫、补注册。单有道具定义不能自动列入载具页。附属模组不调用安装器，不再解包或覆盖资源|需要新建自己的道具陈列入口。首启与二启检查空页、图标和重复项|
|同步与重载|`V/custom/CommonAssetsManager.onDatapackSync/fromNetwork:59–109`、`V/command/sub/ReloadCommand.get:37–73`、`R/debug/RVP_LightReloadCommand.get:57–97`、`R/client/RVP_ClientReloadListeners.onRegisterReloadListeners:20–52`|本体这条同步链只发结构、武器和载具三张表。`/ywzj_vehicle reload` 和 `/rvp reload` 分别跑指定 manager 并重建载具，后一条不刷新模型。不能承诺两条命令会触发附属监听器。独服、整合服各测外部包 data 可见性及热更新|需要新建道具数据同步和客户端资源 listener|

物理侧差异需单独验收。`V/YwzjVehicle:31–32` 按 Dist 设置 `packType`，本体 `AllEvents:67–68` 又参加包发现。`R/client/RVP_ClientReloadListeners:47–51` 为部分 RVP 客户端配置额外注册了重载入口。不能用客户端能显示贴图推断服务端读到了道具定义，尤其要测单人整合服。定义的唯一裁决方始终是逻辑服务端。

## 2　游戏实体、载具、装备与生命周期

|能力|现有入口及证据|实际前提、依赖与缺口|结论|
|---|---|---|---|
|载具创建|`V/api/YwzjVehicleAPI.summon/getVehicleDataManager:16–25,43–45`、`V/custom/vehicle/BaseVehicleData.construct:56–85`、`V/item/VehicleSpawnItem.use:82–89`|`summon` 未检查 `addFreshEntity` 返回值。要关联道具扣除时学 `VehicleSpawnItem`，先构造、校验，再按实际入世结果提交。只适用于真正的 AbstractVehicle|需要适配|
|完整武器站|`V/custom/weapon/VehicleWeaponIndex.create:22–24`、`V/vehicle/weapon/AbstractVehicleWeapon:83–97,128–130`、`R/weapon/core/RVP_WeaponBase:59–66`、`R/weapon/core/RVP_ProjectileWeapon.shoot:107,292–295`|要求真实载具、WeaponUnit 和部件同步数据。`prepareShot` 直接取站的根单元。`R/weapon/core/RVP_WeaponFireController.syncClientInput:64–90` 还依赖本地玩家和所选站|需要适配真实载具。独立道具不得构造空站冒用|
|无车游戏实体|`R/weapon/core/RVP_ProjectileSpawner.spawn:84–90,164–221`、同包 `RVP_ProjectileSpawnContext:20–58`、`RVP_ProjectileEntityFactory.supports:22–39`、`RVP_ProjectileSpawnResult.spawned:7–18`|仅 Context 重载可明确省略车辆与站，要求同服务端世界的 LivingEntity owner。`R/firesupport/delivery/RVP_VerticalProjectileDelivery.deliver:51,120` 有现成调用。构造出对象仍可能入世失败|直接调用生成入口。完整业务需适配，见 08|
|短效烟雾|`R/countermeasure/RVP_SmokeEntity.createDetonationCloud:66–76,208–224`、`R/all/RVP_Entities:102–109`、`R/entity/projectile/RVP_BaseBullet:5611–5621`|工厂只构造云，入世另判成功。实体同步字段并设 `noSave`，有现成 renderer。RVP 已处理的效果不得再发一次。它还实现 `SightObstruction`，纯装饰不能直接套用|直接调用，限相同游戏语义|
|母车部署和控制|`R/uav/RVP_DeployableUavService.deployLinkedUav/switchToLinkedUav:96–171`、`V/item/UavControllerItem.use/interactEntity:37–70`|前者须有真实母车，玩家需获席位许可，子体也是载具。后者虽可手持配对，目标仍须为 UAV 载具，重连涉及骑乘|需要适配。普通部署物用自己的所有权与交互|
|卸载与唯一实例|`R/uav/RVP_DeployableUavStateSavedData.get/snapshot/recordDeployment/beginTermination/finishTermination/load/save:105–158,169–199`、`R/uav/RVP_DeployableUavService:127–162,1273`|存储挂在 overworld，按母车、子机 UUID 防重。当前内存查不到实体也可能已部署。记录失败会回滚新子体。既有表不接受通用道具键|需要新建。复用持久化与去重思路|
|降落伞|`V/all/AllItems:27`、`V/item/ParachutePackItem.canOpen/open/isOpen/close:53–90,143`|`canOpen` 检查胸甲槽本体 `PARACHUTE_PACK`、耐久、飞行环境等，`open` 校验服务端。新物品仅继承该类不能通过注册项测试|直接复用本体物品，独立道具换装需适配|
|维修与补给|`V/item/RepairToolItem.use/onUseTick:60–102`、`R/maintenance/server/RVP_MaintenanceRuntimeManager.tryStart:159–180`、`R/supply/api/RVP_VehicleSupplyApi.query:9–24,64–99`|本体手持维修逻辑面向载具。RVP 快修另查主乘员和模块。补给 API 仅声明 `APS` 资格，返回许可，不向玩家物品栏发放物品|需要新建医疗与玩家补给，不能泛化既有许可|
|APS 和固定设施|`R/event/RVP_ApsEventHandler.onEntityJoinLevel/onEntityLeaveWorld/onServerTick:26–68`、`R/vehicle/RVP_ApsRuntimeManager.onVehicleJoin/onVehicleLeave/tick:94–124`、`R/entity/gunner/RVP_GunnerVehicleTickService.onServerTick:45–80`|这些入口以载具为宿主。独立设备没有自动加入上述生命周期的公开契约。能否沿用载具行为要先验证真实载具模板、控制权、房间资格和 UI|需要适配。若坚持非载具宿主又要求原生完整行为，需要上游扩展|

## 3　玩家身份、联网与分端

|能力|现有入口及证据|实际前提、依赖与缺口|结论|
|---|---|---|---|
|对局身份|`R/iff/api/RVP_IffApi.hasProvider/findMatch/identityOf/managedRelation/relation/allowsContact:32–95`、`R/iff/api/RVP_IffIdentity.known/relationTo:15–35`、`R/iff/RVP_DefaultIff.relation:14–35`|优先读当前 ServerLevel 对局。受管未知身份和跨局关系不可授权。局外才适用本体队伍语义。注册提供器是单例操作，附属模组仅消费。关系判断不能证明道具所有权或当前可部署|直接调用，另查房间与道具权限|
|实体与方块标记|`R/targeting/RVP_MarkedTargetManager.markerTarget/markEntity/markBlock/getMarkedEntityEntries/getMarkedBlock:40–51,90–108,125–177,207–246`|写入方为 ServerPlayer，过期值按维度绝对游戏时间。乘员折合到载具，实体按共享范围和目标去重并跟随当前位置，方块每范围只保留最新。局内需 `canShareMarks`|直接调用，限允许此种共享粒度的功能|
|观察者快照|`R/network/RVP_TacticalRevealSyncService.scope/invalidate/onServerTick/buildSnapshot:41,65–85,123–150,179–238,286–321`|每五个 Tick 常规更新，观察者身份版本变化可提前更新，空内容也切换版本。按世界收集后按观察者授权。`buildSnapshot(player)` 单次也收集世界，禁按每台道具每 Tick 调用|需要适配。设备私有快照单独发|
|网络|`R/network/RVP_Network.init:62–83`、`R/network/C2SDeployDeployableUav.handle:19–60`、`R/RVP_MOD:67–77`|`ywzj_rvp:main` 双端严格等于 `70`，编号由 RVP 管理。C2S 处理取 Context 发送者并排到主线程。现成包调用原业务，不能借用编号或改变消息意义|需要新建独立通道及版本|
|物理侧隔离|`R/RVP_MOD:59–64`、`R/client/bridge/RVP_ClientActionsAccess:10–38`、`R/item/RVP_FireSupportTerminalItem.use:26–42`|RVP 服务端通过 DistExecutor 选 NOOP，客户端才接入真实类。仅可调用现有语义相同的桥方法。新增 HUD、粒子、按键在本模组客户端注册，公共签名不出现客户端类型|需要适配。新模组独立分端，不修改 RVP 桥|

**BFMC 版本风险。** `ywzj_rvp/src/main/resources/META-INF/mods.toml:41–43` 对可选 `bfmc` 声明 `[0.1.2,)`，`bfmc-core/build.gradle:7` 为 `0.1.0`。在 B 的本地 Java 源中检索 `RVP_IffApi`、`RVP_IIffProvider`、`registerProvider` 未找到接线证据，无法据此认定运行服版本或提供器状态。在 BFMC 对局模式缺少有效对接时拒绝跨人共享，不借原版队伍放行。同一玩家回收还须校验维度、实例、当前房间及对局，见 [多人同步](10-多人同步与性能设计.md)。

## 4　客户端表现

|能力|现有入口及证据|实际前提、依赖与缺口|结论|
|---|---|---|---|
|Bedrock 数据|`V/client/resource/ClientAssetsManager.registerListeners/getModel/getAnimation/getWeaponDisplay:42–84,109–133,158–164`、`R/client/resource/vehicle/RVP_WeaponDisplay:13–47`|仅物理客户端。武器 display 在临时数据可用时绑定模型与动画，本体常规重载尾部在 77–78 行清空两张 POJO 表。不能在首帧依赖 `getModel/getAnimation`。独立道具在重载时通过传入的 ResourceManager 与本体 Gson 读取被引用的资源，见 09|需要适配。已有武器 display 可直接查询|
|SBM 与 Poly Mesh|`R/client/resource/vehicle/RVP_VehicleModelFactory.createWeaponModel/createVehicleModel:31–87`、同包 `RVP_VehicleBedrockModel.renderToBuffer:61–95,122–133`|无特殊骨的 `createWeaponModel` 按 POJO 与后端共享烘焙结果，有特殊骨走独立烘焙。额外保骨走带参数的 `createVehicleModel`。共享模型与各实例动态姿态需分离，特定缓冲的优化不覆盖全部 GUI|需要适配物品渲染、变换与缓存失效|
|实体渲染|`R/client/RVP_ClientEntityRenderers.register:46–74`、`R/client/RVP_ClientBootstrap.onClientSetup:58–112`、`V/item/VehicleSpawnItem.initializeClient:46–62`|RVP 自己注册类型化 renderer。新部署物单独注册，手持和掉落走物品扩展，详见 09。不要再次注册 RVP 弹体或用本体通用弹体 renderer 替换|需要新建道具渲染入口|
|按键与 HUD|`R/client/RVP_Keys.onRegisterKeys:88–111`、`R/client/gui/RVP_OverlayRegistry.onRegisterHud:25–36,95–101`、同包 `RVP_VehicleActionHudOverlay.render/keyHint:93–101,279–290`|`keyHint(KeyMapping)` 可在客户端格式化当前绑定。载具操作栏要求乘车、读取 LocalVehiclePlayer，独立道具按手中物品和界面状态注册自己的提示|需要适配|
|共用标记显示|`R/client/render/RVP_TargetingPodMarkerRenderer.renderOverlay:39–52,87–103`、`R/client/screen/RVP_TacticalMapScreen:2079`|既有 HUD 从当前世界的标记快照取数，入口未要求坐车，隐藏 GUI 会跳过，地图也消费标记。不能承诺旧 FMUR 的图标、范围或逐人可见性相同|直接复用已有显示链，专属反馈另画|
|音效|`R/config/RVP_DisplayFireSound.parse/bind/soundAt:22–47`、`R/weapon/sound/RVP_VehicleSoundService.onVehicleFirePost:37–84`|远距分支读取武器 display 的 `fire_sound` 与 `sounds.fire/fire_far`，依赖真实 VehicleFireEvent、站及其坐标。无载具生成不保证触发该事件。非武器交互声走道具 display|需要适配。武器声音权威保留在原 display|
|粒子与特效|`R/client/RVP_ClientBootstrap.onRegisterParticleProviders:128–136`、`R/weapon/visual/RVP_VisualEffects.registerResolver/publishDetonation:35–68`、`R/client/visual/RVP_ClientVisualEffectDispatcher.register/accept/clear:39–64,140`|现有发布器由 RVP 安装一次，客户端工厂拒绝同类型重复注册，接收时核维度。原生效果交还 RVP。普通信标亮灯用本地显示状态，不伪造上游事件|需要适配|

## 5　从源码落实到二进制

对已有文件用 `javap -public` 静态核查签名，另用 `-private -c` 比较加载器和 `-private -constants` 核对协议。没有执行这些 JAR，也没有编译工程。

|现有产物|SHA-256|核查结果|
|---|---|---|
|`ywzj_rvp/libs/ywzj_vehicle-1.20.1-0.6.3-all.jar`|`46ECEEE0D7BF43F203ECEC7A1EDA881121DCE6513198CC43BA7E2BE1D5BDF134`|含 `YwzjVehicleAPI`、`IVehicleWeaponManager.getIndex`、`VehicleWeaponIndex.data/create`、`getVehiclePacks`、`ClientAssetsManager.getModel/getAnimation` 和降落伞入口。扫描逻辑可见根 meta、目录、ZIP 和 ModList|
|`ywzj_rvp/build/libs/ywzj_rvp-1.20.1-0.1.3_0.6.3-all.jar`|`2C06EC29887622FE02F59FCF74B31DAA8B8E15B826FD2571732A898FCD8ACEB0`|存在 `spawn(Context)` 对应签名、`spawned()`、`RVP_IffApi`、两种标记、烟雾工厂和 `RVP_VehicleBedrockModel.renderToBuffer`，协议常量 70|

**同一版本号下存在 API 差异。** `V/resource/VehiclePackLoader:255–265` 有 `getIssues()`、`getPacksDirectory()`、`getVehiclePacks()`。上述本体 JAR 的公开方法中三者仅最后一个存在，`scanVehiclePacks()` 字节码也与工作区的错误汇总路径不同。附属模组以共同可用的入口设计，不能直接链接前两项或依赖源码中专服报错行为。JAR 签名抽查不能证明全部二进制兼容，下一阶段须以实际选定产物编译、启动独服并分别验证重载。
