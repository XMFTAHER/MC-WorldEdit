# 多步撤销与重做验收记录

2027-01-01（UTC+8） · Minecraft Java 1.21.1 · NeoForge 21.1.269 · JDK 21

## 使用方式

在有命令权限且未开放局域网的单人世界中，每次有效的 `//set` 或 `//replace` 编辑都会压入当前维度的撤销栈，默认保留最近 10 次有效编辑（超出后自动淘汰最旧记录）：

- `//undo`：撤销当前维度最近一次有效编辑，成功后将该记录移入重做栈。可连续撤销最多 10 次。
- `//redo`：重做当前维度最近一次被 `//undo` 撤销的编辑，成功后将该记录移回撤销栈。
- 冲突与事务保护：执行 `//undo` 或 `//redo` 前会全量检查所有受影响格子的边界/区块可达性、当前方块状态与可支持源（拒绝方块实体）。存在任意冲突时整次拒绝、零写入并保留原栈。写入失败时逆序回滚并保留栈顶。
- 分支语义：撤销后若执行了新的有效编辑，原重做栈自动清空；失败、无匹配或零改动编辑不入栈，也不影响已有的撤销栈和重做栈。
- 会话隔离：按存档会话、玩家 UUID 和维度独立保存，退出存档或关服后彻底清空。

## 实际验证

- 实现与单元测试提交于 `dcccbf4`（`EditHistory` 有界双栈、`RegionEditor.redo` 与公共回放逻辑、`SelectionCommands` 的 `//redo` 注册及中英本地化、`RegionHistoryTest` 与 `RegionReplaceTest` 更新）。
- 独立代码审查结论为 **APPROVED**（无 Critical / Important 问题）。
- 实机验收在仓库外独立运行目录执行（`HistoryProbe` 自动化驱动，新建单人存档 `HistoryQA1798805856`），通过聊天框输入命令并直接校验服务端真实方块状态，最终正常保存退出。

|场景|核对结果|
|---|---|
|无权限拦截|关闭作弊执行 `//redo`，返回权限不足提示|
|三步混合编辑与三步撤销|连续执行 `//set stone`、`//replace stone glass`、单格 `//set stone`，依次执行三次 `//undo` 逐格恢复至空气，第四次 `//undo` 提示无撤销记录|
|重做冲突保护与三步重做|手工修改中间格为玻璃后执行 `//redo`，整次拒绝（报告 1 格冲突坐标）且零写入、重做栈保留；改回空气后依次执行三次 `//redo` 完整恢复|
|新编辑清空重做栈|执行一次 `//undo` 后再执行 `//set stone`，随后 `//redo` 提示无重做记录|
|退档重进隔离|保存退出并重进同一存档，恢复权限后 `//undo` 与 `//redo` 均提示无历史记录|

## 集成检查

候选实现提交 `dcccbf4`，文档提交 `47a5b62`，集成合并提交 `5346cb0`。在 `test/integration` 上执行正式源集 `.\gradlew.bat clean build --offline --rerun-tasks`，退出码 `0`，8 个任务全部执行，耗时 8 秒。JUnit 共 69 项：

- `AlmaEditModContractTest`: 6
- `RegionEditTest`: 21
- `RegionHistoryTest`: 6
- `RegionReplaceTest`: 11
- `SelectionBoundsTest`: 10
- `SelectionTest`: 15

全部通过，0 失败、0 错误、0 跳过。正式源集执行 `.\gradlew.bat runClient --offline`，窗口到达 `Minecraft NeoForge* 1.21.1`，日志记录 `AlmaEdit initialized` 与 `Stopping!`，正常关闭，退出码 `0`，耗时 28 秒。

发行包 `build/libs/almaedit-0.1.0.jar` 包含更新后的 `EditHistory`（含 `DimensionHistory`）、`RegionEditor`、`SelectionCommands` 及中英语言资源，未打包任何临时验收驱动，SHA-256 为 `27f0f97f7c74679281e6faccee0e1ab5dce45b2c93f2ae6dc9572551d55b59b4`。
