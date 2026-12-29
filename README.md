# SkyBloomFireWorks · Minecraft 1.21.1

使用 IntelliJ IDEA 打开本目录并把 Gradle JVM 设为 JDK 21。使用自带的 Gradle 8.14.3 Wrapper 和 Mojang 官方映射。首次在新机器上同步需要联网。

## 开发命令（PowerShell）

```powershell
.\gradlew.bat build
.\gradlew.bat :common:test
.\gradlew.bat :fabric:runClient
.\gradlew.bat :neoforge:runClient
```

在 fabric/build/libs 或 neoforge/build/libs 选择无 dev、sources 后缀的对应平台 JAR。Fabric 需要 Loader >= 0.16.0 和 Fabric API（开发版本 0.116.1+1.21.1），NeoForge 开发版本 21.1.262，最低 21.1.219。Architectury Plugin 与 Loom 用于构建，当前不依赖 Architectury API、T88 或 MadParticle。

## 项目结构

共享 Java 包位于 `common/src/main/java/com/tozyx/skybloom/`，单元测试沿用相同的分包方式。

| 目录 | 职责 |
| --- | --- |
| `engine` | 设计数据、星体运动、粒子模拟与批次预算 |
| `gameplay` | 服务端规则、工艺授权、进度、燃放统计与命令 |
| `crafting` | 烟花制作台、菜单和材料计价 |
| `item` | 预设火箭、自定义烟花、物品数据与批量制作 |
| `launch` | 发射装置、逐筒装填、菜单、顺序和调度 |
| `network` | 烟花设计数据的压缩与传输 |
| `client/command` | Fabric 和 NeoForge 共用的客户端命令树 |
| `client/editor` | 设计器、视口、用户作品和图层模板 |
| `client/config` | 环境配置、性能选项、设置界面与调试开关 |
| `client/launch` | 发射筒与烟花盒界面 |
| `client/render` | 试放、通用渲染、预热与帧统计 |
| `compat/recipes` | JEI、EMI、REI 适配和共用配方页面 |
| `compat/sodium` | Sodium 设置页与选项同步 |
| `compat/iris` | Iris 光影状态检测和 Photon 环境、倒影合成 |
| `compat/mixin` | Iris、Sodium 专用注入，登记在 `skybloom.compat.mixins.json` |
| `mixin` | 原版渲染、营火和玩家进度注入，登记在 `skybloom.mixins.json` |
| `common/src/main/resources/assets/skybloom` | 着色器和客户端资源 |
| `fabric`、`neoforge` | 平台入口、网络、事件和开发环境检测 |
| `fabric/compat`、`neoforge/compat` | 各平台包内的 Mod Menu 入口和 EMI、REI 注册类 |
| `common/src/test`、`tools` | 自动化测试、渲染验证和独立工具 |

[性能设置与开发诊断](docs/performance.md) · [渲染后端](docs/rendering.md) · [Photon 倒影](docs/photon.md) · [设计器](docs/editor.md) · [设计格式](docs/designs.md)

用 `/skybloom settings` 调整画质和预热。Debug 仅供开发者使用，会生成大量测试日志。开发环境默认开启，普通客户端需确认并保存后开启。

## 花型和星体

在烟花制作台中导入 `golden_willow`、`kamuro`、`silver_crown`、`bees` 或 `color_chrysanthemum`。也可以用 `/skybloom fire` 加对应文件名直接试放。图层支持独立选择轮廓和星体，Ctrl+C、Ctrl+V 可跨作品复用完整子树。详见[设计器操作](docs/editor.md)和[设计格式](docs/designs.md)。新星体需要联机双方均更新。

## 组合烟花

空手右键发射装置打开设置。普通发射筒和九发盒固定垂直发射，只有可调发射筒支持调整倾角与方位。九发盒支持逐筒混装、五种顺序和可调间隔。试放 `/skybloom fire aurora`、`/skybloom fire sunburst`、`/skybloom fire stardust`。联机双方需要同步更新。

## 制作与燃放

普通工作台可合成红牡丹、橙色扇花、黄色棕榈、绿色十字、青色十字、蓝色星环、紫色星环和白牡丹。黄色和橙色所用的盐可在点燃的营火上用炼药锅煮水获得。右键烟花制作台设计自定义烟花，点击「制作」查看材料，每组 4 发，单次最多 64 发。创造模式免费。将烟花装入普通发射筒、可调发射筒或九发盒，用打火石或红石点火。详见[装填、调角与联机测试](docs/launchers.md)。

## 进度与玩法配置

