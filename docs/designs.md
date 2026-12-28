# SkyBloomFireWorks 烟花设计文件 · v1

在聊天栏执行 `/skybloom fire`，查看当前实例的预设名。输入 `/skybloom fire ` 后按 Tab 选择。试放只在本机显示，可叠加试放。建议在夜晚平地，仰视约 24°。

| 命令 | 设计 |
| --- | --- |
| `/skybloom fire peony` | 三重牡丹，红、金、冰白三层依次绽放 |
| `/skybloom fire saturn` | 冰蓝星环，球形花芯加两个倾斜的金环 |
| `/skybloom fire senrin` | 千轮菊，10 枚母火星在第 23 刻各展开两层子花 |
| `/skybloom fire crossette` | 翡翠十字，26 枚母火星在第 26 刻分裂，逐朵旋转 |

## 制作第一枚自定义烟花

用户作品保存在当前版本目录下的 `schematics/skybloom/fireworks/`，其中 `schematics` 与 `mods` 同级。内置烟花和图层模板直接从 Mod 资源读取。若文件同名，`/skybloom fire saturn` 优先读取用户作品，`/skybloom fire @saturn` 始终读取内置烟花。文件名支持汉字、字母、数字、空格、英文括号、下划线和短横线，最长 80 个字符，扩展名为 .json。

将以下内容保存为 UTF-8 的 `rose.json`，执行 `/skybloom fire rose`。试着将 every 改为 2，只有相间的母火星会分裂。把 at 从 18 改为 12，子花会更靠近中心。

```json
{
  "version": 1,
  "name": "玫瑰花环",
  "seed": 123,
  "layers": [
    {
      "shape": "ring", "count": 12, "speed": 2.1,
      "colors": ["#FFF4BD", "#FF9421"],
      "tilt": -35, "life": 18, "trail": 12,
      "child": {
        "at": 18, "every": 1,
        "layers": [
          {
            "shape": "sphere", "count": 60, "speed": 0.48,
            "colors": ["#FFFFFF", "#FF5599", "#A12062"],
            "life": 42, "trail": 8
          }
        ]
      }
    }
  ]
}
```

## 参数

时间用游戏刻，正常速度每秒 20 刻。长度用方块，角度用度。所有层以各自爆点为原点。种子 seed 默认为 42。

| 字段 | 必填或默认 | 含义 |
| --- | --- | --- |
| shape | 必填 | sphere 球面、ring 圆环、cross 十字、palm 棕榈、fan 扇形、cluster 集群、pinwheel 旋转花环、canopy 伞冠、fountain 喷泉 |
| star | plain | plain 普通、willow 垂柳、twinkle 闪烁、bees 蜂群、colorShift 变色、crackle 爆裂 |
| embers | 100 | 垂柳余烬密度 0–100，与客户端余烬密度相乘 |
| hidden | false | 隐藏本层，保留分裂及子花 |
| twinkleRate | 1 | 闪烁速率倍率 0.1–4 |
| beeRange | 1 | 蜂群游动幅度倍率 0–4 |
| blendTime | 0.2 | 变色过渡占比 0–1 |
| crackleRange | 1 | 爆裂范围倍率 0–4 |
| count | 必填 | 本层火星数量，1 至 4096 |
| speed | 必填 | 初始速度，0.01 至 5 格每刻 |
| colors | 必填 | 2 至 16 个 #RRGGBB 色标，按生命周期均匀插值 |
| delay | 0 | 本层相对于所属爆点的延迟，0 至 200 |
| life | 55 | 主火星寿命，2 至 200 |
| trail | 10 | 拖尾保留时间，0 至 60，0 关闭 |
| gravity | 0.018 | 每刻的向下加速度，0 至 0.5 |
| drag | 0.955 | 每刻保留的速度比例，0.5 至 1 |
| size | 0.34 | 火星半宽，0.02 至 2 格 |
| tilt / roll | 0 | 俯仰与平面旋转，范围均为 -360 至 360。方向在发射时按玩家水平朝向固定 |
| jitter | 0.04 | 速度随机浮动比例，0 至 1 |
| child | 可选 | 子花对象，包含 at、every、spinStep 和 layers |

子花在母层开始后第 at 刻触发，范围为 1 至 life。every 默认 1，从索引 0 开始每隔指定数量选一颗母火星，不能大于 count。spinStep 默认 0，每个选中的爆点依次增加该角度的旋转。子花在触发瞬间的母火星位置展开，内部各层可继续延迟和分裂。母火星独立燃烧至 life，设置 life 等于 at 即可在分裂时熄灭母火星。升空、烟雾、地面闪光和主爆响由整枚烟花共享。

## 编辑器接口

- `ShellDesign.parse` 读取并校验数据，`toJson()` 输出含默认值的完整设计。结构定义见同目录 shell.schema.json，可在 IDE 中关联，勿将 schema 本身放进预设目录。
- `LayeredBurst.sampleAt(tick, sink)` 直接取样指定时刻，不改变播放进度。零点是主爆炸，不包含前 48 刻升空。时间轴长度由 duration() 给出。
- 文件上限 256 KiB，每组 1 至 12 层，含母层最多 3 级。展开后最多 512 个层实例，普通星累计 count × (1 + trail) 不超过 131072。垂柳启用余烬时每颗星额外预留 trail 个实例，爆裂星每颗额外预留 4 个。递归预算及跨字段关系由 Java 校验。
- 当前版本 JSON 管理开花部分。分别填写 `shape` 和 `star`。经典金柳见 `golden_willow.json`，采用伞冠与垂柳星。变色星按颜色列表分阶段保持并切换。爆裂星为视觉效果，不会产生额外声源。

## 逐层发光参数

