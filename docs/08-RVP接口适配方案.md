# 08　RVP 接口适配方案

[返回总览](README.md) · [复用矩阵与 JAR 差异](04-YWZJ与RVP现有能力复用矩阵.md) · [多人同步](10-多人同步与性能设计.md)

**首期的默认方案是直接交接给 RVP。** C4 和反坦克地雷各自引用一个上游武器定义。道具模组负责如何投放，RVP 负责投放的游戏实体。能复用的入口见下文，缺失能力需单独确认。所有信标、定位器和其他玩法只用于验证扩展边界。

文内 `V/`、`R/`、`P/` 是 [04 的源码与包路径](04-YWZJ与RVP现有能力复用矩阵.md)。`F/` 指 `FMUR/src/main/java/com/flansmod/`，`G/` 指客户端 `Flan/BFMC Gun Pack/`。本页只评估 Minecraft 模组之间的 Java 兼容性。除明确标成既有的类型外，新增方法名均为设计，未生成工程、Mixin 或配置。

## 1　判断一道请求能走到哪一步

|场景|上游实际提供|附属模组负责|不可承诺|
|---|---|---|---|
|仅显示、治疗或所有者操作|可读本体资源，服务端查询 RVP 身份关系|发起意图、道具寿命、权限、效果、接收者、消耗与回收|任意道具 UUID 自动获 RVP 阵营或 BFMC 授权|
|需要 RVP 原生短时标记|`RVP_MarkedTargetManager` 和 RVP HUD、地图|先核对可见范围、时效、接收资格和上限|逐台设备单独撤销、静态坐标快照与原生实体标记等价|
|需要已有 RVP 游戏实体|本体索引、`RVP_ProjectileSpawner.spawn(RVP_ProjectileSpawnContext)` 和类型化实体|在服务端验证引用、发起人、实例与资源占用，检查结果|无车上下文自动包含整套武器站资格、输入、音效或冷却|
|需要完整载具玩法|真实载具模板、站、乘员、控制与专有配置|部署、权限与回收，交接已创建的真实载具|空站可用、单纯创建弹体就能实现整套玩法|
|需要支援任务|`RVP_FireSupportMissionManager.submit` 及其请求验证器|可复用原装终端。若改用独立定位器，先确认新的来源和凭据|第三方设备可以自称 RVP 终端或吊舱|

### 现有入口与拟新增调用方

`RVPEquipmentAdapter` 是拟新增的服务端类。首期两件道具都需要这个适配层。该类只隔离具体调用与返回值，不持有静态世界、玩家、上游可变数据或自己的武器注册表。

```mermaid
flowchart TD
    U["客户端道具意图"] --> S["拟新增 · 服务端校验手别、实例、对局、权限与版本"]
    S -->|本地道具行为| D["拟新增 · 道具状态与部署实体"]
    S -->|已有 RVP 行为| A["拟新增 · RVPEquipmentAdapter"]
    A -->|需要共享| I["已有 · RVP_IffApi"]
    I -->|权限及语义一致| M["已有 · RVP_MarkedTargetManager"]
    M --> H["已有 · RVP 快照和标记 HUD"]
    A -->|游戏实体| W["已有 · YwzjVehicleAPI 和 VehicleWeaponIndex"]
    W -->|允许无车调用| E["已有 · RVP_ProjectileSpawner.spawn(Context)"]
    W -->|必须依附站| V["已有 · 真实载具及 WeaponUnit"]
    E --> R["检查 spawned 和 status"]
    V --> R2["按原有站流程确认结果"]
    R --> C["拟新增 · 仅成功时提交道具占用"]
    R2 --> C
    D --> C
```

图中调用按服务端主线程顺序执行。标记方法返回 `void`，并不保证写入成功，不能用“函数返回了”作为发放奖励或收费依据。标记仅作为已成功部署后的附加效果。需要以实际写入成功结算的玩法暂不开放。

## 2　对接武器资源时的硬边界

### 2.1　定义和实例

