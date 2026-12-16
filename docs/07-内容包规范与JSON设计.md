# 07　内容包规范与 JSON 设计

[总览](README.md) · [实例与组件](06-道具数据模型与组件系统.md) · [渲染](09-SBM模型渲染适配方案.md) · [重载测试](11-测试与验收方案.md)

**首期内容仅 C4 和反坦克地雷。** 以下 v1 草案包含两份首期结构样例和后续自管设备测试夹具。只有 `vehicle_pack.meta.json` 沿用上游包入口。所有 JSON 都是 Markdown 内的设计示例，没有写入包。双向编解码见 [15](15-YWZJ数据驱动与双向序列化.md)。不解析 FMUR TXT、历史别名或枪械配置。

[直接查看首期两份定义](#首期的两份定义) · [结构校验](#json-schema)

## 目录及归属

```text
limitless_vehicle/
  rvp_tactical/
    vehicle_pack.meta.json
    data/rvp_tactical/tactical/manifest.json
    data/rvp_tactical/equipment/c4.json
    data/rvp_tactical/equipment/at_mine.json
    assets/rvp_tactical/display/equipment/c4.json
    assets/rvp_tactical/display/equipment/at_mine.json
    assets/rvp_tactical/lang/zh_cn.json
    assets/rvp_tactical/lang/en_us.json
  rvp_tactical_extra/
    vehicle_pack.meta.json
    data/rvp_tactical_extra/tactical/manifest.json
```

上游从游戏根 `limitless_vehicle` 下的一级目录或小写 `.zip` 根读取元数据，见 [04](04-YWZJ与RVP现有能力复用矩阵.md)。示例是将来独立项目的包布局。禁止向既有 `rvp` 包混写。若 P0 不使用动画或自定义声音，对应文件可省略。通用 Item 的模型外壳属于新模组资源，部署和展示资源属于作者包。当前建议只用原版声音验收。

**主包元数据示意**，参考 `ywzj_rvp/limitless_vehicle/rvp/vehicle_pack.meta.json:1–10` 与 `rvp_sponsor-1.0.1/vehicle_pack.meta.json`。`dependencies` 只填模组 ID，不能用它断定某个数据子包已安装。作者与许可需要发行时按真实来源确定。

```json
{
  "namespace": "rvp_tactical",
  "title": "RVP Tactical Equipment",
  "description": "战术道具基础包",
  "version": "0.1.0",
  "authors": [],
  "dependencies": {
    "ywzj_vehicle": "[0.6.3,)",
    "ywzj_rvp": "[0.1.3_0.6.3,)"
  }
}
```

**主包清单** 位于 `data/rvp_tactical/tactical/manifest.json`。按路径确定 namespace，`revision` 为作者维护的正整数，独立于网络协议与服务器重载代次。

```json
{"schema_version":1,"revision":1,"requires":{}}
```

**子包清单** 使用不同 namespace 的同名路径。下例要求至少第 1 版主包。主包和子包平级放置，不依赖磁盘遍历顺序。同名定义不覆盖，要用新的完整 ID，例如 `rvp_tactical_extra:blue_beacon`。可引用已声明依赖的主包模型。无效示例包括自依赖、循环、未声明依赖的引用和只有子包。

```json
{"schema_version":1,"revision":1,"requires":{"rvp_tactical":1}}
```

## 自管设备的离线测试夹具

以下夹具只验证未来可扩展的数据结构，均不进入首期目录。首期两份 RVP 引用结构见下方“首期的两份定义”。

**服务端定义** `data/rvp_tactical/equipment/beacon.json` → `rvp_tactical:beacon`。右键方块顶面放置，保持 1200 游戏刻，亮 5 刻、灭 15 刻，所有者可提前回收。过期直接消失。灯光仅为可见骨显示，不修改世界亮度，不发送团队位置。

```json
{
  "schema_version": 1,
  "kind": "placeable",
  "cooldown_ticks": 10,
  "lifetime_ticks": 1200,
  "components": [
    {"id":"light","type":"pulse","period_ticks":20,"on_ticks":5},
    {"id":"pickup","type":"recover","access":"owner"}
  ]
}
```

**同 ID 客户端 display**。`model` 与 `animations` 为相对 Bedrock 根目录、不含最终 `.json` 的资源 ID。贴图保留路径和扩展名。`illum_` 骨的显示与重置见 [09](09-SBM模型渲染适配方案.md)。示例资源名尚无实体文件，完成配置校验不代表资源存在。

```json
{
  "schema_version": 1,
  "type": "rvp_tactical:equipment",
  "bedrock_backend": "rvp",
  "model": "rvp_tactical:equipment/beacon",
  "texture": "rvp_tactical:textures/equipment/beacon.png",
  "animations": "rvp_tactical:equipment/beacon.animation",
  "transforms": {
    "gui": {"scale":[0.8,0.8,0.8],"rotation":[20,35,0]},
    "first_person_right_hand": {"translation":[0.1,-0.1,0]},
    "ground": {"scale":[0.5,0.5,0.5]},
    "deployed": {"translation":[0,0,0]}
  },
  "sounds": {
    "deploy":"minecraft:block.stone.place",
    "recover":"minecraft:entity.item.pickup"
  }
}
```

**语言键**。按 `equipment.<namespace>.<path>` 生成，子目录的斜杠映射为点，校验最终键不可重名。下列两行分别示意 `zh_cn.json` 与 `en_us.json`，缺失时先回退到英文，再显示完整 ID。名称只参与显示，不能作为身份。RVP 原生游戏武器仍使用其已有命名和声音来源。

```json
{"equipment.rvp_tactical.beacon":"测试信标"}
```

```json
{"equipment.rvp_tactical.beacon":"Test Beacon"}
```

### 扩展性夹具

**无害投掷样例** `equipment/signal_marker.json`。入世后处于飞行态，首次有效落位切换为短期闪灯。无回收、无队伍信息、无武器行为。定义和显示分别使用同一 ID，display 可引用与 beacon 相同的几何。

```json
{
  "schema_version":1,
  "kind":"throwable",
  "throw":{"speed_blocks_per_tick":1,"inherit_motion":false},
  "cooldown_ticks":10,
  "lifetime_ticks":200,
  "components":[{"id":"signal","type":"pulse","period_ticks":20,"on_ticks":5}]
}
```

**拟接入 BFMC 的放置样例** `equipment/respawn_beacon.json`。只在具备 [14](14-公开API与BFMC重生信标.md) 的提供方及可信局内上下文时允许使用。采用局内本人及有效同小队共享、余额三次、部署者死亡保留的建议值。与普通信标分 ID。结构有效并不代表 BFMC 已支持它。集成定义建议随可选子包提供，移到子包时 ID 随 namespace 改变。

```json
{
  "schema_version":1,
  "kind":"placeable",
  "cooldown_ticks":20,
  "lifetime_ticks":6000,
  "components":[
    {"id":"light","type":"pulse","period_ticks":40,"on_ticks":8},
    {"id":"rally","type":"respawn_point","audience":"owner_or_squad","uses":3,"survive_owner_death":true}
  ]
}
```

## 首期的两份定义

**投掷式 C4** 对应 `equipment/c4.json`。**放置式反坦克地雷** 对应 `equipment/at_mine.json`。两者均从文件路径取定义 ID。`example` 是虚构的占位命名空间，数值只用于测试结构。没有绑定任何现有武器，也不宣称上游具备相应能力。正式加载必须把外键及其使用条件逐项验证，原样使用这两个占位引用应报缺失。

```json
{
  "schema_version":1,
  "kind":"throwable",
  "cooldown_ticks":10,
  "throw":{"speed_blocks_per_tick":1,"inherit_motion":false},
  "rvp_weapon":"example:payload_a"
}
```

```json
{
  "schema_version":1,
  "kind":"placeable",
  "cooldown_ticks":10,
  "rvp_weapon":"example:payload_b"
}
```

- `rvp_weapon` 是必填的完整上游武器资源 ID，无默认值。仅含引用，禁止在道具定义复制 `projectile_data`、实体类型、寿命、效果或上游状态。任一 RVP 引用定义和自管组件互斥。两件道具手持显示各走同 ID display，交接后由 RVP 原生渲染。
- `throw` 在投掷式定义必填，放置式禁止。`speed_blocks_per_tick` 为正的有限数，单位格/游戏刻，`inherit_motion` 为是否纳入玩家运动的布尔值，两者均不隐式补值。草案输入预算为大于 0 且不超过 16 格/游戏刻。服务端构造初态后仅交接一次，具体限制见 [08](08-RVP接口适配方案.md)。放置入口使用服务端所选合法方块面，不允许客户端填位置。
- `kind` 表示交互入口，`rvp_weapon` 的存在表示由 RVP 承接，互相独立。首期内容发布清单仅收录这两份定义，通用解析器不根据 ID 写分支。后续自管扩展与正式内容可用性分别校验。

## JSON Schema

一份 Draft 2020-12 文档复用三组定义。根 `oneOf` 便于离线检验。正式加载须按目录指定 `#/$defs/manifest`、`#/$defs/equipment`、`#/$defs/display`，防止内容有效却放错位置。`vehicle_pack.meta.json` 和语言表由各自的加载器处理，不属于该 Schema。

```json
{
  "$schema":"https://json-schema.org/draft/2020-12/schema",
  "oneOf":[{"$ref":"#/$defs/manifest"},{"$ref":"#/$defs/equipment"},{"$ref":"#/$defs/display"}],
  "$defs":{
    "id":{"type":"string","maxLength":160,"pattern":"^[a-z0-9_.-]+:[a-z0-9_.-]+(/[a-z0-9_.-]+)*$"},
    "revision":{"type":"integer","minimum":1,"maximum":2147483647},
    "part":{"type":"string","pattern":"^[a-z][a-z0-9_]{0,31}$"},
    "manifest":{
      "type":"object",
      "additionalProperties":false,
      "required":["schema_version","revision","requires"],
      "properties":{
        "schema_version":{"const":1},
        "revision":{"$ref":"#/$defs/revision"},
        "requires":{
          "type":"object",
          "maxProperties":32,
          "propertyNames":{"pattern":"^[a-z0-9_.-]{1,64}$"},
          "additionalProperties":{"$ref":"#/$defs/revision"}
        }
      }
    },
    "pulse":{
      "type":"object",
      "additionalProperties":false,
      "required":["type","id","period_ticks","on_ticks"],
      "properties":{
        "type":{"const":"pulse"},
        "id":{"$ref":"#/$defs/part"},
        "period_ticks":{"type":"integer","minimum":2,"maximum":1200},
        "on_ticks":{"type":"integer","minimum":1,"maximum":1199}
      }
    },
    "recover":{
      "type":"object",
      "additionalProperties":false,
      "required":["type","id","access"],
      "properties":{"type":{"const":"recover"},"id":{"$ref":"#/$defs/part"},"access":{"const":"owner"}}
    },
    "respawn":{
      "type":"object",
      "additionalProperties":false,
      "required":["type","id","audience","uses","survive_owner_death"],
      "properties":{
        "type":{"const":"respawn_point"},
        "id":{"$ref":"#/$defs/part"},
        "audience":{"enum":["owner","owner_or_squad"]},
        "uses":{"type":"integer","minimum":1,"maximum":64},
        "survive_owner_death":{"type":"boolean"}
      }
    },
    "vector":{"type":"array","minItems":3,"maxItems":3,"items":{"type":"number","minimum":-360,"maximum":360}},
    "transform":{
      "type":"object",
      "additionalProperties":false,
      "properties":{
        "translation":{"$ref":"#/$defs/vector"},
        "rotation":{"$ref":"#/$defs/vector"},
        "scale":{"type":"array","minItems":3,"maxItems":3,"items":{"type":"number","exclusiveMinimum":0,"maximum":32}}
      }
    },
    "display":{
      "type":"object",
      "additionalProperties":false,
      "required":["schema_version","type","bedrock_backend","model","texture"],
      "properties":{
        "schema_version":{"const":1},
        "type":{"const":"rvp_tactical:equipment"},
        "bedrock_backend":{"const":"rvp"},
        "model":{"$ref":"#/$defs/id"},
        "texture":{"allOf":[{"$ref":"#/$defs/id"},{"pattern":"^[a-z0-9_.-]+:textures/.+[.]png$"}]},
        "animations":{"$ref":"#/$defs/id"},
        "transforms":{
          "type":"object",
          "propertyNames":{
            "enum":["none","gui","fixed","ground","head","first_person_left_hand","first_person_right_hand","third_person_left_hand","third_person_right_hand","deployed"]
          },
          "additionalProperties":{"$ref":"#/$defs/transform"}
        },
        "sounds":{
          "type":"object",
          "additionalProperties":false,
          "properties":{"deploy":{"$ref":"#/$defs/id"},"recover":{"$ref":"#/$defs/id"}}
        }
      }
    },
    "throwSpec":{
      "type":"object",
      "additionalProperties":false,
      "required":["speed_blocks_per_tick","inherit_motion"],
      "properties":{
        "speed_blocks_per_tick":{"type":"number","exclusiveMinimum":0,"maximum":16},
        "inherit_motion":{"type":"boolean"}
      }
    },
    "managed":{
      "type":"object",
      "additionalProperties":false,
      "required":["schema_version","kind","cooldown_ticks","lifetime_ticks","components"],
      "properties":{
        "schema_version":{"const":1},
        "kind":{"enum":["placeable","throwable"]},
        "cooldown_ticks":{"type":"integer","minimum":0,"maximum":12000},
        "lifetime_ticks":{"type":"integer","minimum":1,"maximum":72000},
        "components":{
          "type":"array",
          "minItems":1,
          "maxItems":2,
          "uniqueItems":true,
          "items":{"oneOf":[{"$ref":"#/$defs/pulse"},{"$ref":"#/$defs/recover"},{"$ref":"#/$defs/respawn"}]},
          "contains":{"$ref":"#/$defs/pulse"},
          "minContains":1,
          "maxContains":1
        },
        "throw":{"$ref":"#/$defs/throwSpec"}
      },
      "if":{"properties":{"kind":{"const":"throwable"}}},
      "then":{"properties":{"components":{"items":{"$ref":"#/$defs/pulse"}}},"required":["throw"]},
      "else":{"not":{"required":["throw"]}}
    },
    "native":{
      "type":"object",
      "additionalProperties":false,
      "required":["schema_version","kind","cooldown_ticks","rvp_weapon"],
      "properties":{
        "schema_version":{"const":1},
        "kind":{"enum":["placeable","throwable"]},
        "cooldown_ticks":{"type":"integer","minimum":0,"maximum":12000},
        "throw":{"$ref":"#/$defs/throwSpec"},
        "rvp_weapon":{"$ref":"#/$defs/id"}
      },
      "if":{"properties":{"kind":{"const":"throwable"}}},
      "then":{"required":["throw"]},
      "else":{"not":{"required":["throw"]}}
    },
    "equipment":{"oneOf":[{"$ref":"#/$defs/native"},{"$ref":"#/$defs/managed"}]}
  }
}
```

### 字段语义和 Schema 之外的校验

- 必填字段没有隐式默认，`schema_version` 只接受整数 1。`revision` 和 `requires` 的数量均无单位。路径小写、完整命名空间，拒绝空段、单独的 `.` 或 `..`、反斜杠和大小写归一化冲突。DTO 不接受未知字段、重复键、null、非有限数字和字符串布尔量。显示、行为和清单使用各自的校验器。
- `cooldown_ticks` 为玩家同定义使用间隔，0 不加冷却。自管设备的 `lifetime_ticks` 从服务端成功入世界开始计时，投掷到落位不重置寿命，0 非法。刻数按游戏时间，标称 20 Tick/s，不保证真实秒数。`period_ticks` 与 `on_ticks` 在 `pulse` 才生效，要求 `on_ticks < period_ticks`。组件 id 唯一。省略 `recover` 就不能回收，访问策略只支持所有者。
- `kind` 必须明确选一项。以下组件规则仅适用于自管设备夹具。自管投掷样例只含 pulse，放置样例可另选 recover 或 respawn_point，两者互斥。重生组件的 `uses` 为成功部署次数，`audience` 只选本人或本人及有效同小队，`survive_owner_death` 为布尔值，三项均必填。服务端可收紧、不能放宽 BFMC 策略。后续新增组件须同步加入注册表、当前 Schema 和双向测试。
- `transforms` 可省，缺省为每个上下文单位变换。translation 用方块，rotation 为 XYZ 度，均默认全零，scale 无单位、默认全一。缺 animations 为静态，缺 sounds 或具体事件为无声。资源引用禁止越过未声明的包，原版 namespace 例外。客户端验证模型、纹理、动画、声音可解析性和骨骼约定。自定义声音须随包提供 `sounds.json` 与音频，首版先验证原版事件。
- 示例数值上限是首轮设计预算，可根据测试调整。正式解析还需每文件、包数量和合计解码大小预算，拒绝越界并显示包来源、资源 ID、JSON Pointer 和错误原因。错误例 `/components/0/on_ticks` 等于周期，结构合法但业务拒绝。

## 加载、发布和重载

```mermaid
flowchart LR
  M["本体挂载资源"] --> A["读取清单与来源栈"]
  A --> B["解析单文件及 Schema"]
  B --> C["依赖图、外键和组合校验"]
  C --> D{"候选完整且上游就绪"}
  D -->|否| E["报告错误，保留上份有效目录"]
  D -->|是| F["主线程发布不可变目录"]
  F --> G["递增代次，通知在线玩家"]
```

1. 启动时只用 `DeferredRegister` 注册通用物品及独立陈列入口。仅后续自管设备需要附属实体类型。不要按文件注册 Item，也不调用会写默认包的扫描方法。`AllTabs.java:43–83` 可能给纯道具包建空载具页，验收需观察页签与图标。若有影响，先评估把 P0 数据放在附属模组内置资源中，外部包仍独立测试。
2. 通过 Forge `AddReloadListenerEvent` 收集服务端数据，客户端 `RegisterClientReloadListenersEvent` 收集显示。基于 `ResourceManager` 的资源栈核对来源。`VehiclePackLoader.java:124–164` 有委托资源集合，同一物理文件可能有多次暴露。按来源路径与条目去重后再拒绝同 ID 不同物理来源。不能只看最高优先级。若委托隐藏来源，使用已发现 `VehiclePack.path()` 只读清点相应目录或 ZIP 条目并与挂载结果对账，不解压、不再次挂载。
3. 只处理声明了道具 manifest 的命名空间和相关路径。对孤立道具、缺少必需主包、重复 namespace、外键不可用或循环依赖给出错误。上游扫描已过滤的物理包可能对本模组不可见，不能承诺自动发现被跳过的所有包。独立发布检查需在待发包集合上先跑一次。
4. 参考 `RVP_FireSupportProfileManager:53–101` 分离准备和发布。解析只构造候选。首次等服务器启动和上游索引有效，后续在资源重载成功且索引就绪的主线程边界再换代。按请求序号丢弃迟到的准备结果，防止旧结果覆盖新目录。初次没有有效主包时关闭使用并明示诊断。后续失败保留上份定义，但引用上游对象仍按当前索引重新验证，失效就拒绝调用。
5. 配置变化仅作用于新操作。活动设备保留同摘要定义，定义被删或改变时按 [10](10-多人同步与性能设计.md) 注销或隔离。客户端按本地资源代次重烘焙，不能以旧几何套新贴图。重启验证增删物理包，`/reload` 验服务端、F3+T 验客户端。上游局部重载命令不保证触发附属监听器。
