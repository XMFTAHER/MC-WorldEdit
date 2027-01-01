# 通用无方块实体方块支持验收记录

2027-01-01（UTC+8） · Minecraft Java 1.21.1 · NeoForge 21.1.269 · JDK 21

## 使用方式

在有命令权限且未开放局域网的单人世界中，`//set`、`//replace`、`//copy`、`//paste`、`//undo`、`//redo` 现已全面支持所有已注册的无方块实体常规方块：

- 支持短名与完整命名空间 ID（如 `air`、`stone`、`oak_planks`、`minecraft:bricks`、`cobblestone` 等），并在聊天输入框提供动态缓存的非方块实体 Tab 补全。
- 严格拒绝带方块实体的方块（如 `chest`、`furnace`、`sign`、`command_block`），无论是作为命令参数还是世界中的待覆盖/待复制方块（含实时方块实体与待加载 NBT 索引校验），遇到即整次拒绝、零写入并保留历史。
- 严格拒绝空命名空间（如 `:oak_planks`、`:bricks`）、空路径、大写、空格、方块状态后缀与未注册 ID。
- 继续沿用 4096 格体积上限、未开放局域网单人房主 Level 2 权限门控、全量预检与写入失败逆序回滚。

## 实际验证

- 实现与单元测试提交于 `2d77506`（`BlockIdParser`、`ServerLevelBlockAccess.resolveBlock` / `supportedBlockSuggestions` / `isSupportedSource`、`SelectionCommands` 动态补全与解析、中英本地化及 `BlockIdParserTest`）。
- 独立代码审查结论为 **APPROVED**，并根据审查建议在 `b5b6329` 为非方块实体补全列表加入 `volatile` 不可变缓存并更新注释。
- 实机验收在仓库外独立运行目录执行（`GeneralBlocksProbe` 自动化驱动，新建单人存档 `GenBlkQA1798813712`），通过聊天输入命令并逐格校验服务端方块状态，最终正常保存退出。

|场景|核对结果|
|---|---|
|常规建筑方块填充与替换|`//set oak_planks`、`//replace oak_planks bricks` 逐格生效|
|空气清空与撤销恢复|`//set air` 清空为空气，`//undo` 准确恢复为砖块|
|方块实体参数拦截|`//set chest`、`//replace bricks furnace` 均返回不支持方块错误并拒绝|
|空命名空间拦截|`//set :oak_planks`、`//replace :bricks stone` 均返回不支持方块错误并拒绝|
|世界内箱子保护|选区放入 `minecraft:chest` 后执行 `//set cobblestone` 与 `//copy` 均被拒绝，箱子与相邻砖块零写入保持原状|

## 集成检查

候选实现提交 `2d77506`、缓存优化提交 `b5b6329`、文档提交 `7deeb55`，集成合并提交 `cceaef6`。在 `test/integration` 上执行正式源集 `.\gradlew.bat clean build --offline --rerun-tasks`，退出码 `0`，8 个任务全部执行，耗时 8 秒。JUnit 共 76 项：

- `AlmaEditModContractTest`: 6
- `BlockIdParserTest`: 3
- `RegionClipboardTest`: 4
- `RegionEditTest`: 21
- `RegionHistoryTest`: 6
- `RegionReplaceTest`: 11
- `SelectionBoundsTest`: 10
- `SelectionTest`: 15

全部通过，0 失败、0 错误、0 跳过。正式源集执行 `.\gradlew.bat runClient --offline`，窗口到达 `Minecraft NeoForge* 1.21.1`，日志记录 `AlmaEdit initialized` 与 `Stopping!`，正常关闭，退出码 `0`，耗时 24 秒。

发行包 `build/libs/almaedit-0.1.0.jar` 包含 `BlockIdParser` 与更新后的 `ServerLevelBlockAccess`、`SelectionCommands` 及中英语言资源，未打包任何临时验收驱动，SHA-256 为 `598f1ceb9d070a29ff554064c8f96b3ac34cb8e0975c7d8c439d886421925efb`。