1. **解析引用。** 拟新增 `RVPEquipmentAdapter.resolveWeapon` 接受完整 `ResourceLocation`，读取 `V/api/YwzjVehicleAPI.getVehicleWeaponManager:39–41`、`V/api/custom/IVehicleWeaponManager.getIndex:21` 和 `V/custom/weapon/VehicleWeaponIndex.data:17–24`。只有实际数据类型为 `R/weapon/data/RVP_WeaponData` 且 `getWeaponKind():177` 有效才允许再检查所需能力。上游 `R/all/RVP_WeaponTypes:29–32,77–101` 已负责公开类型注册和运行类型绑定。不要按 ID 路径猜类型、补旧键或调用包内反序列化器。
2. **延后交叉检查。** 监听器只生成道具候选，在服务端索引可用后校验并原子发布。记录资源 ID 与道具定义版本，使用前按当前索引再解析。若上游索引单独重载后引用消失或类型失配，即使道具上一版快照仍可见，也暂停对应动作、提示缺失并保留道具。已交给 RVP 的实体仍由 RVP 管理，不在附属端重复生成。
3. **限定接受范围。** `R/weapon/core/RVP_ProjectileEntityFactory.supports:22–39` 仅表明有对应实体类型，明确排除 `LASER`、`TARGETING_POD`。该检查没有评审武器站依赖。只有经专门验证可独立使用的行为类别才开放，配置不能自行声明已经通过验证。需要站状态或不清楚前提时拒绝，禁止维护武器 ID 白名单。

### 2.2　两个同名方法的差异

|入口|已核实的限制|使用决定|
|---|---|---|
|`R/weapon/core/RVP_ProjectileSpawner.spawn(data,…,vehicle,…):53–90`|多组重载最终读取 `vehicle.level()`|仅真实载具流程调用，传空会出错|
|`R/weapon/core/RVP_ProjectileSpawner.spawn(context):164–221`|`RVP_ProjectileSpawnContext:20–58` 允许省略来源载具与站，强制服务端世界、同世界 LivingEntity owner 和合法请求数据。既有实调见 `R/firesupport/delivery/RVP_VerticalProjectileDelivery.deliver:119–131`|拟由 `RVPEquipmentAdapter` 直接委托，限实体型且无需站语义的场景。普通道具不继承支援任务特权或区块策略|
|`V/custom/weapon/VehicleWeaponIndex.create:22–24` 和 `R/weapon/core/RVP_ProjectileWeapon.shoot:107–134,292–295`|武器对象依附 AbstractVehicle 与 WeaponUnit，`prepareShot` 直接访问根站。`V/vehicle/weapon/AbstractVehicleWeapon:83–97,128–130` 依赖同步对象及载具世界。`R/weapon/core/RVP_WeaponFireController.syncClientInput:64–90` 标记为客户端入口|保持真实控制和原有站流程。无法满足站条件时，不改走更底层入口规避校验|

`R/weapon/core/RVP_ProjectileSpawnResult:7–18` 把结果区分为 `SPAWNED`、`UNSUPPORTED_KIND`、`ENTITY_CREATION_FAILED`、`ADD_TO_WORLD_REJECTED`。最后一种可带非空的实体对象。仅 `spawned()` 为真时才完成附属道具本次消费。由 RVP 站、终端或其他上游对象已经管理的库存，不做二次扣除。附属请求须先登记玩家、实例和序号，再执行一次。重复意图返回首次结果，异常且不确定是否入世时冻结该笔请求并核对世界，禁止自动重放。退出、换维度或身份失效时取消尚未交接的动作，禁止缓存玩家对象、伪造 owner 或沿用旧对局授权。

### 2.3　首期交接契约

`R/weapon/data/RVP_WeaponData.java:48–68,226` 把 `fire_data` 和 `projectile_data` 等放在同一个武器定义里。当前引用键采用 `rvp_weapon`，按完整武器资源 ID 查索引，不假设另有独立 ammo 注册表。权威包内有 `rvp/data/rvp/weapons/uav_c4.json`，名称相近不足以证明它可作为手持道具，未将它绑定给 C4。示例占位 ID 均不能进入正式目录。

