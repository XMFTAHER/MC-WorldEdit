# AlmaEdit 第三期与第四期扩展规划（M1 – M8）

基线版本：`a11e65a`（Minecraft Java 1.21.1 · NeoForge 21.1.269 · Java 21 · 76/76 JUnit 通过）

本规划覆盖六大扩展方向（选区增强、剪贴板与蓝图、方块状态与数据深度、高级建造与几何、可视化与交互体验、大工程性能与联机架构），按依赖关系拆分为 **8 个可独立开发、独立审查、独立实机验收的里程碑（M1 – M8）**。

---

## 总体演进与依赖关系

```mermaid
flowchart LR
    M1["M1: 选区增强与配置开放"]
    M2["M2: 剪贴板变换与粘贴选项"]
    M3["M3: Schematic 蓝图持久化"]
    M4["M4: 方块状态、随机图案与蒙版"]
    M5["M5: 高级建造、几何与笔刷"]
    M6["M6: 方块实体 NBT 安全支持"]
    M7["M7: 可视化与交互体验升级"]
    M8["M8: 分帧大工程、网络同步与联机"]

    M1 --> M2 --> M3
    M1 --> M4 --> M5
    M2 --> M6
    M4 --> M6
    M1 --> M7
    M5 --> M7
    M6 --> M8
    M7 --> M8
```

---

## 第三期：建筑效率与数据深化（M1 – M5）

### M1 · 选区增强与配置开放
- **对应方向**：1. 选区增强 + 4. 配置项开放
- **功能范围**：
  - 坐标与清空：`//pos1 <x> <y> <z>`、`//pos2 <x> <y> <z>`（支持相对坐标 `~`）、`//desel`（清空当前维度选区）。
  - 选区变换：`//expand <格数> [方向|vert]`、`//contract <格数> [方向]`、`//shift <格数> [方向]`；省略方向时按玩家视线朝向（含上下仰俯角）自动推断。
  - 只读统计：`//count <方块>`、`//distr`（按占比降序输出选区内方块统计，不改世界、不入历史）。
  - 配置开放：在 `AlmaEditConfig`（`almaedit-common.toml`）开放 `max_edit_volume`（默认 `4096`，范围 `1..65536`）、`max_history_depth`（默认 `10`，范围 `1..100`）、`default_overlay_visible`（默认 `true`）。
- **核心模块与变更**：
  - `Selection.java`：新增 `expand`、`contract`、`shift`、`bounds` 纯 Java 不可变变换（全程 `long` 防溢出）。
  - `AlmaEditConfig.java`、`RegionEditor.java`、`EditHistory.java`：接入可配置体积上限与历史栈深。
  - `SelectionCommands.java`：注册新命令与参数补全。
- **验收门槛**：
  - 单测覆盖正向/负向/上下/斜向视线、边界溢出、`vert` 贯穿世界高度、配置上下限校验。
  - 实机验证 `//pos1 ~ ~ ~`、`//expand 3 up`、`//shift 4`、`//desel` 后线框实时跟随或消失。
- **计划分支**：`feature/selection-ops-config`

---

### M2 · 剪贴板变换与粘贴选项
- **对应方向**：2. 剪贴板与建筑复用（变换与选项）
- **功能范围**：
  - 旋转与翻转：`//rotate <90|180|270|-90>`（绕 Y 轴顺时针旋转，同时旋转相对站位偏移与 `BlockState.rotate(Rotation)`）、`//flip [方向]`（按朝向或指定轴镜像翻转几何、偏移与 `BlockState.mirror(Mirror)`）。
  - 剪切与粘贴标志：`//cut`（原子复制 + 填空气，入一次撤销记录）、`//paste -a`（跳过剪贴板中的空气，不覆盖目标已有方块）、`//paste -o`（粘贴回复制时的原始绝对坐标，忽略当前站位）。
  - 预览联动：旋转/翻转后，客户端翠绿色粘贴落点预览框实时同步新尺寸与新偏移。
