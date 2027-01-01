# AlmaEdit

Minecraft Java 1.21.1（NeoForge 21.1.269）建筑与世界编辑模组。已全面覆盖单人世界、局域网与专用服务器（Dedicated Server），支持多种选区形状、透视/面片可视化、HUD 状态栏、快捷键与滚轮微调、剪贴板旋转/翻转/蓝图持久化、方块状态属性与随机权重图案、标签与反向蒙版、几何建造与远程地形笔刷、可选方块实体 NBT 安全支持、以及突破单帧上限的分帧大工程队列。

验收归档：[第三/四期完整扩展验收](docs/PHASE_3_4_REPORT.md) · [第三/四期路线图](docs/PHASE_3_4_ROADMAP.md) · [通用方块验收](docs/GENERAL_BLOCKS_REPORT.md) · [复制粘贴验收](docs/COPY_PASTE_REPORT.md) · [多步撤销重做验收](docs/MULTI_UNDO_REDO_REPORT.md) · [选区可视化验收](docs/SELECTION_VISUALIZATION_REPORT.md) · [精确替换验收](docs/REPLACE_REPORT.md) · [Selection 验收记录](docs/SELECTION_REPORT.md) · [第一期工程验收报告](PHASE_1_REPORT.md)

## 命令速查

默认需要 OP 权限等级 2（同时支持 NeoForge `PermissionAPI` 权限节点 `almaedit.edit.use`）。所有写入命令均记录结构化审计日志、支持 `//undo` 与 `//redo`，超过单帧体积上限时自动切入分帧异步队列并支持 `//cancel` 逆序回滚。

### 1. 选区与统计
- `//wand` 领取选区木斧（左击设点 1，右击设点 2；多边形模式下左击重置起点、右击追加顶点）。
- `//pos1 [x y z]`、`//pos2 [x y z]` 设点（支持相对坐标 `~`），`//desel` 清空当前维度选区，`//size` 查看选区尺寸。
- `//expand <格数> [方向]`、`//expand vert`、`//contract <格数> [方向]`、`//shift <格数> [方向]` 扩展/收缩/平移选区（省略方向按玩家视线自动推断）。
- `//sel cuboid|sphere|cyl|poly` 切换选区形状模式。
- `//count <蒙版>`、`//distr` 只读统计选区内方块数量与占比分布。

### 2. 图案填充与蒙版替换
- `//set <图案>` 支持方块状态属性与权重混合图案，如 `oak_stairs[facing=north,half=top]`、`70%stone,20%cobblestone,10%andesite`。
- `//replace <蒙版> <图案>` 支持方块类型匹配（忽略属性）、精确属性匹配（`oak_log[axis=x]`）、标签（`#minecraft:planks`）、反向排除（`!air`）与逗号组合（`#minecraft:planks,!oak_planks`）。

### 3. 剪贴板、变换与蓝图（Schematic）
- `//copy`、`//cut`、`//paste [-a] [-o]`（`-a` 忽略剪贴板空气，`-o` 原位粘贴回复制原坐标）。
- `//rotate <90|180|270|-90>` 绕 Y 轴顺时针旋转剪贴板几何、偏移与方块朝向；`//flip [方向]` 沿指定轴或视线方向镜像翻转（翠绿色粘贴预览框实时联动）。
- `//schem save|load|list|delete <名称>` 将剪贴板保存为压缩 NBT 蓝图（`<dir>/almaedit/schematics/<名称>.nbt`），跨存档与重启复用，文件名严格限制 `[a-z0-9_-]{1,64}`。

### 4. 高级建造、几何体与远程笔刷
- `//walls <图案>`（四周外墙）、`//outline <图案>` / `//faces <图案>`（六面空心外壳）、`//stack <次数> [方向]`、`//move <格数> [方向]`。
- `//sphere` / `//hsphere <图案> <半径>`、`//cyl` / `//hcyl <图案> <半径> [高度]`、`//pyramid` / `//hpyramid <图案> <高度>`、`//line <图案>`。
- `//overlay <图案>`（地表覆盖）、`//smooth [迭代次数]`（高度图平滑）。
- `//brush sphere <图案> <半径>`、`//brush cyl <图案> <半径> [高度]`、`//brush smooth <半径> [次数]`、`//brush none`（绑定到主手非木斧物品，右键最远 64 格射线施法）。