|拟议对象或操作|输入与输出|限制|
|---|---|---|
|`resolveWeapon` 与 `supportsDelivery`|定义 ID、上游资源 ID、入口 → 当前代次的只读能力结果|分别验证类型受支持、允许独立来源、能满足所需的原生生命周期。支持普通实体创建只通过第一项。|
|`ThrowIntent`|服务端按玩家当前状态和道具 `throw` 生成初始运动、姿态和起点。随同操作者、作用域、操作号交接。|只给投掷入口。不修改共享的 RVP_WeaponData，不接受客户端传来的任意向量或武器 ID。|
|`PlacementIntent`|服务端由合法选址得到落位及姿态，按同样的身份提交。|只给放置入口。需要 RVP 确认支持落位状态，不能用普通投掷路径代替。|
|`DeliveryReceipt`|成功关联上游实体 UUID，拒绝保留物品，未知冻结动作等待对账。|物品扣减和事件发布只执行一次。终态归 RVP，附属只撤销关联。|

**实证边界。** 载具重载在 `RVP_ProjectileSpawner:93–97` 内部重新计算初始运动。上下文重载在 `164–175` 将 `initialMotion` 交到 `RVP_BaseBullet.initFromWeapon`，`202–221` 负责后续处理和入世。`RVP_BaseBullet:925–945` 对部分类型仍调整初始运动或内部速度状态。道具参数只描述交接时的意图，入世后的运动与状态全部归 RVP。若目标类型不保留该意图，不在附属端每刻修正，不改写上游数据。`RVP_ProjectileEntityFactory:23–73` 未列出这两件道具的专属类型，不能据此断言已有定点留场或外部控制契约。

**建议先验证再决定是否扩展。** 在同版运行件上对同一测试引用换两份投掷配置，比较上游接收值、入世运动和原数据是否被污染。放置则单独验证服务端选址是否被原生实体接受、重载能否按 UUID 恢复、是否可获取明确终态。失败只关闭对应能力，绝不补造一个附属弹体。首次打包缺依赖的定义按 [07](07-内容包规范与JSON设计.md) 整批拒绝发布。

### 2.4　资源归属的实例

在 `P/rvp_fixed_weapons/` 中，`data/rvp_fixed_weapons/vehicles/9m133.json:2,37–42,71–75` 是带站与席位的本体模板。对应 `data/rvp_fixed_weapons/weapons/9m133_main.json:3–4,133` 记录 RVP 类型和双语名。`assets/rvp_fixed_weapons/display/weapon/9m133_main.json:2–8` 以 `ywzj_rvp:weapon` 和 `bedrock_backend=rvp` 指向主包的模型、贴图与音效。这是实际跨包引用的证据，不代表任何与之同名的旧游戏设施已验证可移植。

附属模组只保存资源引用。RVP 武器显示名沿用 `name/name_CN`，音轨仍归武器 display 的 `sounds.fire`、`sounds.fire_far` 和 `sounds.reload`。`R/config/RVP_DisplayFireSound.parse:22–37` 与 `R/weapon/sound/RVP_VehicleSoundService.onVehicleFirePost:58–77` 证明远距分发另有条件。无车链缺少站的事件时先核验实机，不在道具战斗数据另设声音字段。实体交给 `R/client/RVP_ClientEntityRenderers.register:46–63` 中已有的类型化 renderer。道具的物品模型和非武器提示音由自己的 display 管理。

## 3　用真实 FMUR 道具检验职责

