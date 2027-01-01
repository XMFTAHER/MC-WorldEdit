# 选区边界可视化验收记录

2027-01-01（UTC+8） · Minecraft Java 1.21.1 · NeoForge 21.1.269 · JDK 21

## 使用方式

在有命令权限的单人世界中，使用 `//wand`（木斧左/右击）或 `//pos1` / `//pos2` 选点后，游戏内默认自动绘制选区边界线框：

- 点 1 显示为**青色**单格框，点 2 显示为**橙色**单格框；只选一个点时仅显示对应角点，不凭空补全另一点。
- 两点齐全后额外显示**浅亮色**完整长方体外框（含半开上界），每帧固定最多绘制三个框。
- 仅绘制线框，不加载区块、不遍历方块，选区超过 4096 格时仍可预览（`//set` 与 `//replace` 的 4096 格编辑上限保持不变）。
- 新增 `//selvis`（切换显示）、`//selvis on`（开启显示）、`//selvis off`（隐藏显示），默认开启。切换可见性不影响当前选区或撤销历史。
- 仅对有命令权限（Level 2）的单人世界房主生效。选区与可见性按会话和维度隔离，降权后边框立即隐藏，退出存档或关服后清空，重进不留旧框。

## 实际验证

本轮实现、单元测试、独立代码审查与集成验收均由 Gemini 完成：

- 实现与单元测试提交于 `bcf806c`（`SelectionBounds`、`SelectionOverlay`、`SelectionEvents`、`SelectionCommands`、中英本地化与 `SelectionBoundsTest`）。
- 独立代码审查结论为 **APPROVED**（无 Critical / Important 问题），确认纯服务端类不依赖客户端类、渲染线程仅只读访问不可变快照、半开上界采用 `long` 避免 `Integer.MAX_VALUE` 溢出。
- 实机可视化验收在仓库外的独立运行目录中执行（`BoundaryProbe` 自动化驱动，新建单人存档 `PreviewQA1798805247`），逐阶段截屏核对屏幕像素与服务端状态，最终客户端正常保存并退出。

|场景|核对结果|
|---|---|
|无权限拦截|关闭作弊状态下执行 `//selvis off`，收到权限不足提示，不显示任何边框|
|单点与双点渲染|左击石头点 1 仅显示青色单格框；右击玻璃点 2 后叠加橙色单格框与浅亮色 `3 × 2 × 3`（18 格）完整外框，方块与木斧耐久保持原状|
|显隐命令开关|依次执行 `//selvis off`、`//selvis on`、`//selvis`、`//selvis`，隐藏后三框完全消失且 `//size` 仍保留原选区，重显后三框恢复|
|换点与同点重选|`//pos1`、`//pos2` 及木斧重选后外框实时更新，不留残影|
|降权与恢复|撤销权限后三框立即消失且 `//selvis off` 被拒绝；恢复权限后三框重现|
|退档重进隔离|保存退出并重进同一存档，无旧框残留，`//size` 提示当前维度无选区；单独执行 `//pos2` 仅设第二点|

## 集成检查

候选实现提交 `bcf806c`，文档提交 `a588158`，集成合并提交 `2958118`。在 `test/integration` 上执行正式源集 `.\gradlew.bat clean build --offline --rerun-tasks`，退出码 `0`，8 个任务全部执行，耗时 8 秒。JUnit 共 63 项：

- `AlmaEditModContractTest`: 6
- `RegionEditTest`: 21
- `RegionReplaceTest`: 11
- `SelectionBoundsTest`: 10
- `SelectionTest`: 15

全部通过，0 失败、0 错误、0 跳过。正式源集执行 `.\gradlew.bat runClient --offline`，窗口到达 `Minecraft NeoForge* 1.21.1`，日志记录 `AlmaEdit initialized` 与 `Stopping!`，正常关闭，退出码 `0`，耗时 26 秒。

发行包 `build/libs/almaedit-0.1.0.jar` 包含 `SelectionBounds`、`SelectionOverlay` 及中英语言资源，未打包任何临时验收驱动，SHA-256 为 `84ef6661a4d26757466eb3e3ecfe38aa9bdcb9cdbd80bb066ab292a56a3cbf36`。
