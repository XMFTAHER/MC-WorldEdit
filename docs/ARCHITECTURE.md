# 架构与调研

## 运行边界

Minecraft 客户端和单人世界的集成服务端共用一个进程。NeoForge 发现 `META-INF/neoforge.mods.toml` 后，按 `@Mod` 装配 `com.alma.almaedit.AlmaEdit`。入口向容器注册 COMMON 配置，写入初始化日志。配置定义放在 `com.alma.almaedit.config`，由加载器管理文件和生命周期。入口不持有世界、玩家或渲染对象。开发目录与正式游戏目录隔离。

本期可观测的三个边界分别为打包元数据、实例初始化日志和运行时生成的配置。JUnit 覆盖第一个边界及 Java 入口声明，后两项通过开发客户端核实。仅发现模组文件不足以证明入口运行。

## WorldEdit 公开接口调研

|用户动作|公开命令示例|输入和状态|
|---|---|---|
|指定区域|`//pos1`、`//pos2`|位置、所在世界和玩家的会话|
|区域编辑|`//set`、`//replace`|区域、目标模式，替换还要匹配原方块|
|复制与粘贴|`//copy`、`//paste`|会话剪贴板、相对原点和目标位置|
|历史|`//undo`、`//redo`|已提交的变更和历史顺序|

双斜杠是参考产品的用户界面。命令表区分参数、开关与权限。公开 API 将玩家上下文放入 LocalSession，用 Region 描述几何范围，用 EditSession 限定一次编辑的资源和变更记录，平台适配器转换平台对象。公开概念只用于划定职责，AlmaEdit 独立设计命令语法、数据结构和实现。

参考 [命令表](https://worldedit.enginehub.org/en/latest/commands/)、[API 概念](https://worldedit.enginehub.org/en/latest/api/concepts/)、[编辑会话](https://worldedit.enginehub.org/en/latest/api/concepts/edit-sessions/) 和 [本地会话](https://worldedit.enginehub.org/en/latest/api/examples/local-sessions/)。

## 后续设计约束

后续立项后，命令适配层负责解析参数、权限和反馈。应用层以玩家、存档和维度识别上下文。领域计算使用不可变输入，避免依赖客户端类。所有世界读写应由集成服务端在正确线程执行，写入前检查范围和预算，退出存档时释放状态。同一进程切换世界时需验证隔离。以上仅为设计方向，本期无相应包、接口或命令注册。
