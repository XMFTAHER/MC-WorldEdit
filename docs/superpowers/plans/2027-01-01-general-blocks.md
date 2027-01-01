# General Non-BlockEntity Blocks Implementation Plan

> **For agentic workers:** Use TDD and independent code review. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 `//set`、`//replace`、`//copy`、`//paste`、`//undo`、`//redo` 从“仅石头与玻璃”扩展到所有已注册的无方块实体（non-BlockEntity）常规方块（含 `air`、木板、原木、圆石、砖块等），同时继续严格拦截箱子等方块实体与非法输入。

**Architecture:** 新增纯 Java `BlockIdParser` 负责方块 ID 语法校验与默认 `minecraft:` 命名空间补全（严格拒绝空命名空间如 `:stone`、大写、空白和非法字符）。`ServerLevelBlockAccess.resolveBlock(String)` 基于 `BuiltInRegistries.BLOCK` 解析方块并过滤 `hasBlockEntity()`，`isSupportedSource(...)` 放开到所有非方块实体方块且保持实时+待加载方块实体索引校验。`SelectionCommands` 为 `//set` 与 `//replace` 提供基于注册表的动态非方块实体补全。

**Tech Stack:** Java 21、Minecraft Java 1.21.1、NeoForge 21.1.269、JUnit 5.11.4。

**Spec:** [交付路线](../../ROADMAP.md) 第二期第七个交付。

## Global Constraints

- 保持现有版本、依赖和包结构不变；保留 `SupportedBlock` 向后兼容既有测试。
- 严格拒绝任何带方块实体的方块（如 `chest`、`furnace`、`sign`、`command_block`）作为命令目标/源参数或世界中的被覆盖/被复制方块。
- 严格拒绝空命名空间（如 `:stone`、`:oak_planks`）、空路径（如 `minecraft:`）、大写、非法字符及未注册 ID。
- 继续遵守 4096 格上限、未开放局域网单人房主 Level 2 门控、全量预检与写入失败回滚。

---

### Task 1: BlockIdParser, Registry Resolution & Dynamic Suggestions

**Files:**
- Create: `src/main/java/com/alma/almaedit/edit/BlockIdParser.java`
- Create: `src/test/java/com/alma/almaedit/edit/BlockIdParserTest.java`
- Modify: `src/main/java/com/alma/almaedit/edit/ServerLevelBlockAccess.java`
- Modify: `src/main/java/com/alma/almaedit/selection/SelectionCommands.java`
- Modify: `src/main/resources/assets/almaedit/lang/en_us.json`
- Modify: `src/main/resources/assets/almaedit/lang/zh_cn.json`

- [ ] 编写 `BlockIdParserTest.java` 并运行 `gradlew.bat --offline test` 确认红灯。
- [ ] 实现 `BlockIdParser`、`ServerLevelBlockAccess.resolveBlock` 与 `isSupportedSource` 放开、`SelectionCommands` 动态补全及中英本地化更新。
- [ ] 运行 `gradlew.bat --offline test --rerun-tasks` 全绿，独立代码审查，独立存档实机验证（含 `air`/`oak_planks`/`bricks`/`chest` 拦截与 `:oak_planks` 拒绝），`clean build` + `runClient` 集成验证、归档报告、合入 `main` 并推送 Git。
