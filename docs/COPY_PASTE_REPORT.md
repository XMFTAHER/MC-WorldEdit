# 复制粘贴与落点预览验收记录

2027-01-01（UTC+8） · Minecraft Java 1.21.1 · NeoForge 21.1.269 · JDK 21

## 使用方式

在有命令权限且未开放局域网的单人世界中，选好两个角点后可使用 `//copy` 与 `//paste`：

- `//copy`：将当前选区（最多 4096 格，仅支持空气、石头、玻璃，拒绝方块实体）连同选区最小角相对玩家脚部的偏移量保存到玩家剪贴板。不修改世界、不写入撤销栈、不清空重做栈；校验失败时保留旧剪贴板。
- **粘贴落点预览**：拥有剪贴板且 `//selvis` 开启（且未开放局域网）时，客户端按玩家当前脚部坐标实时绘制**翠绿色**粘贴落点覆盖外框，不加载区块、不遍历方块。
- `//paste`：按相对偏移将剪贴板内容粘贴到当前站位对应的目标区域。目标格同样仅允许覆盖空气、石头、玻璃，遇到方块实体、不可达格或写入失败时整次拒绝/回滚并保留历史；零改动不入历史；成功写入压入 10 步撤销栈并清空重做栈，支持 `//undo` 与 `//redo`。
- 玩家退出存档或关服时自动清空剪贴板，重进不留旧剪贴板与旧粘贴预览框。

## 实际验证

- 实现与单元测试提交于 `a4eb8cc`（`ClipboardEntry`、`EditClipboard`、`EditResult.NO_CLIPBOARD`、`RegionEditor.copy`/`paste`、`SelectionEvents`、`SelectionCommands`、`SelectionOverlay` 翠绿色预览框、中英本地化与 `RegionClipboardTest`）。
- 独立代码审查结论为 **APPROVED**，并根据审查建议在 `807ca4c` 补齐两项细节优化：开放局域网后隐藏粘贴预览框、统一 `//paste` 零改动命令返回码为 `1`。
- 实机验收在仓库外独立运行目录执行（`ClipboardProbe` 自动化驱动，新建单人存档 `ClipQA1798810788`），通过选区木斧、聊天命令、截屏与服务端方块状态逐项核对，最终正常保存退出。

|场景|核对结果|
|---|---|
|无权限拦截|关闭作弊执行 `//copy`，返回权限不足提示|
|木斧选区与复制|主手选区木斧选中 `2 × 2 × 1` 不对称墙体（石头、玻璃、空气、石头），执行 `//copy` 提示复制 4 格|
|粘贴落点预览与粘贴|移动至新站位截屏确认翠绿色 `2 × 2 × 1` 落点预览框位置精准；执行 `//paste` 修改 3 格，目标墙体与原墙体逐格一致且原墙体完好|
|零改动与撤销重做|原地重复 `//paste` 报告零改动；执行 `//undo` 清空目标区域且原墙体完好；执行 `//redo` 再次恢复目标墙体|
|退档重进隔离|保存退出并重进同一存档，恢复权限后执行 `//paste` 提示剪贴板为空|

## 集成检查

候选实现提交 `a4eb8cc`、审查优化提交 `807ca4c`、文档提交 `d673d1e`，集成合并提交 `b012a8c`。在 `test/integration` 上执行正式源集 `.\gradlew.bat clean build --offline --rerun-tasks`，退出码 `0`，8 个任务全部执行，耗时 8 秒。JUnit 共 73 项：

- `AlmaEditModContractTest`: 6
- `RegionClipboardTest`: 4
- `RegionEditTest`: 21
- `RegionHistoryTest`: 6
- `RegionReplaceTest`: 11
- `SelectionBoundsTest`: 10
- `SelectionTest`: 15

全部通过，0 失败、0 错误、0 跳过。正式源集执行 `.\gradlew.bat runClient --offline`，窗口到达 `Minecraft NeoForge* 1.21.1`，日志记录 `AlmaEdit initialized` 与 `Stopping!`，正常关闭，退出码 `0`，耗时 26 秒。

发行包 `build/libs/almaedit-0.1.0.jar` 包含 `ClipboardEntry`、`EditClipboard` 及更新后的命令/渲染类与中英语言资源，未打包任何临时验收驱动，SHA-256 为 `1ce6f1527ed5bcc58d859b150b67487068b286f5ac787d0933ce62a4163635e6`。
