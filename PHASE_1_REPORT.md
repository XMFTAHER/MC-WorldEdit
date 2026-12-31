# AlmaEdit 第一期验收报告

2027-01-01，UTC+8 · Windows 11 x64 · 单人开发环境 · 版本 0.1.0

**验收通过，停在第一期。** 八项验收均有对应证据。候选集成提交为 `fe4be77`，客户端验证对应实现提交 `daf24c7`。两者之间的生产代码、构建脚本和构建参数经 Git 比较一致。

## 1. 已完成工作

|验收项|结果与证据|
|---|---|
|编译|Windows Wrapper 执行 clean build，退出码 0，JAR 含入口、配置类与已展开的模组描述符|
|客户端|主菜单显示 Minecraft 1.21.1、NeoForge 和 3 个模组|
|加载|入口输出 AlmaEdit initialized，宿主生成 COMMON 配置，默认关闭诊断|
|单人游戏|新建生存世界 New World，玩家 Dev 成功加入，[游戏内截图](docs/singleplayer.png) 可见第一人称画面和 HUD|
|正常退出|保存并退回标题菜单，三个维度写盘，再点 Quit Game，runClient 返回 0|
|测试|JUnit 运行 6 项，0 失败、0 错误、0 跳过|
|文档|README、技术文档、决策记录、实测截图和本报告|
|Git|四条本地分支，功能分支经过 GPT 初审、复审再合入 develop，集成分支复验|

Alma 负责调度、构建脚本整合、元数据、Git、图形客户端操作和验收。Gemini 返回 Java 入口与配置实现，由 Alma 集成。切换模型后，Gemini Neon（medium）复核配置的装配与读取时机。GLM 提供初始测试，集成人采用 NightConfig 简化解析。GLM-5.4 负责最终独立回归。GPT 负责技术边界和两轮代码审查。各源文件按时段移交，Git 操作统一由 Alma 完成。

## 2. 工程目录

|位置|内容|
|---|---|
|`src/main/java/com/alma/almaedit/`|AlmaEdit.java 入口、config/AlmaEditConfig.java 配置|
|`src/main/templates/META-INF/`|neoforge.mods.toml 构建模板|
|`src/test/java/com/alma/almaedit/`|AlmaEditModContractTest.java|
|`gradle/wrapper/`、`gradlew`、`gradlew.bat`|固定版本的跨平台启动器|
|`build.gradle`、`settings.gradle`、`gradle.properties`|固定工具链、元数据与构建任务|
|`build/`、`run/`|本机生成文件、测试结果、游戏日志与存档，已忽略|

[工程说明](README.md) · [0001-bootstrap](docs/ADR/0001-bootstrap.md) · [ARCHITECTURE](docs/ARCHITECTURE.md) · [REQUIREMENTS](docs/REQUIREMENTS.md) · [ROADMAP](docs/ROADMAP.md) · [TECH_STACK](docs/TECH_STACK.md) · [TEST_PLAN](docs/TEST_PLAN.md)

## 3. 技术选型与调研

基于 NeoForge 官方 1.21.1 ModDevGradle MDK。模板修订和参考资料见工具链文档。以一个 Java 入口绑定宿主日志、COMMON 配置和加载事件，按配置规范实例筛选后访问布尔值。公开 WorldEdit 命令和 API 文档用于分析交互、会话、区域与平台职责。项目独立编写，产物只含第一期装配逻辑。

## 4. 依赖版本

|组件|固定值|用途与来源|
|---|---|---|
|Minecraft Java Edition|1.21.1|唯一目标版本|
|JDK|21，验收环境 Microsoft 21.0.9+10 LTS x64|Gradle 和游戏运行、Java 编译|
|Gradle Wrapper|9.2.1 bin|`gradle/wrapper/gradle-wrapper.properties`|
|ModDevGradle|2.0.152|`build.gradle` 中的 `net.neoforged.moddev`，生成开发制品与运行任务|
|NeoForge|21.1.269|`gradle.properties`，生命周期、日志和配置宿主|
|Parchment|2024.11.17（1.21.1）|编译期参数名和映射|
|FancyModLoader|4.0.46|测试直接使用与主编译类路径一致的 @Mod 注解|
|NightConfig TOML|3.8.3|解析测试类路径中的模组描述符|
|JUnit Jupiter|5.11.4|单元测试，仅测试类路径|
|JUnit Platform Launcher|1.11.4|Gradle 测试发现和运行|

Minecraft 和 NeoForge 运行依赖均为精确单点范围。JavaFML 的 loaderVersion 描述语言接口兼容级别，具体 FML 由 NeoForge 提供。没有将本机 JDK 路径或网络代理写入工程。