在设计器左栏选择母层或子花，右栏点击数值直接输入，或用加减按钮以 0.1 为步长调整。每层独立保存，缺省值均为 1。

| 属性 | JSON 键 | 范围 | 作用 |
| --- | --- | --- | --- |
| 发光强度 | `glowIntensity` | 0–8 | 粒子头亮度倍率，0 只隐藏粒子头 |
| 拖尾亮度 | `trailBrightness` | 0–8 | 轨迹亮度倍率，0 关闭拖尾。拖尾长度为 0 时没有尾迹 |
| 余辉衰减 | `afterglowDecay` | 0.1–5 | 剩余拖尾寿命比例的指数。小于 1 余辉更持久，大于 1 更快变暗 |

例如把以下字段放在单层对象中，保留其他必填项。粒子头变暗，尾迹亮度加倍，余辉保持更久。

```json
{
  "glowIntensity": 0.5,
  "trailBrightness": 2,
  "afterglowDecay": 0.6
}
```

参数只影响亮度，不改变弹道、拖尾长度、分裂时间或子层亮度。设计器视口预览相对亮度，Photon v1.4 的曝光和原生 Bloom 需在世界中试放查看。

## 爆炸闪光与环境配置

在 `/skybloom editor` 右栏点击「闪光」。点色块选择颜色，也可输入十六进制颜色。「自动取色」使用最早开花的顶层首色并混入白光。「回放闪光」从开花时刻播放，时间轴顶部色条表示闪光时长。预览背景模拟亮度变化，实际照明请点「试放」。

设计 JSON 的 `flash` 与 `layers` 同级，对整枚烟花生效。省略时沿用自动取色、亮度 1、持续 16 刻。颜色支持 `auto` 或 `#RRGGBB`，亮度倍率为 0–8，持续时间为 1–100 整数刻，20 刻为 1 秒。亮度为 0 可关闭闪光，仍会显示烟花粒子。

```json
{
  "flash": {
    "color": "#FF4285",
    "brightness": 1.7,
    "duration": 40
  }
}
```

游戏目录下的 `config/skybloom/environment.json` 控制客户端环境效果，每次发射时重新读取。该配置独立于作品，默认内容如下。

```json
{
  "reflectionBrightness": 1.0,
  "groundLightRadius": 165.0,
  "cloudLightAngle": 68.0
}
```

| 键 | 范围 | 说明 |
| --- | --- | --- |
| reflectionBrightness | 0–8 | Photon 水面倒影亮度倍率，0 关闭烟花倒影 |
| groundLightRadius | 0–512 | 爆心到受光表面的三维距离上限，单位为方块。若小于爆炸高度，平地可能不亮 |
| cloudLightAngle | 0–180 | 以相机看向爆心的方向为轴，云层受光区域的半角，单位为度 |

半径或角度为 0 时关闭相应照明。配置文件缺失会自动创建，部分字段缺失使用默认值。无效配置将记录警告并回退到默认值，不覆盖原文件。

## 升空与两段烟雾

右侧「升空」设置高度、平均速度、拖尾颜色与亮度。「烟雾」里分别编辑「升空时」和「爆炸后」，滚轮可查看底部属性。时间轴从点火开始，竖线是爆点。拖到竖线前看升空，拖到花型结束后看余烟。设计器预览采用跟随镜头，实际 HDR、倒影、曝光和环境照明请用「试放」查看。

以下对象与 `layers` 同级，字段可选。默认升空 68 格、平均速度 28.33 格/秒、飞行 48 刻。升空保留减速曲线，飞行时间按高度除以平均速度再乘 20，四舍五入到整刻。图层延迟和闪光时间以开花为起点。

```json
{
  "launch": {"height":82, "speed":20, "trailColor":"#33EDFF", "trailBrightness":2.6},
  "launchSmoke": {"count":86, "color":"#92CEEB", "size":1, "opacity":0.65, "lifetime":78},
  "burstSmoke": {"count":240, "color":"#C3A5DD", "size":1, "opacity":0.55, "lifetime":190}
}
```

高度 8–256 格，速度 5–160 格/秒。拖尾亮度 0–8，默认 1，0 关闭拖尾。颜色使用 #RRGGBB 或 `auto`，自动拖尾采用金色渐变，自动烟色随闪光变化。

| 烟雾字段 | 范围和单位 | 升空默认值 | 爆炸默认值 |
| --- | --- | --- | --- |
| count | 0–2048，整段总数，0 关闭 | 48 | 144 |
| color | #RRGGBB 或 auto | auto | auto |
| size | 0.1–8，尺寸倍率 | 1 | 1 |
| opacity | 0–1，不透明度 | 0.35 | 0.17 |
| lifetime | 1–600，单团烟雾最长寿命，刻 | 78 | 155 |
| spread | 0–8，扩散倍率 | 1 | 1 |
| rise | −1 至 1，垂直速度，格/刻 | 0.041 | 0.041 |
| drift | −1 至 1，沿世界 X 轴漂移，格/刻 | 0.062 | 0.062 |

## 轨迹与组合预设

在「升空」页切换直线、螺旋、双螺旋和摆动。JSON 字段 `launch.path` 对应 `straight`、`spiral`、`doubleHelix`、`sway`。半径 `radius` 为 0–12 格，圈数 `turns` 为 0.25–8。偏移在筒口和爆点收束至零，双螺旋的两条轨迹共用一次爆炸。默认使用直线。

- `aurora` 极光双旋，双螺旋升空后先后展开两层不同倾角的长尾旋转花环。
- `sunburst` 金色扇泉，螺旋升高 60 格，金色扇面展开后接第二波向上喷发。
- `stardust` 星屑花团，直升 74 格，粉色母花散开 20 刻后分裂成九团闪烁子花。