- **核心模块与变更**：
  - `ClipboardEntry.java`：新增 `copyOrigin` 字段，新增纯 Java `rotated(...)`、`flipped(...)` 几何坐标变换接口（通过函数式 `UnaryOperator<S>` 委托平台层转换 `BlockState` 朝向）。
  - `RegionEditor.java`：新增 `cut(...)` 及带选项的 `paste(..., PasteOptions)`。
  - `SelectionCommands.java`：注册 `//rotate`、`//flip`、`//cut` 与 `//paste` 标志参数。
- **验收门槛**：
  - 单测覆盖 4 次 `90°` 旋转回到原状、2 次同轴 `flip` 回到原状、`-a` 保留目标非空气方块、`-o` 精准回贴原位、`//cut` 单步撤销还原原建筑。
  - 实机验证带楼梯/原木朝向的结构旋转 90° 后粘贴，预览框与落地建筑方向、坐标均一致。
- **计划分支**：`feature/clipboard-transforms`

---

### M3 · Schematic 蓝图持久化
- **对应方向**：2. 剪贴板与建筑复用（持久化）
- **功能范围**：
  - 蓝图命令：`//schem save <名称>`、`//schem load <名称>`、`//schem list`、`//schem delete <名称>`。
  - 存储格式：保存在 `<gameDir>/almaedit/schematics/<名称>.nbt`（采用 Minecraft 原生 `CompoundTag` 压缩 NBT：版本号、尺寸、相对偏移、调色板 `BlockState` 列表与压缩索引数组），支持跨存档与重启后加载。
  - 安全约束：文件名严格白名单 `[a-z0-9_-]{1,64}`，杜绝 `..` 路径穿越；加载时校验体积上限、拒绝未知方块或方块实体，解析失败不破坏当前剪贴板。
- **核心模块与变更**：
  - 新建 `com.alma.almaedit.schematic` 包：`SchematicNameValidator`（纯 Java）、`SchematicCodec`、`SchematicStorage`。
  - `SelectionCommands.java`：注册 `//schem` 子命令与本地蓝图名称动态补全。
- **验收门槛**：
  - 单测覆盖文件名穿越攻击拦截、空/损坏文件处理、往返序列化无损校验。
  - 实机在一个存档保存蓝图，退出重建另一个全新存档加载并粘贴成功。
- **计划分支**：`feature/schematics`

---

### M4 · 方块状态属性、随机图案与标签蒙版
- **对应方向**：4. 方块状态与数据深度（语法与匹配能力）
- **功能范围**：
  - 状态属性解析：支持 `oak_stairs[facing=north,half=top]`、`oak_log[axis=x]`，沿用严格语法检查并拒绝方块实体。
  - 随机权重图案（Pattern）：`//set 70%stone,20%cobblestone,10%andesite`、`//replace air 50%stone,50%bricks`；支持纯方块、权重列表和确定性种子测试。
  - 蒙版匹配（Mask）：`//replace` 支持标签（`#minecraft:planks`）、按方块类型忽略属性匹配（`oak_log` 匹配所有朝向，显式 `[axis=x]` 才精确匹配属性）、反向蒙版（`!air`）与逗号多条件蒙版（`dirt,grass_block`）。
- **核心模块与变更**：
  - 新建 `com.alma.almaedit.pattern` 包：`BlockPattern<S>`、`WeightedPattern<S>`、`BlockMask<S>`、`PatternParser`（纯 Java 语法解析 + 平台层 `StateParser` 绑定 `StateDefinition` 与 `TagKey<Block>`）。
  - `RegionEditor.java`：将 `fill` / `replace` 签名泛化为接收 `BlockPattern<S>` 与 `BlockMask<S>`（保留原有单状态重载向后兼容）。
- **验收门槛**：
  - 单测覆盖权重归一化、非法百分比/重复键/无效属性值拦截、多条件与取反蒙版、确定性 `Random` 分布。
  - 实机验证 `//set 50%stone,50%cobblestone`、`//set oak_stairs[facing=east,half=top]`、`//replace #minecraft:planks oak_planks` 及撤销恢复。
- **计划分支**：`feature/patterns-and-masks`

---

