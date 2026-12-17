# FIM-92 毒刺 · rvp_gadget

## 坐标和挂点

Bedrock geometry 1.12.0，poly_mesh，16 模型单位为 1 格。轴向 +Z 指向筒口，+Y 朝上。以下尺寸按 X × Y × Z 排列，取合盖静止姿态。原点为右手握把中心。手持模型包含筒内弹，独立弹体以尾端轴心为原点，飞行沿 +Z。

| 模型 | 模型单位 | 格 | 三角面等效数 |
| --- | --- | --- | ---: |
| fim92 | 4.7097 × 5.9578 × 24.1300 | 0.2944 × 0.3724 × 1.5081 | 7340 |
| fim92_missile | 1.5709 × 1.5709 × 20.1051 | 0.0982 × 0.0982 × 1.2566 | 272 |

源比例为每 MQO 单位 0.13055256 模型单位。新版原件带前后封口，已重建可动盖和内衬。毒刺弹体按新版筒径简化建模，弹翼只在飞行模型显示。

| 骨骼 | Bedrock JSON pivot | 用途 |
| --- | --- | --- |
| root | [0, 0, 0] | 整体放置 |
| weapon | [0, 0, 0] | 持握和后坐，父骨为 root |
| scope | [-1.57316, 2.87216, 0.41516] | 侧瞄具中心 |
| hand_r | [-0.0, 0.0, 0.0] | 右手挂点，持握翻筒 |
| hand_l | [-0.07833, 0.26111, 3.39437] | 左手挂点，取下和装回前盖 |
| missile | [0.00587, 2.27814, -3.8624] | 可隐藏的筒内弹 |
| muzzle | [0.00587, 2.27814, 8.13734] | 筒口轴心，出弹定位 |
| cover_front | [0.00587, 2.82907, 8.13734] | 前盖铰点 |
| cover_back | [0.00587, 3.07973, -15.86214] | 后盖铰点 |

除根骨骼外，各部件都挂在 weapon。hand_r、hand_l 和 muzzle 为空骨骼。挂接玩家手臂时取当前骨骼变换和枢轴，避免重复加父骨偏移。pivots.json 是转换器的预览坐标，X 与上表相反。

## 动画接入

Bedrock animation 1.8.0，第一与第三人称共用 animation.fim92.<clip>。时间从每段起点算起，帧数按 60 fps 从零折算，以秒为准。events.json 仅是开发对照表，由模组按时间触发。跨帧判断用上次时间小于事件时间且当前时间大于等于事件时间。

| clip | 时长（秒） | 播放 | 事件 |
| --- | ---: | --- | --- |
| idle | 2 | 循环 | — |
| equip | 0.4 | 单次 | equip_end 0.4 s（24.00 帧） |
| aim_in | 0.42 | 单次，末帧保持 | scope_ready 0.3528 s（21.17 帧） |
| aim_out | 0.33 | 单次 | — |
| fire | 0.76 | 单次 | launch 0.05 s（3.00 帧） |
| reload | 3.08 | 单次 | open 0.8624 s（51.74 帧）、insert 1.5092 s（90.55 帧）、seated 2.0328 s（121.97 帧）、close 2.4948 s（149.69 帧）、complete 3.08 s（184.80 帧） |
| holster | 0.34 | 单次 | holster_end 0.34 s（20.40 帧） |

- equip、aim_out、reload 结束接 idle 起点。holster 结束移出视野并停止绘制。
- aim_in 在 84% 切入 2D 镜片。Bedrock 的 loop 写作 hold_on_last_frame，SBM 2.6.0 的布尔循环字段按单次解析。请在 AnimationRunner 保留末帧，采样时间上限为 0.42 秒。aim_out 由同一姿势开始。
- 预览坐标下第一人称参考平移为 [-3.84, -4.16, 6.72] 模型单位，aim_in 末帧使 scope 对准 [0, 0, 4.25]。实际相机矩阵、FOV 和手臂绑定需要在客户端确认。
- fire 以 idle 起点为基准，后坐结束回到同一握姿。瞄准发射时可将 weapon 后坐增量叠在瞄准姿势上。launch 同步出弹、播放发射声和隐藏 missile。动作本身将该骨缩小至 0.0001，切换动作后仍需由弹药状态保持隐藏，直至 reload 的 insert 恢复。seated 为完全推入，complete 结束换弹。
- reload 起点播放同名整轨。音效为自主合成的 48 kHz 单声道 Ogg Vorbis。fire_1p、fire_3p、fire_far 按视角和距离选择。locking 与 locked 可按状态循环。

## 贴图与检查

装备 256 × 256，物品 64 × 64 透明底。两张镜片均为 1024 × 1024，中心 (512, 512)，圆形开窗半径 449，琥珀色日间分划。热成像使用浅色分划，仅覆盖画面，场景热成像由模组渲染。按屏幕高度等比绘制并水平居中，宽屏两侧填充 #04070a，倍率只影响场景。

源目录为 E:/载具包（临时）/[Client]BFMC-Client Release S2 测试端V3/.minecraft/mods/mcheli/assets/mcheli 。输入文件和校验值见 sources.json。参考 SBW 的 animations/igla_9k38.animation.json 和同名 geo 文件的分件关系、换弹节奏，参考 JavelinItemModel.java、IglaItemModel.java、ClientEventHandler.kt 的举镜和回弹风格。收放、托手跟进和后坐余摆参考 TACZ 的 animations/rpg7.animation.json。右手上翻筒身再下摆，左手取下前盖并在装入后带回，最后压盖复位。未复制参考工程的关键帧、模型、贴图、音效或图标。图标来自本次模型渲染。

preview.png 为脚本按动画关键帧采样的侧视图，橙点对应右手，蓝点对应左手。reload.gif 为换弹预览。图集前 224 行是发射器，后 32 行是筒内附件，不可直接覆盖原版整图。已使用 SBM 2.6.0 和 RVP 同样的骨骼保留选项进行离线烘焙及 BedrockAnimation.createAnimation 检查。未做游戏内联调。共享转换和校验脚本在 ../fim92，贴图与预览脚本在 ../javelin。重建顺序为 mesh.py、anim.py、audio.py、art.cjs、render.cjs、blockbench.py、check.py、report.py，工作目录为 ywzj_rvp_tactical。
