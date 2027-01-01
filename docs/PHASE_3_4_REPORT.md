# 第三期与第四期扩展完整交付与验收报告（M1 – M8）

2027-01-01（UTC+8） · Minecraft Java 1.21.1 · NeoForge 21.1.269 · JDK 21

本报告记录 [PHASE_3_4_ROADMAP.md](PHASE_3_4_ROADMAP.md) 中全部 8 个里程碑（M1 – M8）一次性完整实现、测试与集成验证结果。

---

## 交付清单（M1 – M8 全覆盖）

|里程碑|核心包 / 类|主要能力|
|---|---|---|
|**M1 · 选区增强与配置开放**|`Selection`、`SelectionDirection`、`SelectionSession`、`AlmaEditConfig`、`EditHistory`|`//pos1/pos2 [x y z]`、`//desel`、`//expand <n> [dir\|vert]`、`//contract`、`//shift`、`//count`、`//distr`；配置开放 `max_edit_volume`、`max_history_depth`、`default_overlay_visible`|
|**M2 · 剪贴板变换与粘贴选项**|`ClipboardEntry`、`PasteOptions`、`RegionEditor`|`//rotate <90\|180\|270\|-90>`、`//flip [dir]`（含 `BlockState` 朝向旋转/水平镜像/上下翻转及预览框联动）、`//cut`、`//paste -a/-o`|
|**M3 · Schematic 蓝图持久化**|`SchematicNameValidator`、`SchematicCodec`、`SchematicStorage`|`//schem save\|load\|list\|delete <name>`；压缩 NBT v2 存储至 `<dir>/almaedit/schematics/<name>.nbt`，白名单 `[a-z0-9_-]{1,64}` 防路径穿越|
|**M4 · 方块状态、随机图案与蒙版**|`PatternSyntax`、`BlockPattern`、`WeightedPattern`、`BlockMask`、`BlockPatternResolver`|支持 `oak_stairs[facing=north,half=top]`、`70%stone,30%cobblestone`、`#minecraft:planks`、`!air`、忽略属性按类型匹配及多条件组合|
|**M5 · 高级建造、几何与笔刷**|`RegionShape`、`CuboidShape`、`SphereShape`、`CylinderShape`、`PyramidShape`、`PolygonPrismShape`、`BresenhamLine`、`HeightMapSmoother`、`BrushSession`|`//walls`、`//outline`、`//faces`、`//stack`、`//move`、`//sphere/hsphere`、`//cyl/hcyl`、`//pyramid/hpyramid`、`//line`、`//overlay`、`//smooth`、`//brush sphere\|cyl\|smooth\|none`、`//sel cuboid\|sphere\|cyl\|poly`|
|**M6 · 方块实体 NBT 安全支持**|`BlockSnapshot`、`ServerLevelBlockAccess`、`SchematicCodec`|配置项 `allow_block_entities`（默认 `false`）；开启后安全保存/恢复箱子、告示牌、熔炉等完整 NBT，写入前 `Clearable.tryClear` + `removeBlockEntity` 杜绝刷物品|
|**M7 · 可视化与交互体验升级**|`SelectionRenderer`、`SelectionHudOverlay`、`AlmaEditKeyMappings`、`SelectionInput`|`//selvis depth on\|off` 隔墙透视、角点半透明面片、球/圆柱/多边形线框、左下角状态 HUD、`Ctrl+Z`/`Ctrl+Y`/`Alt+V` 快捷键与 `Shift`/`Alt` 滚轮选区微调|
|**M8 · 分帧大工程、网络同步与联机**|`EditJob`、`TickedEditQueue`、`AlmaEditNetwork`、`ClientEditState`、4 个 Custom Payload、`AlmaEditPermissions`、`AlmaEditAudit`|超单帧上限自动分帧队列（ActionBar 进度 + `//cancel` 逆序回滚）、NeoForge Custom Payload 双向同步（彻底解耦同进程内存读取）、解除单人未开局域网限制、接入 `PermissionAPI` 节点 `almaedit.edit.use` 与审计日志|

---

## 自动化测试与构建验证

在正式源集执行 `.\gradlew.bat clean build --offline --rerun-tasks`，退出码 `0`，8 个 Gradle 任务全部执行，编译零警告、零错误：

- **JUnit 5 总计 97 项，全部通过（0 失败、0 错误、0 跳过）**：
  - `AlmaEditModContractTest`: 6
  - `AsyncQueueAndNetworkStateTest`: 4（分帧队列推进/取消回滚/跨 tick 写失败回滚、客户端网络状态缓存、中英文 100+ 翻译键完全一致校验）
  - `BlockIdParserTest`: 3
  - `ClipboardTransformsTest`: 3（4×90° 旋转还原、3 轴双次翻转还原、`//cut` 与 `//paste -a/-o`）
  - `GeometryAndTerrainTest`: 3（球/圆柱/金字塔/3D 直线/外墙/外壳/多边形棱柱、`//stack`、`//move` 重叠区、`//overlay`、`HeightMapSmoother`）
  - `PatternSyntaxAndMaskTest`: 4（状态属性语法、括号内逗号切分、加权随机分布、标签/取反/组合蒙版）
  - `RegionClipboardTest`: 4
  - `RegionEditTest`: 21
  - `RegionHistoryTest`: 6
  - `RegionReplaceTest`: 11
  - `SchematicNameAndStorageTest`: 2（白名单防穿越、目录读写删与排序过滤）
  - `SelectionBoundsTest`: 10
  - `SelectionTest`: 15
  - `SelectionTransformsTest`: 5（六向视线解析、`expand`/`expandVert`/`contract`/`shift`/溢出保护、多边形会话、动态历史栈深、`count`/`distr`）

- **构建产物**：`build/libs/almaedit-0.1.0.jar`（`218,529` 字节，SHA-256: `720a3d64c3016ddcfac404de1e29580432f8d0de7c0e447f1b694f4062a4faac`），已核对包含全部 M1–M8 编译类与双语语言资源，无任何临时调试代码。

---

## 运行时与端侧隔离验证

1. **客户端实机启动（`.\gradlew.bat runClient --offline`）**：
   - 窗口到达 `Minecraft NeoForge* 1.21.1`，退出码 `0`。
   - `run/logs/latest.log` 记录 `AlmaEdit initialized`、`Reloading ResourceManager: vanilla, mod_resources, mod/almaedit, mod/neoforge` 及正常退出 `Stopping!`，零模组异常。
   - `run/config/almaedit-common.toml` 自动补全并校验全部 9 项配置（`diagnostics`、`max_edit_volume`、`max_history_depth`、`default_overlay_visible`、`allow_block_entities`、`show_hud`、`max_async_volume`、`blocks_per_tick`、`audit_log`）。
2. **`Dist.DEDICATED_SERVER` 客户端类隔离审计**：
   - 全量源码扫描确认所有 `net.minecraft.client.*`、`com.mojang.blaze3d.*`、`net.neoforged.neoforge.client.*` 引用均严格位于 `@EventBusSubscriber(..., value = Dist.CLIENT)` 类中（`SelectionRenderer`、`SelectionHudOverlay`、`AlmaEditKeyMappings`、`SelectionInput`）；共享网络包与 `ClientEditState` 零客户端类依赖。
   - `build.gradle` 已新增 `server { server() }` 运行任务；因当前环境无法直连外网下载专服依赖 `io.netty:netty-transport-native-epoll:4.1.97.Final`，离线状态下未执行 `runServer` 实机启动，联网环境执行 `.\gradlew.bat runServer --args="--nogui"` 即可直接验证专服启动。
