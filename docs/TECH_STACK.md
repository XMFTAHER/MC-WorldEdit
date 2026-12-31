# 工具链与版本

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

JDK 版本由 Java toolchain 选择。启动 Wrapper 前也应选择 64 位 JDK 21。游戏提供 SLF4J 日志后端，模组复用现有日志系统。元数据中加载器的兼容性声明与实际构建所解析的版本分别核查。所有直接依赖须给出明确版本，升级时同时审查模板变量、测试和 JAR 中的元数据。

## 官方资料与复现

基线取自 [NeoForgeMDKs 1.21.1 固定提交](https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle/tree/90b2b51b593c2dd1f03c6267000d2dd9c1f3cf66)。保留 Wrapper 和 `TEMPLATE_LICENSE.txt`。模板授权覆盖模板文件，项目授权见最终模组元数据。

[平台入门](https://docs.neoforged.net/docs/1.21.1/gettingstarted/) 规定使用 Java 21 和 64 位虚拟机。ModDevGradle 生成开发所需映射与补丁，`runClient` 启动开发客户端。[配置规范](https://docs.neoforged.net/docs/1.21.1/misc/config/) 说明通过 `ModContainer.registerConfig` 绑定规范，COMMON 适合两端独立加载的通用设置。

构建路径为 Wrapper → 插件解析 → Minecraft 映射与补丁 → Java 编译及资源处理 → JUnit → JAR。首轮运行还需下载游戏资源和本机原生库。使用进程级网络设置，避免将机器路径和代理写进版本库。

`loaderVersion` 使用 JavaFML 的接口兼容声明。NeoForge 和 Minecraft 的 `versionRange` 均使用单点范围，实际加载器版本随固定的 NeoForge 制品提供。
