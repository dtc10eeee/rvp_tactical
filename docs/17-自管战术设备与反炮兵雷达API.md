# 自管战术设备与反炮兵雷达 API（代码基底）

内容包 0.1.16 起新增自管设备体系：`kind: "device"`（放置型，本模组实体承载，不生成 RVP 弹药实体）与
`kind: "consumable"`（直接使用型消耗品）。模型暂未交付，先以占位模型/图标跑通代码基底。

## 数据定义（`data/rvp_gadget/equipment/*.json`）

- 通用字段：`schema_version`、`kind`、`cooldown_ticks`、`lifetime_ticks`（放置设备必填）、`components`。
- `sentry_gun.json`：`sentry_gun` 组件（当前为命中即伤基底：`range` 24、`fire_interval_ticks` 10、`damage` 6、
  `min_range` 2、`target_living/vehicles/require_line_of_sight`）+ `recover`。
- `motion_sensor.json`：`motion_sensor` 组件（`range` 16、`scan_interval_ticks` 10、`min_speed` 0.08 格/刻、
  `hostile_only` true、`alert_cooldown_ticks` 20）。
- `placed_aps.json`：`placed_aps` 组件（`detect_radius` 7、`intercept_radius` 4.5、`cooldown_ticks` 20、
  `ammo_max` 4、`reload_ticks` 120、`approach_angle_deg` 75）+ `recover`。
- `medkit_placed.json`：`medical` 组件（`heal_amount` 8、`uses` 3、`reuse_cooldown_ticks` 40）。
- `medkit_direct.json`：`kind: "consumable"`，仅 `medical` 组件（`heal_amount` 6，无 `lifetime_ticks`）。
- `counter_battery_radar.json`：`counter_battery_radar` 组件（`range` 128、`min_altitude` 5、`min_caliber` 25、
  `mark_duration_ticks` 100、`cooldown_ticks` 140）+ `recover`。

## 行为实现

- **放置流**：`EquipmentService.useItem` 对 `device` 走服务端方块射线（6 格），生成 `PlacedDeviceEntity`
  （实体注册 ID `rvp_gadget:placed_device`）；`useOnVehicle` 对 `device` 直接拒绝（不能放载具上）。
  `consumable` 立即对自身生效并消耗物品（创造不消耗）。
- **哨戒机枪**：每 4 刻扫描范围内非敌对目标（RVP IFF 关系，`RVP_IffApi.relation`），可射击生物/载具，
  视线用方块裁剪；按 `fire_interval_ticks` 命中造成 `damage`，带命中粒子与音效。当前未走 RVP 武器弹体，
  后续可在此处替换为 RVP 机枪弹；放置者离线时按记录队伍名回退判定。
- **运动传感器**：每 `scan_interval_ticks` 扫描范围内移动实体（位移 ≥ `min_speed`），`hostile_only` 时过滤同阵营；
  触发后向放置者同阵营在线玩家发送动作栏方位/数量/距离提示与提示音，冷却 `alert_cooldown_ticks`。
- **运动传感器/医疗包交互**：右键放置型医疗包实体（`Entity.interact`）治疗自身，消耗次数（默认 3 次），
  次数耗尽设备消失；冷却 `reuse_cooldown_ticks`，满血不消耗。
- **放置型 APS**：沿用 RVP `RVP_ApsRuntimeManager` 的来袭判定语义（弹体飞行方向与「弹体→设备」夹角 ≤
  `approach_angle_deg`、`detect_radius` 探测、`intercept_radius` 拦截），复用 RVP
  `RVP_ApsRuntimeManager.isSupportedProjectileCaliber` 与 `RVP_BaseBullet.rvp$detonateByAps()` 中和弹药，
  并复刻火焰连线粒子；拦截消耗 1 发备弹、进入冷却并逐刻补弹；忽略放置者同阵营发射的弹药。
  RVP 原生 APS 运行时强绑定 `AbstractVehicle` 骨骼与 `BoneApsConfig`，因此放置型 APS 采用同语义独立实现。
- **反炮兵雷达站**：`CounterBatteryRadarService` 监听 `VehicleFireEvent.Post`（服务端），对每座在范围内且冷却就绪
  （7 秒 / 140 刻）的雷达检查开火载具：与放置者非同阵营、离地 ≥ 5 格、武器为 RVP `rocket`/`missile` 或
  `machinegun` 且口径 ≥ 25 mm；满足后在开火位置生成固定危险标记（不跟随载具，持续 5 秒 / 100 刻），
  通过 `S2CCounterBatteryMarkers`（网络协议 3）下发给放置者同阵营在线玩家。客户端 `CounterBatteryMapOverlay`
  在 RVP 战术地图打开时绘制红色危险三角与剩余秒数；标记状态由 `CounterBatteryClientState` 每刻倒计时。

## 对外 API：`org.ywzj.rvp.tactical.api.CounterBatteryRadarApi`

- `clientMarkers()` / `clientMarkers(ResourceLocation)`：客户端当前维度可见危险标记
  （`DangerMarker(id, dimension, x, y, z, remainingTicks, totalTicks, color)`），供 BFMC 地图、其他地图模组直接读取绘制。
- `serverMarkers(ServerLevel)`：服务端全部有效标记（含过期刻数）。
- `relation(Entity, Entity)` / `sameFaction(Entity, Entity)` / `factionLampColor(...)`：
  与 RVP 权威 IFF 同源的阵营判定及地图“阵营判定灯”颜色（友军绿 `0xFF5CFF8C`、敌军红 `0xFFFF4040`、未知黄 `0xFFFFC24A`）。
- `serverEmitters(ServerLevel)` / `clientEmitters(ResourceLocation)`：反炮兵雷达站作为 ARM 可锁定辐射源的数据视图
  （`RadarEmitter(deviceId, ownerId, dimension, position, range, armLockable=true)`）。

## 已知边界 / 待办（按推荐先行记录）

1. **反辐射导弹（ARM）锁定**：RVP 现行 `AntiRadiationSeekerHelper.collectPulseDescriptors` 只遍历
   `AbstractVehicle` 的 `RadarUnit` 与 APS 伪脉冲（`RVP_ApsRadiationHelper`），没有外部非载具辐射源注册入口。
   按要求未修改 RVP 侧代码；本模组已提供 `CounterBatteryRadarApi.serverEmitters/clientEmitters` 及雷达站实体位置、
   存活状态、阵营归属。要让 ARM 实际锁定/跟踪雷达站，需要 RVP 侧在 ARM 扫描中接入该辐射源列表（或在 RVP 侧
   提供辐射源 Provider API），本模组可直接对接。
2. **模型/动画**：所有新设备暂无专属模型，显示定义暂统一复用 `models/bedrock/equipment/at_mine.json`
   与 `textures/equipment/at_mine.png`（保留各自独立 2D 图标与显示变换）；`PlacedDeviceEntity` 已注册
   `PlacedDeviceRenderer`，按显示定义 `deployed` 变换（缺省回退 `ground`，即地雷的 2.0 缩放）绘制，
   缺少模型时只跳过绘制不再崩溃；部署态专属外观、动画与设备可破坏血量待模型交付后接入。
3. **哨戒机枪弹体**：当前为命中即伤 + 粒子音效基底；RVP 武器弹体接入（参考 25 mm 级机枪）与炮塔转向动画待后续迭代。
4. **医疗包/运动传感器细节数值**（治疗量、次数、扫描范围/冷却等）为推荐默认值，均可直接在 equipment JSON 调整。
