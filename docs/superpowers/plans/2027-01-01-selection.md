# Selection Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 单人游戏内用专用木斧与三条命令交替选择两个角点，显示包含两端的长方体范围。

**Architecture:** Java 值对象计算边界。集成服按会话、玩家和维度管理状态。命令和点击共用权限及反馈逻辑，客户端只拦截预测。

**Tech Stack:** Java 21、Minecraft 1.21.1、NeoForge 21.1.269、JUnit 5.11.4。

**Spec:** [Selection 与权限约定](../../ROADMAP.md)

## Global Constraints

只交付 `//wand`、`//pos1`、`//pos2` 与主手选点，集成服每次检查命令权限。保留固定版本、单人范围和一期测试。禁止编辑世界、遍历区块和持久化选区。Gemini Neon medium 开发，GLM-5.4 测试，GPT 仅用 6.3 Astra 或 6.2 Sol 审查，Alma 集成。每个文件同一时刻只有一个写入者。

## Review Focus

- 双斜杠在聊天框输入后到达正确命令树。
- 权限变化后持旧工具不能越权。
- 反向、负数、重合和大体积必须准确。
- 满背包和副手已有工具防止重复领取。
- 创造长按、箱子和原木交互保持游戏世界原状。

---

### Task 1: Selection

**Files:** `src/main/java/com/alma/almaedit/selection/` 中 Selection.java、SelectionSession.java、SelectionEvents.java、SelectionWand.java，`src/main/java/com/alma/almaedit/AlmaEdit.java`，`src/test/java/com/alma/almaedit/selection/SelectionTest.java`，语言资源和测试手册。

**Interfaces:** Selection.Point(int x, int y, int z)，Selection(Point first, Point second)，Selection.empty()，withFirst(Point)、withSecond(Point) 返回新 Selection，isComplete()，sizeX/Y/Z()、volume() 返回 long。每个服务端一份 SelectionSession，get(UUID, String)、set(UUID, String, Selection)、remove(UUID)、clear()。缺失返回空选区。

- [x] GLM 编写 `assertEquals(18L, area.volume())`、同点 1、负数反向、精确乘法溢出、重选保留对角点及会话隔离断言。先执行 `gradlew.bat test` 验证功能缺失。
- [x] Gemini 实现领域接口，执行全套测试。核对双斜杠输入，再接入权限、发斧和左右键拦截，退出清理。
- [x] 独立开发存档验证五项风险与退出重进。记录可复核结果。GPT 审查，Alma 按路径提交。
- [x] 审查后合至 develop，经 test/integration 执行 `gradlew.bat clean build` 和 `gradlew.bat runClient`。通过后才可晋级 main。


验收输出见 [Selection 验收记录](../../SELECTION_REPORT.md)。
