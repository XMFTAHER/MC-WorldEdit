# AlmaEdit

Minecraft Java 1.21.1 单人世界编辑工具。第一期提供 NeoForge 加载入口、日志、通用配置和启动契约测试。当前没有游戏内编辑命令。验收详情见 [阶段报告](PHASE_1_REPORT.md)。

## 启动开发环境

安装 64 位 JDK 21，确认 `JAVA_HOME` 指向 JDK 根目录。克隆仓库后，在包含 `gradlew.bat` 的目录打开 PowerShell。

```powershell
.\gradlew.bat --version
.\gradlew.bat clean build
.\gradlew.bat runClient
```

使用 Bash 时执行 `./gradlew clean build` 和 `./gradlew runClient`。Wrapper 负责下载 Gradle。首次运行需联网，编译映射、补丁和游戏资源会缓存到 Gradle 用户目录。

构建后在 `build/libs/` 查找 `almaedit-*.jar`，在 `build/reports/tests/test/index.html` 查看测试。开发客户端打开后用“单人游戏”创建测试世界。按 Esc 保存并返回标题画面，再退出游戏。日志位于 `run/logs/latest.log`，通用配置位于 `run/config/almaedit-common.toml`。`run/` 内的本地存档和配置由开发者保留，Git 忽略该目录。

## 工程导航

|位置|用途|
|---|---|
|`src/main/java/com/alma/almaedit/`|模组入口及 `config` 子包|
|`src/main/templates/META-INF/`|构建时展开版本与标识符的模组描述|
|`src/test/java/com/alma/almaedit/`|JUnit 启动契约|
|`gradle.properties`、`build.gradle`、`settings.gradle`|固定版本、运行任务、依赖与项目名|
|`gradle/wrapper/`|随仓库提交的 Gradle 启动器|

[需求与责任](docs/REQUIREMENTS.md) · [架构和命令调研](docs/ARCHITECTURE.md) · [工具链与官方资料](docs/TECH_STACK.md) · [路线与分支规则](docs/ROADMAP.md) · [测试手册](docs/TEST_PLAN.md) · [决策记录](docs/ADR/0001-bootstrap.md)