### 5. 可视化、快捷键、历史与分帧队列
- `//selvis [on|off]` 开关选区与粘贴预览线框；`//selvis depth [on|off]` 开关深度测试（关闭后可隔墙 X-Ray 透视）。
- 默认快捷键：`Ctrl+Z` 撤销、`Ctrl+Y` 重做、`Alt+V` 开关线框；手持选区木斧按住 `Shift` + 滚轮缩放选区、按住 `Alt` + 滚轮平移选区。
- `//undo`、`//redo` 多步撤销与重做（默认 10 步，可在配置中调至 1..100 步）；`//cancel` 立即中止进行中的分帧大工程任务并完整回滚。

## 通用配置（`almaedit-common.toml`）

|配置项|默认值|范围 / 说明|
|---|---|---|
|`max_edit_volume`|`4096`|`1..65536`，单 tick 同步写入上限|
|`max_history_depth`|`10`|`1..100`，每玩家每维度撤销/重做栈深|
|`default_overlay_visible`|`true`|选区线框默认可见性|
|`allow_block_entities`|`false`|是否允许复制、粘贴、替换、撤销及蓝图保存含箱子/告示牌/熔炉等方块实体 NBT|
|`show_hud`|`true`|是否显示左下角 AlmaEdit 状态 HUD|
|`max_async_volume`|`262144`|`4096..1048576`，分帧异步编辑上限|
|`blocks_per_tick`|`2048`|`64..32768`，每 tick 分片写入预算|
|`audit_log`|`true`|是否输出结构化服务端操作审计日志|

## 启动开发环境

安装 64 位 JDK 21，在包含 `gradlew.bat` 的目录执行：

```powershell
.\gradlew.bat clean build
.\gradlew.bat runClient
.\gradlew.bat runServer
```

构建产物位于 `build/libs/almaedit-*.jar`，JUnit 报告位于 `build/reports/tests/test/index.html`。

## 工程导航

|位置|用途|
|---|---|
|`src/main/java/com/alma/almaedit/selection/`|选区模型、方向、会话、事件与命令分发|
|`src/main/java/com/alma/almaedit/edit/`|区域编辑器、剪贴板、历史栈与方块实体 NBT 快照|
|`src/main/java/com/alma/almaedit/pattern/`|方块状态属性、随机权重图案与标签/反向蒙版|
|`src/main/java/com/alma/almaedit/geometry/`|球/圆柱/金字塔/多边形/直线/高度图平滑与笔刷|
|`src/main/java/com/alma/almaedit/schematic/`|蓝图文件名校验、v2 NBT 编解码与本地持久化|
|`src/main/java/com/alma/almaedit/async/`|分帧大工程任务队列与原子回滚|
|`src/main/java/com/alma/almaedit/network/`|NeoForge Custom Payload 双向网络同步与客户端缓存|
|`src/main/java/com/alma/almaedit/client/`|线框与半透明面片渲染、HUD 与键位/滚轮绑定（仅 `Dist.CLIENT`）|
|`src/main/java/com/alma/almaedit/server/`|`PermissionAPI` 权限节点与审计日志|
|`src/test/java/com/alma/almaedit/`|全量纯 Java JUnit 5 单元测试|

[需求与责任](docs/REQUIREMENTS.md) · [架构和命令调研](docs/ARCHITECTURE.md) · [工具链与官方资料](docs/TECH_STACK.md) · [路线与分支规则](docs/ROADMAP.md) · [测试手册](docs/TEST_PLAN.md) · [决策记录](docs/ADR/0001-bootstrap.md)
