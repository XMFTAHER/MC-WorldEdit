# AlmaEdit 架构说明（M1 – M8 完整版）

## 总体分层与运行边界

AlmaEdit 基于 Minecraft Java 1.21.1 与 NeoForge 21.1.269 构建，同时支持单人集成服务端（Integrated Server）、开放局域网（LAN）与专用服务器（Dedicated Server）：

1. **纯 Java 领域层（无 Minecraft 依赖，可高速 JUnit 回归）**：
   - `com.alma.almaedit.selection`：`Selection`（含 `expand`/`expandVert`/`contract`/`shift`/`bounds`）、`SelectionBounds`、`SelectionDirection`、`SelectionSession`。
   - `com.alma.almaedit.edit`：`RegionEditor`、`BlockAccess<S>`、`BlockChange<S>`、`EditHistory<S>`（动态上限）、`EditClipboard<S>`、`ClipboardEntry<S>`（含 `rotate`/`flip`）、`PasteOptions`、`BlockIdParser`。
   - `com.alma.almaedit.pattern`：`BlockPattern<S>`、`WeightedPattern<S>`、`BlockMask<S>`、`PatternSyntax`。
   - `com.alma.almaedit.geometry`：`RegionShape`、`CuboidShape`、`SphereShape`、`CylinderShape`、`PyramidShape`、`PolygonPrismShape`、`BresenhamLine`、`HeightMapSmoother`、`RegionShapes`。
   - `com.alma.almaedit.schematic`：`SchematicNameValidator`。
   - `com.alma.almaedit.async`：`EditJob<S>`、`TickedEditQueue<S>`。
   - `com.alma.almaedit.network`：`ClientEditState`（纯数据客户端缓存）。

2. **服务端平台适配层**：
   - `ServerLevelBlockAccess`：实现 `BlockAccess<BlockSnapshot>`，严格检查线程、建筑高度、世界边界与已加载区块（绝不触发未加载区块加载），并在 `allow_block_entities=true` 时安全序列化/清空/恢复 `BlockEntity` NBT（覆盖前先 `Clearable.tryClear` + `removeBlockEntity`，杜绝容器刷物品漏洞）。
   - `BlockPatternResolver`：绑定 `BuiltInRegistries.BLOCK`、`StateDefinition` 与 `TagKey<Block>`。
   - `SchematicCodec` & `SchematicStorage`：版本化压缩 NBT 蓝图（v2 支持可选 `block_entities`），严格白名单校验与路径逃逸防护。
   - `AlmaEditPermissions` & `AlmaEditAudit`：接入 NeoForge `PermissionAPI` 节点（`almaedit.edit.use`，默认 OP Level 2）与结构化操作审计日志。
   - `SelectionEvents` & `SelectionCommands`：统一命令注册（集成服 + 专服）、选区木斧与远程射线笔刷交互、同步/分帧异步任务分发（`<= max_edit_volume` 单 tick 执行，`<= max_async_volume` 分帧入队）。

3. **双向网络同步层（`com.alma.almaedit.network`）**：
   - 使用 NeoForge `RegisterPayloadHandlersEvent` 注册协议版本 `1`：
     - S2C：`SyncSelectionPayload`、`SyncClipboardPreviewPayload`、`SyncOverlayStatePayload`（仅状态变化时推送，零每帧发包，零跨线程直接读取集成服内存）。
     - C2S：`KeyActionPayload`（快捷撤销、重做、显隐与滚轮缩放/平移，全部经服务端权限校验）。

4. **客户端呈现与交互层（严格隔离在 `Dist.CLIENT`）**：
   - `com.alma.almaedit.client.SelectionRenderer`：长方体与非长方体（球、圆柱、多边形）线框、角点半透明面片、翠绿色粘贴预览与 `//selvis depth on|off` 透视切换。
   - `com.alma.almaedit.client.SelectionHudOverlay`：左下角紧凑状态 HUD（选区模式/尺寸、撤销/重做步数、剪贴板目标范围）。
   - `com.alma.almaedit.client.AlmaEditKeyMappings` & `SelectionInput`：快捷键绑定（`Ctrl+Z`/`Ctrl+Y`/`Alt+V`）、木斧防连发去抖与 `Shift`/`Alt` + 滚轮微调。
