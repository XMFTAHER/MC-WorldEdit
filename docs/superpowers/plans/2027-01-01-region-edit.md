# Region Edit Implementation Plan

> **For agentic workers:** Use subagent-driven development. Steps use checkbox syntax for tracking.

**Goal:** 让单人世界房主可以查询选区、填充普通方块，并恢复最近一次填充。

**Architecture:** 复用 Selection 的当前维度和权限。独立编辑包先读取完整选区、生成有界变更清单，再用同一编辑执行路径写入与撤销。集成服务端负责世界适配和会话生命周期。

**Tech Stack:** Java 21、Minecraft 1.21.1、NeoForge 21.1.269、JUnit 5.11.4。

**Spec:** 下一交付包含 `//size`、`//set <方块>` 与 `//undo`。使用 18 格样例验证完整流程。

## Global Constraints

- 仅持有二级命令权限的单人世界房主。沿用已有集成服注册与选区权限检查。三个新命令在世界开放局域网后不可用。
- `//size` 反馈两个角点、尺寸和体积，缺点或体积溢出时给出清晰提示。仅查看当前维度的会话选区。
- `//set` 只接受 `minecraft:stone`、`minecraft:glass`，可以使用简写 `stone`、`glass`。最多 4096 格，按选区体积而非实际变更数判断。为使首版能可靠复原，源方块限定为空气、石头和玻璃，拒绝方块实体及其他方块。
- 读取状态前检查区块已加载。写入前全量检查高度、世界边界、区块及源状态。已存在目标状态的格子不进入变更记录。无改动、校验不通过及写入失败时都不覆盖上一条成功记录。
- `//undo` 恢复当前存档、玩家、维度最近一次成功填充。当前状态与填充后状态冲突时整次拒绝。成功后消费记录，玩家退出或关服清理。遇到意外写入失败时恢复尝试写入的格子，回滚失败需明确报告。所有游戏读写在服务端线程执行。
- 无新依赖、无联网发布。Gemini Neon 中档实现与测试，GPT 6.3 Astra 或 6.2 Sol 审查，Alma 集成。

## Review Focus

- 检查直到最后一个格子才发现非法状态，零写入。
- 检查部分写入失败、有历史的无效操作和撤销冲突。
- 检查极值和溢出、正好 4096 格、4097 格，以及未加载区块不被加载。
- 检查消息报告实际改动数，原已同状态格不影响撤销。
- 检查收到命令后的真实集成服权限、世界修改、重进清理。

### Task 1: 可查询、可撤销的小范围填充

**Files:** 新建 `src/main/java/com/alma/almaedit/edit/` 领域实现和 `src/test/java/com/alma/almaedit/edit/` 测试。修改 `selection/SelectionEvents.java` 和 `selection/SelectionCommands.java` 以接线。同步中英语言资源和 README。

**Interfaces:** 消费现有 `Selection`、角点与体积。世界适配提供「可访问」「读取」「支持的源状态」「替换」四个操作。返回结果至少区分成功/无改动/无历史、非法范围、冲突以及写入失败。局部事务先完整校验，保存成有界不可变清单，按反向顺序回滚已尝试的直接写入。

- [x] 编写独立内存世界测试并运行缺失功能基线。覆盖混合状态的 18 格往返、精确上限、校验零写入、失败回滚、冲突整次拒绝及历史保留。
- [x] 实现事务、大小查询和三条命令，跑完整 JUnit。检查本机 Minecraft API，确认访问检查不会加载区块。
- [x] 用临时单人存档验证命令、权限、实际方块状态、拒绝后零改动、撤销冲突、会话清理。GPT 审查变更。
- [x] 合并审查通过的功能并运行 Windows `gradlew.bat clean build` 和无驱动客户端，确认产物及测试报告，归档验收记录。

实测、复审与产物校验见 [区域编辑验收](../../REGION_EDIT_REPORT.md)。
