# SkyBloomFireWorks 开发说明

[编辑器与文件位置](editor.md) | [设计示例](nebula_gold.json) | [JSON Schema](shell.schema.json)

项目基于 Minecraft 1.21.1、Java 21 和 Architectury。共享代码位于 [common](../common/src/main/java/com/tozyx/skybloom/)，[Fabric](../fabric/src/main/java/) 和 [NeoForge](../neoforge/src/main/java/) 分别负责平台接入。

## 常用命令

在仓库根目录运行。Windows PowerShell 使用以下命令，macOS 和 Linux 将 `.\gradlew.bat` 换成 `./gradlew`。

```powershell
# 运行共享模块测试
.\gradlew.bat :common:test

# 启动一个开发客户端
.\gradlew.bat :neoforge:runClient
.\gradlew.bat :fabric:runClient

# 构建双端发行包
.\gradlew.bat :fabric:build :neoforge:build
```

构建产物位于 `fabric/build/libs/` 和 `neoforge/build/libs/`。

## 修改设计参数

1. 在 `engine/ShellDesign.java` 核对字段、默认值和取值范围。用 `ShellDesign.parse` 和 `toJson` 检查导入导出后参数是否一致，并同步更新 [Schema](shell.schema.json)。
2. 在 `client/editor/DesignerScreen.java` 接入控件，在 `engine/DesignSession.java` 检查撤销和重做。中英文文案位于 [lang](../common/src/main/resources/assets/skybloom/lang/)。
3. 升空和爆炸效果分别从 `engine/WillowLaunch.java` 和 `engine/LayeredBurst.java` 查看。修改后对照编辑器预览和实际燃放，并在 [共享测试目录](../common/src/test/java/) 补充边界用例。

## 文件与诊断

`DesignerFiles` 负责文件名、编码和大小检查，`DesignLibrary` 管理作品，`PresetLibrary` 管理模板与配色。路径见[编辑器说明](editor.md#文件位置)。

客户端性能和环境配置分别位于 `config/skybloom/performance.json` 与 `config/skybloom/environment.json`。启用性能日志后，在当前实例的 `logs/skybloom/` 查看帧数据与汇总，启动记录位于其 `startup/` 子目录。
