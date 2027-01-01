# AlmaEdit

Minecraft Java 1.21.1 单人世界编辑工具。当前支持长方体选区、边界与粘贴预览、小范围区域填充、精确替换、复制粘贴与多步撤销/重做（`//selvis`、`//size`、`//set`、`//replace`、`//copy`、`//paste`、`//undo`、`//redo`），支持所有已注册的无方块实体常规方块。[通用方块验收](docs/GENERAL_BLOCKS_REPORT.md) · [复制粘贴验收](docs/COPY_PASTE_REPORT.md) · [多步撤销重做验收](docs/MULTI_UNDO_REDO_REPORT.md) · [选区可视化验收](docs/SELECTION_VISUALIZATION_REPORT.md) · [精确替换验收](docs/REPLACE_REPORT.md) · [Selection 验收记录](docs/SELECTION_REPORT.md) · [第一期工程验收报告](PHASE_1_REPORT.md)

## 设置选区与区域编辑

在有命令权限的单人世界中输入 `//wand` 领取选区木斧。主手持斧左击方块设点 1，右击设点 2。也可以输入 `//pos1` 或 `//pos2`，使用玩家脚部所在的方块设点。两种方式可交替使用。

首个点会提示还缺哪个点，两点齐全后会显示包含两端的尺寸和方块总数。游戏内默认绘制选区线框：点 1 为青色，点 2 为橙色，两点齐全后显示浅亮色完整外框；选区超过 4096 格时仍可预览。可用 `//selvis` 切换显示，或用 `//selvis on` / `//selvis off` 显式开关，隐藏或重显不影响当前选区与撤销历史。普通木斧照常使用。关闭作弊且没有命令权限时，选区与编辑命令、斧头选点及边界显示均不可用。选区、可见性与撤销历史按会话和维度隔离，退出存档或关服后清空。

以下命令仅在未开放局域网的单人世界可用。详见 [区域编辑验收记录](docs/REGION_EDIT_REPORT.md)。

- `//size` 查看当前维度选区的两个角点、尺寸和体积。缺角点或体积溢出时给出提示。
- `//set <方块>` 将选区填成任意已注册的无方块实体常规方块（支持短名与完整 ID，如 `air`、`stone`、`oak_planks`、`minecraft:bricks`，支持动态 Tab 补全）。单次选区体积上限为 4096 格，遇到方块实体（如箱子、熔炉、告示牌）或非法/空命名空间 ID 会拒绝。写入前检查高度、世界边界、区块及源方块状态。未通过校验或没有实际改动时保留上一条历史。
- `//replace <源方块> <目标方块>` 将选区内精确匹配源方块默认状态的格子替换为目标方块，两端均支持任意已注册的无方块实体常规方块与动态双参数补全。未匹配的格子保持原样；匹配格若存在已加载或待载方块实体则整次拒绝；无论是否存在匹配，均检查选区完整性、高度、世界边界、区块已加载及选区体积上限（4096 格）。成功仅记录实际改动，无匹配、同状态零改动或失败均保留上一条历史。
- `//copy` 将当前选区（最多 4096 格，允许所有无方块实体常规方块，拒绝方块实体）连同相对玩家站位的偏移复制到剪贴板。不修改世界也不改动撤销/重做栈；失败时保留旧剪贴板。复制后在开启 `//selvis` 时会实时以翠绿色线框预览粘贴落点范围。
- `//paste` 按相对站位偏移将剪贴板内容粘贴到当前位置（目标格允许覆盖任意无方块实体常规方块，拒绝方块实体）。遇到不可达格、方块实体或写入失败时整次拒绝/回滚并保留历史；零改动不入历史；成功写入压入撤销栈并清空重做栈，支持 `//undo` 与 `//redo`。
- `//undo` 恢复当前维度最近一次成功的 `//set`、`//replace` 或 `//paste` 编辑（最多保留最近 10 次有效编辑，超出后淘汰最旧记录）。目标格当前状态若与编辑后状态冲突或携带不受支持方块实体，整次拒绝并保留历史。成功后将该记录移入重做栈。
- `//redo` 重做当前维度最近一次被 `//undo` 撤销的编辑。目标格当前状态若与撤销后状态冲突或携带不受支持方块实体，整次拒绝并保留重做栈。撤销后若执行了新的有效编辑，原重做栈清空；失败、无匹配或零改动编辑保留原撤销与重做栈。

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
