# Multi-Step Undo & Redo Implementation Plan

> **For agentic workers:** Use TDD and independent code review. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将当前维度的单步撤销升级为最多保留最近 10 次有效编辑的多步撤销栈，并新增 `//redo` 重做命令。

**Architecture:** `EditHistory<S>` 按玩家 UUID 与维度维护有界双栈（`undoStack` / `redoStack`，默认上限 `DEFAULT_MAX_HISTORY = 10`）。`RegionEditor` 抽取公共历史回放逻辑，为 `undo`（逆序 `after -> before`）和 `redo`（正序 `before -> after`）提供一致的边界/区块预检、全量冲突校验、写入失败回滚与栈迁移语义。`SelectionCommands` 注册 `//redo` 并复用未开放局域网单人房主门控。

**Tech Stack:** Java 21、Minecraft Java 1.21.1、NeoForge 21.1.269、JUnit 5.11.4。

**Spec:** [交付路线](../../ROADMAP.md) 第二期第五个交付。

## Global Constraints

- 保持现有版本、依赖和包结构不变；默认栈深 10，可通过构造器配置。
- `//undo` 与 `//redo` 均仅限有命令权限（Level 2）且未开放局域网的单人世界房主。
- 按存档会话、玩家 UUID 和维度隔离；退出存档或关服后清空两栈，不持久化。
- 失败、无匹配、零改动编辑不入栈，也不清空已有 `redo` 栈；仅新的有效编辑成功写入后入 `undo` 栈并清空 `redo` 栈。
- 撤销或重做遇到不可达格、方块状态冲突或写入失败时整次拒绝并保留两栈原状。

## Review Focus

- 连续超过 10 次有效编辑时，仅淘汰最老记录，不丢弃最新 10 条。
- 撤销后执行新有效编辑必须清空 `redo` 栈；执行失败/零改动/无匹配编辑必须保留 `redo` 栈。
- `redo` 冲突检查须验证每个改动格当前状态仍等于 `before` 且属于可支持源方块（防止箱子/方块实体被覆盖）。
- `redo` 写入失败回滚必须逆序恢复至 `before`，并保留 `redo` 栈顶。
- 原有单步覆盖测试 `RegionReplaceTest.setAndReplaceShareSingleStepUndoHistory` 更新为多步共享栈断言。

---

### Task 1: Bounded Undo/Redo Stack, RegionEditor.redo & `//redo` Command

**Files:**
- Modify: `src/main/java/com/alma/almaedit/edit/EditHistory.java`
- Modify: `src/main/java/com/alma/almaedit/edit/RegionEditor.java`
- Modify: `src/main/java/com/alma/almaedit/selection/SelectionCommands.java`
- Modify: `src/main/resources/assets/almaedit/lang/en_us.json`
- Modify: `src/main/resources/assets/almaedit/lang/zh_cn.json`
- Modify: `src/test/java/com/alma/almaedit/edit/RegionReplaceTest.java`
- Create: `src/test/java/com/alma/almaedit/edit/RegionHistoryTest.java`

- [ ] 先编写 `RegionHistoryTest.java`（覆盖多步撤销/重做、10 步上限淘汰、新编辑清 redo、失败/零改动保 redo、重做冲突/不可达/写入回滚、维度与玩家隔离）并跑红。
- [ ] 实现 `EditHistory` 有界双栈、`RegionEditor.redo` 与公共回放逻辑、`SelectionCommands` 的 `//redo` 注册及中英本地化。
- [ ] 更新 `RegionReplaceTest` 中旧的单步覆盖断言，运行 `gradlew.bat --offline test --rerun-tasks` 全绿。
- [ ] 独立代码审查、独立存档实机客户端验收、`clean build` + `runClient` 集成验证、归档验收报告并合入本地 `main`。
