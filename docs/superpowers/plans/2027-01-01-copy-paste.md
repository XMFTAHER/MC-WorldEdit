# Copy & Paste Implementation Plan

> **For agentic workers:** Use TDD and independent code review. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 新增 `//copy`、`//paste` 命令及粘贴落点实时线框预览，支持把选区复制到剪贴板、按相对站位偏移粘贴到目标位置，并无缝接入现有 10 步撤销/重做栈。

**Architecture:** `ClipboardEntry<S>` 保存不可变方块快照及最小角相对复制站位的 `(offsetX, offsetY, offsetZ)`，由 `EditClipboard<S>` 按玩家 UUID 隔离管理并在登出/停服时清空。`RegionEditor.copy` 与 `RegionEditor.paste` 沿用 4096 格上限、全量边界/区块可达性、可支持源（空气/石头/玻璃，拒绝方块实体）与事务回滚语义；粘贴成功后压入 `EditHistory`。客户端 `SelectionOverlay` 只读查询本地剪贴板并结合本地玩家脚部坐标实时绘制翠绿色粘贴覆盖外框，受 `//selvis` 与权限门控控制。

**Tech Stack:** Java 21、Minecraft Java 1.21.1、NeoForge 21.1.269、JUnit 5.11.4。

**Spec:** [交付路线](../../ROADMAP.md) 第二期第六个交付。

## Global Constraints

- 保持现有版本、依赖和包结构不变。
- `//copy` 与 `//paste` 仅限有命令权限（Level 2）且未开放局域网的单人世界房主。
- 单次复制与粘贴体积上限为 4096 格，仅允许复制与覆盖空气、石头、玻璃，拒绝方块实体。
- `//copy` 不修改世界、不写入撤销历史、不清空重做栈；失败时保留旧剪贴板。
- `//paste` 遇不可达格、不支持目标格或写入失败时整次拒绝/回滚，不改动历史；零改动不入历史；成功写入压入撤销栈并清空重做栈，支持 `//undo` 与 `//redo`。
- 粘贴落点预览仅绘制线框（翠绿色），不加载区块、不遍历方块，受 `//selvis` 显隐与权限控制，退出存档或关服后清空。

## Review Focus

- 复制时记录最小角相对玩家脚部的偏移；粘贴到新位置后方块相对排布与朝向完全一致，站在原地粘贴为零改动。
- 复制源含不支持方块或方块实体时整次拒绝并保留旧剪贴板；粘贴目标含不支持方块、方块实体或不可达格时零写入、不改历史且保留剪贴板。
- 粘贴目标坐标接近 `Integer.MAX_VALUE` / `Integer.MIN_VALUE` 时的 `long` 边界计算不得溢出回绕。
- 粘贴写入失败时逆序回滚全部已写目标格并保留历史；粘贴成功后 `//undo` 恢复目标区域且原建筑不受影响，`//redo` 可再次还原粘贴。
- 玩家登出与停服清空剪贴板，重进存档不留旧剪贴板与旧粘贴预览框。

---

### Task 1: Clipboard Model, RegionEditor Copy/Paste, Commands & Paste Preview

**Files:**
- Create: `src/main/java/com/alma/almaedit/edit/ClipboardEntry.java`
- Create: `src/main/java/com/alma/almaedit/edit/EditClipboard.java`
- Modify: `src/main/java/com/alma/almaedit/edit/EditResult.java`
- Modify: `src/main/java/com/alma/almaedit/edit/RegionEditor.java`
- Modify: `src/main/java/com/alma/almaedit/selection/SelectionEvents.java`
- Modify: `src/main/java/com/alma/almaedit/selection/SelectionCommands.java`
- Modify: `src/main/java/com/alma/almaedit/selection/SelectionOverlay.java`
- Modify: `src/main/resources/assets/almaedit/lang/en_us.json`
- Modify: `src/main/resources/assets/almaedit/lang/zh_cn.json`
- Create: `src/test/java/com/alma/almaedit/edit/RegionClipboardTest.java`

- [ ] 先编写 `RegionClipboardTest.java` 并运行 `gradlew.bat --offline test` 确认红灯。
- [ ] 实现剪贴板领域模型、`RegionEditor.copy`/`paste`、会话生命周期与只读快照、`//copy`/`//paste` 命令、客户端翠绿色粘贴预览框及中英本地化。
- [ ] 运行 `gradlew.bat --offline test --rerun-tasks` 全部通过。
- [ ] 独立代码审查、独立存档实机验收（含截屏核验粘贴落点预览框）、`clean build` + `runClient` 集成验证、归档验收报告、合入本地 `main` 并推送 Git。