|包实例与旧版依据|建议保留的玩家体验|附属模组与上游的分工|
|---|---|---|
|`G/grenades/MedicBag.txt:3,52–56` 的 `medicbagcn`、`AmmoPouch.txt:3,54–59` 的 `ammopouchcn`。`F/common/guns/EntityGrenade.onUpdate:170–212`|放置物周期提供帮助，满足条件才扣次数|新模组管理剩余次数、受益人和反馈，服务端按实际恢复或发放结果计数。关系查 RVP。旧包依赖 FMUR 的持有物类型，不直接映射为 RVP 补给。`R/supply/api/RVP_VehicleSupplyApi:9–24,86–99` 只查询载具 APS 资格|
|`G/grenades/T-UGS.txt:2,38–45` 的 `tugs` 和 `MTN-55 Motion Sensor.txt:2,29–37` 的 `mtn55`。`F/common/guns/EntityGrenade.onUpdate:292–303`|近身放置和抛出两种动作，世界声音与限时队伍提示分开|新模组只管理设备、寿命和可分享条件，RVP 核验身份并承载符合语义的标记。旧 MCHeli 信息格式和可见范围需单测，不向全服广播|
|`G/grenades/M18 Smoke.txt:3,14–16,48–50` 的 `m18smoke`。`F/common/guns/EntityGrenade:467,981–983`|保留短时可见的游戏云效果|已有 `R/countermeasure/RVP_SmokeEntity.createDetonationCloud:66–76`。若游戏行为交给 RVP 实体，优先使用 `R/entity/projectile/RVP_BaseBullet:5611–5621` 已有流程。单独装饰仅发视觉效果，避免改变玩法|
|`G/grenades/Artillery Locator.txt:2,37–49` 的 `artillerylocator`。`F/common/guns/EntityGrenade:292–303,434,581`|同一物品组合提示和支援请求|提示独立判定，完整任务仅由 RVP 执行。保留原终端流程时无须改上游。若设备必须独立成为任务来源，见第 5 节|
|`G/aaguns/SG-34 Sentry Gun.txt:3,17–21` 的 `sentrygun`。`F/common/guns/EntityAAGun.onUpdate/isSentry:215,257,626–628`|部署后世界中出现独立设施|优先验证已有固定载具模板是否能表达。新模组负责台数、归属与回收。控制、显示和武器操作由实际载具体系处理。仅有带席位的样本无法证明自动行为等价|
|`G/aaguns/MP-APS.txt:2,27` 的 `mpaps` 与 [01 的游戏交互记录](01-FMUR源码与内容包调研.md)|保留相关玩家可见的结果提示|RVP 自行结算原生游戏交互。`R/vehicle/RVP_ApsRuntimeManager:250–261` 与 `R/network/S2CApsHudSync:18–39` 的 HUD 消息面向车内玩家。不能据此认定 FMUR 的原玩家提示已存在，亦不能由实体消失反推出事件原因|
|`G/tools/TOOL_Parachute.txt:2,15` 的 `parachute`|装备后启用降落伞|优先提供原装 `ywzj_vehicle:parachute_pack`。`V/item/ParachutePackItem.canOpen:53–61` 比对具体物品和槽位，换注册名需重新验证|

### 标记何时能直接复用

- **已有调用。** `R/weapon/core/RVP_TargetingPodWeapon:69–70,156,183–184` 使用游戏时间计算绝对期限后委托 `R/targeting/RVP_MarkedTargetManager.markEntity/markBlock:90–108`。它按 ServerLevel 隔离，乘员可能折合为整车，过期前读取目标当前坐标。`R/network/RVP_TacticalRevealSyncService:123–150` 生成按观察者过滤的更新，`R/client/state/RVP_ClientTacticalRevealState.applySnapshot:38–67` 再核维度与身份范围，`R/client/render/RVP_TargetingPodMarkerRenderer.renderOverlay:39–52,87–103` 负责 HUD。
- **共享限制。** `R/iff/api/RVP_IffMatch:8–27` 是服务端主线程的单次视图，不能跨刻保存。`allowsContact` 的接口默认值为真，单独调用不能证明未跨房。要同时验证当前操作者、所属局、阵营与部署资格，未知时不共享。在 BFMC 受管环境未接通时，不回退到独立世界的队伍规则。
- **不适合直接写入的情况。** `R/targeting/RVP_MarkedTargetManager:96–107,125–184,195–218` 的键中没有设备 UUID。两个同域设备会更新同一目标，同域方块只留最新，`removeOwner` 还可能误伤同玩家其他来源。若要求只记录触发瞬间、单设备撤销或仅特定小队可见，就发附属模组自己的限时展示消息，不调用 RVP 的范围清理方法。两种展示只选一条，避免重复图标和越权扩散。