### M5 · 高级区域编辑、几何建造与笔刷
- **对应方向**：1. 非长方体选区 + 3. 高级区域编辑、几何体与地形笔刷
- **功能范围**：
  - 建筑高频命令（全部接入 `BlockPattern` 与撤销栈）：
    - `//walls <图案>`（四周外墙）、`//outline <图案>`（六面空心外壳）、`//faces <图案>`（同义别名）。
    - `//stack <次数> [方向]`（沿方向连续平铺选区）、`//move <格数> [方向]`（整块平移并清空原位）。
  - 几何体生成：
    - `//sphere <图案> <半径>` / `//hsphere`（实心/空心球）
    - `//cyl <图案> <半径> [高度]` / `//hcyl`（实心/空心圆柱）
    - `//pyramid <图案> <高度>` / `//hpyramid`（金字塔）
    - `//line <图案>`（连接点 1 与点 2 的 3D Bresenham 直线）
  - 地形工具与远程笔刷：
    - `//overlay <图案>`（在选区地表上方铺一层）、`//smooth [迭代次数]`（高度图平滑）。
    - `//brush sphere|cyl|smooth <参数>`（绑定到当前主手工具，右键射线命中处远程施法）、`//brush none` 解绑。
  - 非长方体选区：`//sel cuboid | sphere | cyl | poly`（抽象 `RegionShape` 接口，统一供 `//set`、`//replace`、`//copy` 使用）。
- **核心模块与变更**：
  - 新建 `com.alma.almaedit.geometry` 包：`RegionShape`、`CuboidShape`、`SphereShape`、`CylinderShape`、`BresenhamLine`、`HeightMapSmoother`（全部纯 Java 坐标集生成）。
  - `BrushSession` 与 `SelectionEvents` 右键射线拦截。
- **验收门槛**：
  - 纯 Java 单测覆盖所有几何体体积、空心壳层厚度、对称性、4096 格体积上限保护与 `//stack`/`//move` 重叠区正确性。
  - 实机验证生成空心球、外墙、走廊堆叠、射线笔刷涂刷及连续 `//undo` / `//redo`。
- **计划分支**：`feature/geometry-and-brushes`

---

## 第四期：数据完整性、体验升级与大工程/联机架构（M6 – M8）

### M6 · 方块实体 NBT 安全支持
- **对应方向**：4. 方块状态与数据深度（NBT 完整保真）
- **功能范围**：
  - 为 `BlockChange` 与 `ClipboardBlock` 引入可选方块实体快照 `BlockSnapshot(BlockState state, @Nullable CompoundTag blockEntityNbt)`。
  - 配置项 `allow_block_entities`（默认 `false` 保持向后安全，开启后允许复制/粘贴/替换/撤销含箱子、熔炉、告示牌、展示容器等方块实体）。
  - 写入与撤销时自动清除旧 `BlockEntity` 避免掉落物喷溅，再通过 `BlockEntity.loadWithComponents(...)` 安全恢复完整 NBT；冲突检测同时比对 `BlockState` 与 NBT 摘要。
  - 兼容 M3 Schematic 格式升级（v2 携带 `block_entities` 列表）。
- **核心模块与变更**：
  - `BlockSnapshot`、`ServerLevelBlockAccess`、`ClipboardEntry`、`SchematicCodec`。
- **验收门槛**：
  - 单测验证 NBT 快照相等性、冲突拦截与回滚。
  - 实机在箱子内放附魔物品与告示牌写字，执行 `//copy` -> `//paste` -> `//undo` -> `//redo`，确认箱内物品与文字零丢失且无刷物品（dupe）漏洞。
- **计划分支**：`feature/block-entity-nbt`

---

### M7 · 客户端可视化与交互体验升级
- **对应方向**：5. 可视化与交互体验
- **功能范围**：
  - 渲染增强：
    - `//selvis depth on|off`（深度测试切换，关闭后线框可隔墙透视，室内/地下施工清晰可见）。
    - 角点微透明面片高亮与非长方体选区（球/圆柱/多边形）线框渲染。
  - HUD / ActionBar 实时状态栏：手持选区木斧或持有剪贴板时，在屏幕底部精简显示当前选区尺寸、撤销/重做剩余步数与粘贴目标范围（可由配置开关关闭）。
  - 快捷键绑定（NeoForge `RegisterKeyMappingsEvent`）：支持自定义绑定快捷 `Undo`、`Redo`、切换 `//selvis`，以及按住修饰键滚轮扩展/移动选区。
