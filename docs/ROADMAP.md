# 交付路线与 Git 流程

## 第一期工程初始化

1. 对照 `REQUIREMENTS.md` 验证平台版本和边界。以官方 MDK 和 JDK 21 执行 `gradlew.bat --version`，记录工具链。
2. 检查 `src/main/templates/META-INF/neoforge.mods.toml` 和 `src/test/java/com/alma/almaedit`。核实入口缺失时测试编译失败，在 `src/main/java/com/alma/almaedit` 接入入口与配置后运行 `gradlew.bat test`。
3. 在 `feature/project-bootstrap` 提交实现与测试。由 GPT 审查实际差异，把发现和处置写入阶段报告。仅审查通过的代码可以进入 `develop`。
4. 在 `test/integration` 验证候选提交。执行 `gradlew.bat clean build`、`gradlew.bat runClient`，依照 `TEST_PLAN.md` 对照产物、世界进入和关闭日志。阻断项回到功能分支修复、复审和回归。
5. Alma 核对文档、提交历史与测试证据。通过验收的版本才可从集成分支晋级 `main`。提交标题注明实际修改，合并注明来源和目的，避免多个执行者同时写同一文件。

## 后续候选方向

下一次决策只需确定单人世界的命令前缀、权限、反馈规则和存档隔离方式。后续候选工作包括选区、受限编辑、历史与剪贴板。各项单独定义需求和验收门槛。项目负责人确认后才能开始第二期。