## 4　支援入口的独立约束

`R/firesupport/server/RVP_FireSupportMissionManager.submit:57–100` 实际执行每玩家 nonce 去重、请求校验和任务登记。`R/firesupport/data/RVP_FireSupportRequest.Source:27–31` 现有来源只有 `TERMINAL` 和 `POD`。前者由 `R/firesupport/server/RVP_FireSupportRequestValidator.validate:56–72` 核对版本、手中终端、profile 及实例，后者由同文件 42–55 行核对专用注册表与已保存选择。`R/firesupport/server/RVP_FireSupportTerminalIdentity:85–115` 的实例检查扫描随身物品和副手，且 `isTerminal` 检查特定注册项。

因此，直接使用原装终端和对应 UI 是现有可行路径。定位器独立请求必须单独评审，不得发送虚假来源、仿造 NBT 或调用下层投送类取代完整任务。若不批准上游扩展，定位器仅保留可独立成立的提示功能，并在包校验时拒绝宣称具备未接入的支援功能。

## 5　待确认的最小上游改动

以下均为**有条件的提案**，不属于本阶段交付的 API。没有列为必要项的能力沿用公开入口、组合与 Forge 事件。每项独立决定，首行与本期有关，其余留作未来评估。

|只有在以下需求成立时提出|最小改动和影响范围|不改上游时的处理|
|---|---|---|
|首期两类投放缺少可直接使用的 RVP 能力|由 RVP 公开服务端投放能力查询和类型化提交，返回明确结果与实体 UUID。只在现有接口不足时补原生生命周期查询或完成通知。若 RVP 缺具体实体行为，另列上游功能需求，不能仅靠增加 API 解决。|保持该能力不可用，输出缺失的定义和原因|
|独立定位器必须走原任务系统|在 RVP 支援服务端增加受控来源验证入口，校验来源凭据、实例和所属局并由原任务管理器统一提交。检查请求验证、取消、消耗、重连和审计中所有二选一来源分支。若消息语义改变同步升级双方协议|使用原终端，关闭独立来源|
|必须在 RVP 地图里逐设备撤回标记|仅扩展 RVP 标记管理器，提供带来源令牌的写入与撤回。不同来源独立计时，展示前再按共享域和目标合并。原 API 不改语义，继续用原有接收资格。若 UI 仍只需聚合结果，无需新包|附属端独立显示短时提示|
|必须给游戏原玩家显示确定结果|在 RVP 完成权威处理后提供只读结果事件，最少包含服务端世界、发生编号、原玩家与关联实体标识。不得改变处理结果，订阅者核验对局并对事件编号去重，单独反馈给获准玩家|沿用 RVP 现有 HUD，不猜测结果|

若独立道具还需要完整站状态，或想把仅支持载具的整套行为转给无车宿主，现阶段没有证据证明只加一个公共方法就足够。建议先用真实载具做兼容测试，仍有缺口再另案评估。以上提案都不需要修改 YWZJ 本体，不涉及反射、Accessor 或新 Mixin。

## 6　接口验收

1. 对真实依赖 JAR 做编译链接，覆盖索引缺失、类型不符、上游单独重载、非实体类型和跨维度 owner。拒绝时无消费、无重复生成。
2. 让测试替身返回 `ADD_TO_WORLD_REJECTED` 且附带非空对象。断言未提交库存，同序号重试只返回原结果。再在受控专服验证实际入世拒绝路径。
3. 同阵营两名玩家各放两台设备，重叠标记一个对象。检查所有者回收、过期顺序、观察者换边、跨维度、退出重连及同名队伍新局。确认独立快照没有被写入 RVP 全局 HUD。
4. 专服启动验证公共类型不触发客户端类加载。双端查看独立道具、真实载具、原生实体三条路径的 HUD 和音效，各反馈一次。按 [11 的验收清单](11-测试与验收方案.md) 记录结果。以上均为拟执行测试。