## 5. 构建日志摘要

初次测试出现入口缺失与测试编译路径缺少加载器注解。接入入口并固定测试所用 FML 后，在 JDK 21 下运行 `.\gradlew.bat clean build`，37 秒，退出码 0。构建后的模组描述符核实了 almaedit、AlmaEdit、MC 与 NeoForge 版本，示例类已移除。

针对 GPT 建议补测后，Alma 与 GLM-5.4 分别使用 `.\gradlew.bat clean build --rerun-tasks` 重跑，退出码均为 0。最终集成分支的 GLM-5.4 复验耗时 6 秒，NeoForge 开发制品缓存可用。实测任务摘要如下。

```text
> Task :clean
> Task :createMinecraftArtifacts
> Task :compileJava
> Task :generateModMetadata
> Task :processResources
> Task :classes
> Task :jarJar NO-SOURCE
> Task :jar
> Task :assemble
> Task :compileTestJava
> Task :processTestResources NO-SOURCE
> Task :testClasses
> Task :test
> Task :check
> Task :build
BUILD SUCCESSFUL in 6s
8 actionable tasks: 8 executed
```

产物为 [almaedit-0.1.0.jar](build/libs/almaedit-0.1.0.jar)。首次构建与集成分支重建的 JAR 字节校验值一致。

```text
SHA-256  1545eca8b4c11dfae68296da1e77636870fa7b7b78a2d604cdb01bd771cd0873
```

## 6. 客户端与单人存档

执行 `.\gradlew.bat runClient`，在开发客户端主菜单进入 Singleplayer → Create New World，实际创建并加载默认生存存档，Esc → Save and Quit to Title → Quit Game。Gradle 返回 BUILD SUCCESSFUL in 3m 9s，退出码 0。验收对象是开发源集。下列时间取自本次 `run/logs/latest.log`。

```text
00:26:19.936  NeoForge mod loading, version 21.1.269, for MC 1.21.1
00:26:19.941  AlmaEdit initialized
00:27:46.601  Dev joined the game
00:28:46.584  ThreadedAnvilChunkStorage: All dimensions are saved
00:29:07.181  Stopping!
```

核实 `run/config/almaedit-common.toml` 中 `diagnostics = false`，`run/saves/New World/level.dat` 已写入。截图保存在 docs 供日志轮转后复核。游戏存档仅保留在本地。

## 7. 测试结果

第一轮 5/5。第二轮和集成回归均为 6/6。覆盖模组 ID、显示名、模板变量、Minecraft 精确版本、NeoForge 精确版本、入口注解与 TOML 一致性。JUnit 解析构建生成的 TOML，JAR 内描述符另外解包复查。可查看 [JUnit HTML](build/reports/tests/test/index.html)，对应 XML 位于 `build/test-results/test/`。

## 8. GPT 审查意见与 Git 交付

### Standards

GPT 认为入口和配置职责清晰，测试依赖独立，未见阻断性命名、重复或耦合问题。配置值在 Loading 事件才读取。Gemini Neon 中档的独立复核也支持保留这个读取时机。

### Spec

GPT 初审核对平台版本、单人范围和加载契约，提出一项非阻断建议，增加 NeoForge 版本断言。`79f32b4` 共用了平台依赖检查方法，要求两个依赖均为 required 且精准匹配。GPT 复审核对了实际差异、模板与构建属性，确认建议已解决并同意合并。静态审查和运行验收分别取证。

|提交|记录|
|---|---|
|`aa8aca9`|空仓库基线|
|`4d94cf6`|官方模板 Wrapper、许可和忽略规则|
|`daf24c7`|装配入口、配置、构建及初始测试|
|`6c2cfc6`|文档与截图|
|`79f32b4`|按审查意见补足 NeoForge 断言|
|`fe4be77`|经审查将 `feature/project-bootstrap` 合到 develop，`test/integration` 快进至该候选进行复验|

阶段报告随测试分支归档，develop 和 main 仅在验收后以快进方式接收。所有分支均为本地分支。工程集成由 Alma 统一执行。

## 9. 未解决问题及验证边界

本期无阻断项。首次直连部分仓库超时，本机使用已配置的网络代理完成下载。单人客户端日志含原版资源、着色器、命令歧义等警告，未检出 ERROR。当前验证覆盖本机 Windows 开发环境、默认配置和新建存档。正式启动器安装、独立服务器和多人互通均在本期验收范围之外。

## 10. 下一阶段建议

由项目负责人先确定单人命令命名、权限和反馈规则，再为新的阶段设定验收条件。当前暂停在工程初始化，等待明确确认。