在原版进度页查看「烟花工艺」。输入 `/skybloom stats` 查询个人制作和燃放统计，`/skybloom research list` 查看当前等级、晋升要求和管理员额外授权。服务器首次启动生成 `config/skybloom/gameplay.json`。标准模式按有效进度数量晋升，默认完成 4、10、16 项分别升为工匠、设计师和大师。点击编辑器左上角的等级可查看各级工艺和原版进度。详见[配置、权限和联机测试](docs/gameplay.md)。

## 客户端命令

所有命令使用 `/skybloom` 前缀，试放只在本机显示。

| 子命令 | 功能 |
| --- | --- |
| `editor` | 创造模式直接打开设计器 |
| `settings` | 打开性能设置 |
| `fire [名称]` | 留空列出烟花，填写名称试放。Tab 可补全，前缀 @ 指定内置烟花 |
| `salvo [数量]` | 齐射金柳，默认 5 发，可选 1–16 发 |
| `clear` | 清除本机播放中的烟花效果 |
| `debug hud` | 开启调试记录后切换统计显示 |
| `debug seed fixed` 或 `debug seed random` | 切换试放种子模式 |
| `debug sparks [数量]` | 独立火星压测，默认 16384，上限 131072 |

## 代码导航

- common 下的 SkyBloom 是共享入口。engine/Burst 只依赖 Java，采用独立数组、固定种子和逐刻物理更新。sample 将插值结果交给 Sink，方便后续复用到编辑器视口。
- common 下的 client/render/Preview 管理本地试放与绘制。SparkRenderer 使用独立 VAO、VBO 和 GLSL 150 程序，缺少 OpenGL 3.3 和 ARB_instanced_arrays 扩展 或初始化抛出异常时回退到 lightning 批量绘制。没有接管原版 ParticleEngine。
- fabric 和 neoforge 各自注册入口、客户端命令、更新和渲染事件。客户端类型留在客户端入口，公共初始化不加载渲染类。
- 双平台使用 Shadow 打入 common，再由 Loom 重映射。平台根目录的 gradle.properties 指定 loom.platform，需纳入版本管理。

Mod 名称为 SkyBloomFireWorks，注册 ID 为 `skybloom`。预设火箭仅供测试。发射装置由服务端广播发射事件，设计器试放仍仅本机可见。

## 图形化烟花设计器

右键烟花制作台或在创造模式输入 `/skybloom editor` 打开[设计器](docs/editor.md)。

## JSON

[Shell design guide](docs/designs.md) | [JSON Schema](docs/shell.schema.json)

`/skybloom fire` · `/skybloom fire peony` · `/skybloom fire saturn` · `/skybloom fire senrin` · `/skybloom fire crossette`

## 金色垂柳和粒子后端

执行 /skybloom fire golden_willow，沿水平方向前方 88 格地表起飞，48 游戏刻升高 68 格。建议在平地仰视约 24 度。发射声和按距离延迟的爆响使用原版环境音效通道。216 条轨迹，39 刻历史，逐条随机燃尽。Palette 支持自定义多色 sRGB 色标。

- /skybloom debug sparks [count] 接受 1 至 131072。默认 16384。可叠加试放。使用固定种子，便于比较不同渲染路径。
- ParticleWorkers 使用独立 ForkJoinPool，目标并行度为可用处理器数减一，限制在 1 至 6。最少每块 4096 个火花。至少两块且可用工作线程足够时并行更新，所有区间完成后才增加年龄。仅在客户端游戏刻更新期间写入数组。渲染采样和 GL 操作留在主线程。
- SparkRenderer 每帧上传两个端点、半径、亮度及 RGB，单实例 36 字节。顶点着色器按顶点编号展开四边形，相同端点绘制方形火星，不同端点绘制细带。先对像素烟雾做透明混合，再对火星做加法混合，最多两次实例绘制，深度测试开启，深度写入关闭。
- 运行 .\gradlew.bat :common:gpuSmoke 可在桌面环境创建隐藏窗口，验证实际 GLSL 编译、像素回读、实例缓冲扩容和部分 GL 状态还原。此任务独立于 build，不测游戏 FPS。进入游戏后另测切换维度、视角旋转、方块遮挡及不同光影。


### 烟雾与闪光

SmokeTrail 以固定种子分布 48 个升空烟团和 144 个爆炸烟团。烟团会膨胀、横向漂移并逐渐透明。仅实例化渲染路径绘制烟雾。

FlashRenderer 在世界绘制末尾读取深度，用逆矩阵还原可见表面相对位置，区分云层高度附近与普通地形，按距离叠加暖色。闪光持续 16 游戏刻，不写入世界光照数据。需要原版深度缓冲，关闭云层时不会生成云。该效果没有投射阴影，第三方光影、特殊透明管线尚未验证。