- **核心模块与变更**：
  - `SelectionOverlay.java` 拆分为 `com.alma.almaedit.client` 子包：`SelectionRenderer`、`SelectionHudOverlay`、`AlmaEditKeyMappings`。
- **验收门槛**：
  - 实机截屏核对透视开关开启/关闭在墙后渲染差异、HUD 文案防遮挡以及快捷键触发 `//undo` / `//redo`。
- **计划分支**：`feature/client-ux-hud`

---

### M8 · 分帧大工程队列、网络同步与联机/专服支持
- **对应方向**：6. 大工程性能与架构
- **功能范围**：
  - **分帧异步批量写入（Ticked Queue）**：
    - 突破单 tick 4096 格硬限制，配置开放 `max_async_volume`（如 `262,144` 格）与 `blocks_per_tick`（默认 `2,048` 格/tick）。
    - 维护单玩家单任务队列：预检后在 `ServerTickEvent.Post` 按预算分片写入，实时通过 ActionBar 回报进度百分比；新增 `//cancel` 立即中止并逆序回滚已写格；任务结束统一提交为一条 `EditHistoryEntry`。
  - **正式客户端-服务端网络同步（Custom Payload）**：
    - 使用 NeoForge `RegisterPayloadHandlersEvent` 注册 S2C 同步包：`SyncSelectionPayload`、`SyncClipboardPreviewPayload`、`SyncOverlayStatePayload`。
    - 仅在状态变化时推包（不每帧发包），彻底移除 `SelectionOverlay` 对本地 `IntegratedServer` 内存的直接访问。
  - **局域网与专用服务器（Dedicated Server）兼容**：
    - 解除 `!server.isPublished()` 与 `Commands.CommandSelection.INTEGRATED` 限制；全量命令在集成服与专服均可注册。
    - 权限改用 NeoForge `PermissionAPI` 节点（默认 OP Level 2，兼容权限插件），并增加结构化操作审计日志（玩家、维度、命令、范围、修改格数）。
    - 严格验证 `Dist.DEDICATED_SERVER` 启动零客户端类加载崩溃。
- **核心模块与变更**：
  - 新建 `com.alma.almaedit.network` 包（Payloads + 编解码 + 处理器）。
  - 新建 `com.alma.almaedit.async` 包（`TickedEditQueue`、`EditJob`）。
  - `SelectionEvents`、`SelectionCommands`、`SelectionOverlay` 切换至网络同步与权限节点。
- **验收门槛**：
  - 单元测试覆盖分片调度、中途 `//cancel` 全量回滚、超预算拦截与并发玩家任务隔离。
  - 实机验证 50,000 格分帧填充帧率平稳、可中途取消；启动 `runServer` 验证专服加载无客户端类依赖异常；本地客户端连接专服实测选区线框同步、复制粘贴与多步撤销。
- **计划分支**：`feature/async-network-multiplayer`

---

## 跨版本通用工程规范（沿用已有标准）

1. **分支与集成**：每个里程碑从 `develop` 切出独立 `feature/*` 分支 -> TDD 单元测试 -> 独立代码审查 -> 独立存档实机验证（含截屏/服务端断言）-> 合并 `develop` -> `test/integration` 执行正式 `clean build` + `runClient`（M8 增加 `runServer`）-> 归档 `docs/*_REPORT.md` -> 快进合入 `main` 并推送。
2. **领域与平台隔离**：几何计算、语法解析、图案权重、历史栈、队列调度等纯逻辑必须保持纯 Java（无 Minecraft 依赖），便于 JUnit 高速回归。
3. **默认安全**：任何新特性默认不破坏方块实体、不触发未加载区块加载、失败零残留。
