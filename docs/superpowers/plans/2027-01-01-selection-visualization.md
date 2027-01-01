# Selection Visualization Implementation Plan

> **For agentic workers:** Use superpowers:subagent-driven-development. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 单人世界玩家可看见选中方块的完整外边界，能隐藏与重显，不改动世界或历史。

**Architecture:** 选点仍走 SelectionEvents.selectCorner。集成服和本地客户端在同一进程，只允许读取按服务器、UUID 和维度分开的不可变快照。客户端独立订阅世界渲染事件，按镜头相对坐标画角点和边界，只在状态改变时重算几何。

**Tech Stack:** Java 21、Minecraft Java 1.21.1、NeoForge 21.1.269、JUnit 5.11.4。

**Spec:** [路线与使用范围](../../ROADMAP.md)，沿用已确认的主手木斧、命令权限、单人世界行为。用户已选定选区边界为本轮唯一功能。

## Global Constraints

- 只调度 Gemini Neon medium。文件由一人独占，Alma 负责本地 Git 集成与实机核对。固定所有原有版本。
- 仅有命令权限的单人房主。角点按维度隔离，退出或重新进入世界不得显示旧边框。支持隐藏与重显，开关不影响选区、编辑和撤销。
- 仅绘制线框，不加载区块、不遍历方块、不持久化、不引入网络协议及编辑命令。选区超过 4096 格时仍可预览，编辑上限保留。

## Review Focus

- 只选第 2 点也有标记，另一点不凭空出现。
- 上界包含完整方块，即使取到 `Integer.MAX_VALUE` 也不回绕。
- 同点显示单格，反向负坐标体积 18，重选不留残影。
- 无权限、缺少当前维度选区、退出重进均不显示旧框。
- 切换可见性不重置点位或触碰上一次撤销。

---

### Task 1: Boundary overlay

**Files:** 新建 `src/main/java/com/alma/almaedit/selection/SelectionBounds.java`、`SelectionOverlay.java`；修改 `SelectionEvents.java`、`SelectionCommands.java`、`assets/almaedit/lang/{zh_cn,en_us}.json`。测试 `src/test/java/com/alma/almaedit/selection/SelectionBoundsTest.java`。文档 README、测试手册及实测记录由 Alma 编写。

**Interfaces:** 消费 `Selection(Point first, Point second)`。纯 Java `SelectionBounds` 从两点得到六个半开边界；选点适配层公开只读本地会话查询，客户端用 `RenderLevelStageEvent` 绘制。`//selvis` 切换显示，`//selvis on` 和 `//selvis off` 显式设置，默认开启。

- [ ] 新增几何测试。反向 `(12,65,-3)` 到 `(10,64,-5)` 断言最小角 `(10,64,-5)`、外沿 `(13,66,-2)`。同点外沿高一格，极值上界为 `2147483648`。运行 `gradlew.bat --offline test` 确认新接口缺失。
- [ ] 实现计算后执行全部测试，通过后接线。点 1 为青色、点 2 为橙色，整框用浅亮色。按帧固定最多三个框。仅用客户端类绘图，服务端绝不依赖客户端类。
- [ ] 在独立开发存档实际验证命令、木斧、换点、开关与重进，检查屏幕上像素和服务端状态。审核通过后晋级到集成分支，执行 `gradlew.bat clean build`、`gradlew.bat runClient`，归档结果后再合入本地 main。
