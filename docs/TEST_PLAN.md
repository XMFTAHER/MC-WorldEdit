# 第一期验证手册

在仓库根目录使用 Windows PowerShell。指定 JDK 21 后运行 `.\gradlew.bat --version`。首次执行需要访问 Gradle、NeoForge、Maven Central、Mojang 的仓库和资源服务。保留各次执行的退出码，比较日志前先核对运行时间。

|检查|执行方式|判定|
|---|---|---|
|工具链|`.\gradlew.bat --version`|Gradle 9.2.1，Launcher 与 Daemon 均用 Java 21|
|静态契约|`.\gradlew.bat test`|元数据标识、版本和入口声明通过。检查 `build/test-results/test/TEST-*.xml`，执行数大于零且失败、错误、跳过为零|
|完整构建|`.\gradlew.bat clean build`|退出码 0，`build/libs` 的模组 JAR 含入口、配置和展开后的 TOML，检查 `jar tf` 与 `build/reports/tests/test/index.html`|
|发现与实例化|`.\gradlew.bat runClient`|到达主菜单，核对开发客户端版本、初始化日志和 `run/config/almaedit-common.toml`|
|单人世界|单人游戏 → 创建新的世界 → 创建世界|在独立 `run/saves` 产生新存档，确认集成服务端启动、玩家加入且画面可操作|
|正常关闭|Esc → 保存并退回主菜单 → 退出游戏|日志显示保存区块、停止游戏，Wrapper 返回 0，无本次新崩溃报告|
|分支|`git branch -avv` 和 `git log --graph --oneline --all`|审查先于合并，四分支可追溯，工作区无待提交内容|

如果首次出现辅助功能向导，先点击完成。只操作本项目启动的游戏窗口。复测时新建独立测试存档。检查 `run/logs/latest.log` 中本次的 `joined the game`、`Saving chunks` 和 `Stopping!` 等事件。主菜单可见和进入世界分开判定。测试失败时保留失败任务、首个原因、修复动作和同一入口的重跑结果。

若资源下载中断，检查 Gradle 和派生 Java 进程是否均能访问相应主机。对已有缓存可使用 `--offline` 辅助定位。模组发现失败时对照成品 TOML、注解和运行配置中的 ID。客户端崩溃时核对 `run/crash-reports` 和同次 `debug.log`。只在单人世界验收，当前阶段无需搭建专用服务器。

运行时还需检查 `diagnostics = false`，并在日志中定位 `AlmaEdit initialized`。单元测试解析构建生成的描述符。用 JDK 的 `jar tf` 和解压工具独立核对 JAR 内同名资源及其版本。

## Selection 回归

先在关闭作弊的新建测试世界执行 `//wand`、`//pos1`、`//pos2`。三条命令都应提示权限不足，背包不变。领取选区木斧后，用 `//pos2` 记录 `(12,65,-3)`，再用斧头左击 `(10,64,-5)`。反馈应为 `3 × 2 × 3`、18 个方块。将点 1 移到点 2，体积应变成 1。

分别检查单次点击、持续按住、松开后再次点击和快速连续点击。创造与生存模式下，每次按下只允许一次有效选点，原木和箱子保持不变，选区斧无耐久损耗。普通木斧及仅改名的木斧沿用原版破坏和剥皮。主手不是选区斧时，副手持斧不得选点。

将选区斧放入箱子后尝试领取，满背包时应拒绝且不生成掉落物；副手已有时应提示副手位置。撤销权限后，三命令及旧工具均不能选点。保存退出、重新进入同一世界后，先确认缺点提示，再恢复权限验证可继续选点。切换维度不得沿用另一维度的选区。

测试用临时客户端或隔离副本驱动时，应把临时源码与运行目录放在仓库之外，不得修改已有存档。每次运行保留原始日志、失败步骤、首个异常、修复动作及同一入口的重跑结果。最终仍需执行不带测试驱动的 `.\gradlew.bat clean build` 和 `.\gradlew.bat runClient`。
