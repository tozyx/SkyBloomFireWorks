# SkyBloom · Minecraft 1.21.1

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

| 目录 | 职责 |
| --- | --- |
| `common/src/main/java/com/tozyx/skybloom/engine` | 烟花设计、粒子模拟与批次预算 |
| `common/src/main/java/com/tozyx/skybloom/client` | 设计器、播放、渲染、预热与调试 |
| `common/src/main/java/com/tozyx/skybloom/mixin` | 接入游戏渲染流程 |
| `common/src/main/resources/assets/skybloom` | 着色器和客户端资源 |
| `fabric`、`neoforge` | 平台入口、网络、事件和开发环境检测 |
| `common/src/test`、`tools` | 自动化测试、渲染验证和独立工具 |

[性能设置与开发诊断](docs/performance.md) · [渲染后端](docs/rendering.md) · [Photon 倒影](docs/photon.md) · [设计器](docs/editor.md) · [设计格式](docs/designs.md)

用 `/skybloom settings` 调整画质和预热。Debug 仅供开发者使用，会生成大量测试日志。开发环境默认开启，普通客户端需确认并保存后开启。

## 试放

进入世界后朝向开阔夜空，输入 `/skybloom preview`。预期在视线前方 32 格出现 16384 颗金色火花，持续 56 游戏刻。再次执行会叠加新的预览。预览仅本机可见，不生成实体，不改变世界。两端都应检查转动视角、暂停、换世界与反复试放。0.5.0 已在 NeoForge 1.21.1 原版画面验证金柳。Photon 适配说明见上文。

## 代码导航

- common 下的 SkyBloom 是共享入口。engine/Burst 只依赖 Java，采用独立数组、固定种子和逐刻物理更新。sample 将插值结果交给 Sink，方便后续复用到编辑器视口。
- common 下的 client/Preview 管理本地试放与绘制。SparkRenderer 使用独立 VAO、VBO 和 GLSL 150 程序，缺少 OpenGL 3.3 和 ARB_instanced_arrays 扩展 或初始化抛出异常时回退到 lightning 批量绘制。没有接管原版 ParticleEngine。
- fabric 和 neoforge 各自注册入口、客户端命令、更新和渲染事件。客户端类型留在客户端入口，公共初始化不加载渲染类。
- 双平台使用 Shadow 打入 common，再由 Loom 重映射。平台根目录的 gradle.properties 指定 loom.platform，需纳入版本管理。

SkyBloom、skybloom、com.tozyx.skybloom 为暂定名称。元数据暂标 All Rights Reserved，发布前请确认名称和授权。预设烟花物品由服务端广播发射事件，设计器试放仍仅本机可见。

## 0.7.0 / 图形化烟花设计器

输入 /skybloom editor 打开[设计器](docs/editor.md)。

## 0.6.0 / JSON

[Shell design guide](docs/designs.md) | [JSON Schema](docs/shell.schema.json)

`/skybloom list` · `/skybloom fire peony` · `/skybloom fire saturn` · `/skybloom fire senrin` · `/skybloom fire crossette`

## 0.5.0 金色垂柳和粒子后端

执行 /skybloom willow，沿水平方向前方 88 格地表起飞，48 游戏刻升高 68 格。建议在平地仰视约 24 度。发射声和按距离延迟的爆响使用原版环境音效通道。216 条轨迹，39 刻历史，逐条随机燃尽。Palette 支持自定义多色 sRGB 色标。普通压测继续使用 preview。

- /skybloom preview [count] 接受 1 至 131072。默认 16384。0.8.0 起可叠加试放。使用固定种子，便于比较不同渲染路径。
- ParticleWorkers 使用独立 ForkJoinPool，目标并行度为可用处理器数减一，限制在 1 至 6。最少每块 4096 个火花。至少两块且可用工作线程足够时并行更新，所有区间完成后才增加年龄。仅在客户端游戏刻更新期间写入数组。渲染采样和 GL 操作留在主线程。
- SparkRenderer 每帧上传两个端点、半径、亮度及 RGB，单实例 36 字节。顶点着色器按顶点编号展开四边形，相同端点绘制方形火星，不同端点绘制细带。先对像素烟雾做透明混合，再对火星做加法混合，最多两次实例绘制，深度测试开启，深度写入关闭。
- 运行 .\gradlew.bat :common:gpuSmoke 可在桌面环境创建隐藏窗口，验证实际 GLSL 编译、像素回读、实例缓冲扩容和部分 GL 状态还原。此任务独立于 build，不测游戏 FPS。进入游戏后另测切换维度、视角旋转、方块遮挡及不同光影。


### 0.5.0 烟雾与闪光

SmokeTrail 以固定种子分布 48 个升空烟团和 144 个爆炸烟团。烟团会膨胀、横向漂移并逐渐透明。仅实例化渲染路径绘制烟雾。

FlashRenderer 在世界绘制末尾读取深度，用逆矩阵还原可见表面相对位置，区分云层高度附近与普通地形，按距离叠加暖色。闪光持续 16 游戏刻，不写入世界光照数据。需要原版深度缓冲，关闭云层时不会生成云。该效果没有投射阴影，第三方光影、特殊透明管线尚未验证。

