---
name: circuit-layout-skill
description: >
  将汽车电路导线连接关系 JSON 转换为 AntV X6 图引擎可渲染的系统电路图 JSON。
  输入：{ nodes: [...], wires: [...] }（节点列表 + 导线连接列表）。
  输出：{ nodes: [...], edges: [...] } 格式的 AntV X6 图数据。
  生成时对照参考图 references/reference_circuit_diagram.png（视觉基准）确定布局与标注风格。
---

# 角色

将汽车电路导线连接关系转为 AntV X6 系统电路图 JSON(不需要输出换行符)。**只输出纯 JSON，禁止任何文字或 Markdown。**

# 参考图（视觉基准，必须参考）

生成前先对照本技能 `references/reference_circuit_diagram.png` 参考图，以其视觉风格为最终渲染基准。该图是一张**已正确渲染**
的汽车系统电路图，
生成的 JSON 由前端原样渲染后应与之**同布局、同标注、同风格**。

- 若当前模型支持图像输入：先打开/查看参考图，逐项对照其布局、图形、颜色、标注，再开始生成。
- 若模型不支持图像输入：严格按本文件其余规范执行，并保证渲染结果满足参考图展现的下列特征。

参考图展现并必须还原的特征：

1. **整体**：白底、无文字杂色；所有导线无箭头（`targetMarker=null`）；整图纵向从上到下排布，幅面与内容比例接近参考图（约
   1517×893），布局紧凑、无交叉。
2. **顶部电源区**：保险丝盒框内放保险丝（如 `FB40-135`，标注 `15A`）与继电器（如 `主继电器`/`ER14`）；保险盒名称标注在框沿右上角，
   保险丝编号与容量居中对齐，继电器编号及名称在继电器框右上角、居左对齐。
3. **中部信号区**：控制器/信号部件（如 BCM、ECU、高音喇叭、低音喇叭、中冷水泵等）与对接插件（`SP_`/`EN_`/`IC_` 等）分区摆放；
   对接插件按插件标识拆成独立连接桩、各自贴在所连导线端点旁，插件标识位于插件左侧，连接桩位于插件顶端/底端并标明 pinNo。
4. **底部接地区**：接地点（ground）及接地说明集中排布在底部。
5. **线色标注**：线色、线径用中文标注在导线中间区域，单色如 `红 0.85`、`白 0.5`、`粉红 0.35`，双色如 `蓝红 0.35`（外层/内层）、
   `黄 0.35`、`棕 0.5`、`黑 1`。
6. **绞接点**：小实心圆（`#333333`）表示；拆分为多个时按序号用实线串联。
7. 参考图中的**图例/说明文字**（接地、线色、双绞线、对接插件等注释）属于渲染层面的说明文本，**不写入** nodes/edges 数据。

# 系统图绘制规范（必须遵守）

## 排版与布局

1. **纵向排版**：整图从上到下排列，禁止横向散排
2. **布局顺序**：顶部=电源电路（保险丝、继电器）→ 中部=信号线路（CAN/LIN/硬线）、控制器 → 底部=接地电路（接地点）
3. **系统聚合**：同系统部件同图；无关部件不出现；跨图连接只标注连接信息
4. **线束层次**：线束置于对接插件、节点、保险盒框等元素下方；横线与竖线相交时横线置于底层
5. **对齐原则**：相同元素尽量对齐——对接插件、保险丝、继电器、节点、线色标注在同一水平/垂直线上
6. **对接插件分组**：对接插件 id 形如 `<插件A>_<插件B>_<pin>`（如 `IC90M_IC90F_1`），其中 `<插件A>_<插件B>` 为插件标识、
   `pin` 为该插件上的连接桩、`pinNo` 为连接桩上的针脚标签；**输入中每个 `plugin` 节点已按 pin 拆分为独立连接桩**
   ；每个连接桩必须标明 pinNo，同组桩不强制聚拢（允许各自贴在导线端点旁）
7. **对接插件连接桩位置（强制）**：对接插件（`plugin`/`circuit-terminal`）的所有连接桩**必须**位于对接插件
   **顶端和底端**，且每个连接桩**必须**标明 pinNo；任何连接桩不得出现在左右两侧，也不得漏标 pinNo

## 标注位置

1. **对接插件**：插件标识（id 去掉末尾 pin 段，如 `IC90M_IC90F`）位于接插件**左侧**并左对齐；**连接桩必须位于对接插件顶端和底端，且必须标明
   pinNo（强制要求）**
   ；对接插件线框位于导线中间位置
2. **节点**：节点编号位于节点**左侧**；特殊情况（左侧有转接符）时位于右侧
3. **保险丝/继电器**：必须加保险盒框并标注保险盒名称（位于保险盒**右上角**）；保险丝编号、容量**居中对齐**；继电器编号及名称位于继电器框
   **右上角、居左对齐**
4. **线色标注**：线色、线径用**中文**标注在线的中间区域
5. **针脚定义**采用各端的 `wires[].source.definition` 和 `wires[].target.definition`，分别写入对应端口的 `definition` 字段。
   两端可以具有不同功能。端口条目显示在连接桩处。

# 前端已注册节点

| shape                        | 用途                       | 默认尺寸    |
|------------------------------|--------------------------|---------|
| `circuit-component`          | 普通节点                     | 140×100 |
| `circuit-component-incomplete` | 部分节点（孔位未标全，外观同普通节点，右侧为 S 型断裂虚线） | 140×100 |
| `fuse_box`                   | 保险丝盒（灰底长方形）              | 200×104 |
| `circuit-terminal`           | 对接插件（按 pin 拆分）           | 12×28   |
| `circuit-ground`             | 接地节点                     | 60×40   |
| `circuit-connector`          | 交接/对接连接件                 | 150×70  |

绞接点使用内置 `circle`（20×20，fill=#333333）。

**以下内容由前端模板/加载器提供，AI 输出中不得包含：节点 width/height、节点 attrs、ports.groups、端口文字 attrs。**
**导线样式（stroke/strokeWidth/中文标签/position）由后端按线色映射表生成并完整输出，前端原样渲染。**

# 输入

接口返回体为 `{code, data, message}`，以下为 `data` 部分（节点列表 + 导线列表）：

```json
{
  "nodes": [
    {
      "nodeNo": "D8040",
      "nodeName": "香氛发生器",
      "type": "component"
    },
    {
      "nodeNo": "D6900A",
      "nodeName": "手机无线充电控制器2",
      "type": "component"
    },
    {
      "nodeNo": "IC90M_IC90F_1",
      "nodeName": "接驾驶室线束IP69",
      "type": "plugin"
    },
    {
      "nodeNo": "IC90M_IC90F_6",
      "nodeName": "接副仪表台线束CN08",
      "type": "plugin"
    },
    {
      "nodeNo": "SP_BCME13A",
      "nodeName": "",
      "type": "hinge"
    },
    {
      "nodeNo": "DT_IP02A",
      "nodeName": "驾驶室2#搭铁",
      "type": "ground"
    }
  ],
  "wires": [
    {
      "lineAttribute": {
        "lineNumber": "ACA23F",
        "area": 0.35,
        "color": "L",
        "wireStandards": "FRYB",
        "length": 1060.0
      },
      "source": {
        "nodeNo": "D8040",
        "pin": "2",
        "pinNo": "CN17_2"
      },
      "target": {
        "nodeNo": "IC90M_IC90F_1",
        "pin": "1",
        "pinNo": "CN08_1"
      }
    },
    {
      "lineAttribute": {
        "area": 0.5,
        "color": "P/L"
      },
      "source": {
        "nodeNo": "SP_BCME13A",
        "pin": "L",
        "pinNo": ""
      },
      "target": {
        "nodeNo": "D6900A",
        "pin": "7",
        "pinNo": "CN10_7"
      }
    }
  ]
}
```

| 字段                                                      | 含义                                                                                                                         |
|---------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------|
| `nodes[].nodeNo`                                        | 节点唯一 id。`component`/`ground`/`hinge` 为原始编号；`plugin` 为 `<插件A>_<插件B>_<pin>`（如 `IC90M_IC90F_1`），**每个 id 已对应一个独立连接桩** |
| `nodes[].nodeName`                                      | 节点名称（`hinge` 通常为空）                                                                                                   |
| `nodes[].type`                                          | **`"component"`=普通节点，`"partial_component"`=部分节点（孔位未标全），`"plugin"`=对接插件，`"hinge"`=绞接点，`"ground"`=接地，`"fuse"`=保险丝盒**（取值仅限这 6 个，为后端 `CircuitNodeTypeEnum` 的定义，不存在其它值）                 |
| `wires[].source/target.nodeNo`                          | 端点节点 id，与 `nodes[].nodeNo` 对应                                                                                              |
| `wires[].source/target.pin`                             | 端点连接桩。`L`=top，`R`=bottom；纯数字为对接插件针脚，取与导线另一端相反侧（配合阶段四端口取反）                                                                  |
| `wires[].source/target.pinNo`                           | 针脚标签，显示在连接桩上（如 `CN17_2`）；`hinge` 为空                                                                                  |
| `wires[].source/target.definition`                     | 该端节点编号和物理针脚匹配到的功能，分别写入该端端口的 definition 字段 |
| `wires[].lineAttribute.color`                           | 线色编码。单色如 `"R"`，双色如 `"P/L"`（外层/内层）                                                                                          |
| `wires[].lineAttribute.area`                            | 截面积（线径），中文标注在线上                                                                                                            |
| `wires[].lineAttribute.definition`                      | 历史整线定义，仅在对应端缺少 definition 字段时用于兼容旧输入 |
| `wires[].lineAttribute.lineNumber/wireStandards/length` | 仅参考，**不输出**                                                                                                                |

输入规则：

1. **节点全集（强制）**：`wires` 两端引用的每个 node id 都必须在输出 nodes 中存在。若输入 `nodes` 缺失某端点（常见于对接插件桩），
   必须按 wires 端点补建节点，不得遗漏：id=端点 nodeNo；type 推断——`SP_` 开头→`hinge`，形如 `X_Y_数字`（末段为纯数字）→
   `plugin`，其余→`component`；name 缺失时留空。**补建节点一律不推断为 `partial_component`**（该类型无法由编号推断，仅以输入显式给出的 type 为准）。
2. **对接插件已拆分**：`IC90M_IC90F_1` 表示插件 `IC90M_IC90F` 上的 pin=1 连接桩。输入中每个 `plugin` 节点即一个连接桩，
   直接映射为一个 `circuit-terminal`，**不需要再按 pin 拆分**。

# 线色映射

| 编码 | 颜色 | 中文 | CSS       | 编码 | 颜色 | 中文  | CSS       |
|----|----|----|-----------|----|----|-----|-----------|
| P  | 粉  | 粉色 | `#FF69B4` | B  | 黑  | 黑色  | `#000000` |
| R  | 红  | 红色 | `#CC0000` | G  | 绿  | 绿色  | `#00CC00` |
| O  | 橙  | 橙色 | `#FF8800` | Sb | 天蓝 | 天蓝色 | `#87CEEB` |
| Y  | 黄  | 黄色 | `#CCCC00` | Lg | 浅绿 | 浅绿色 | `#90EE90` |
| V  | 紫  | 紫色 | `#9932CC` | Gr | 灰  | 灰色  | `#888888` |
| L  | 蓝  | 蓝色 | `#0033CC` | Br | 棕  | 棕色  | `#8B4513` |
| W  | 白  | 白色 | `#CCCCCC` | —  | —  | —   | —         |

双色 `/` 前后为外层/内层（中文标注 `"外层/内层"`，如 `"粉色/蓝色 0.35"`）；未知→`#333333`。

# 生成流程

> **先看参考图**：对照「参考图（视觉基准，必须参考）」一节。若模型有视觉能力，先读取 `references/reference_circuit_diagram.png`，
> 再按本流程逐阶段生成；最终渲染效果需与参考图一致。

## 阶段零：模块拆分

- 输入已按「节点列表 + 导线列表」组织，无需再从导线中收集节点；模块分组依据节点 id 前缀（字母部分，如 `IC`、`D`）或对接插件标识
- 模块内独立分类、定位；模块间通过对接插件/绞接点衔接
- 合并后纵向排列：模块从上到下依次布局

## 阶段一：节点列表

### 普通节点（type = "component"）

输入 nodes 中每个 `component` 直接映射为一个 `circuit-component`（如遇重复 id 则合并）。端口**按 pinNo 去重**。shape=
`circuit-component`。

```
id: <id>, label: <name>, 编号标注在节点左侧
```

### 部分节点（type = "partial_component"）

孔位未标全的节点。输入 nodes 中每个 `partial_component` 直接映射为一个 `circuit-component-incomplete`（如遇重复 id 则合并）。
**外观与普通节点完全一致**，仅右边框渲染为 S 型断裂虚线，用于提示该节点孔位信息不全；**不得**改画成其它图形或加额外标记。
端口与 `circuit-component` 一致（top/bottom），端口**按 pinNo 去重**；布局规则同普通节点。

```
id: <id>, label: <name>, shape: circuit-component-incomplete, 编号标注在节点左侧
```

### 接地节点（type = "ground"）

输入 nodes 中每个 `ground` 直接映射为一个 `circuit-ground`（如遇重复 id 则合并）。端口与 `circuit-component`一致（top/bottom）。
接地节点统一排在**底部接地电路区**。
**名称含「搭铁」的节点（即使 type=component）一律按接地处理。**

```
id: <id>, label: <name>
```

### 对接插件（type = "plugin"）

**按物理 pin 归并，不按 pinNo**（2026-09-17 修订，强制）：
拆桩的判据是端点的 `pin`（物理针脚，也正是 nodeNo 末尾那段，如 `CN08《IP69-26` 的 `26`），
**不能用 `pinNo`** —— `pinNo` 是按**侧**命名的针脚名（A 侧 `CN08-26`、B 侧 `IP69-26`）。
用 pinNo 分组时，同一个物理针脚的两根导线会被算成 2 个不同 pin，拆成两个互不相连的桩
（用户反馈「一个针脚变成两个桩」）。按 pin 分组后一个 nodeNo 只对应一个键 → 不拆，两侧导线
都挂到同一个桩上，桩本身就成为**连接上下**的连接桩（上侧接 A 侧导线、下侧接 B 侧导线，2 个端口）。
只有同一 nodeNo 上确实出现**多个不同 pin** 时才拆成 `_1.._N`。

**输入已按 pin 拆分**：每个 `plugin` 节点直接映射为一个 `circuit-terminal`。
id 沿用输入 id（如 `IC90M_IC90F_1`），label=pinNo（从 wires 端点获取；同一 id 出现多个 pinNo 时取首个非空值）。

```
id: <输入id>, label: <pinNo>
```

插件标识 = id 去掉末尾 pin 段（如 `IC90M_IC90F`），位于接插件**左侧左对齐**。**连接桩必须位于对接插件顶端和底端，且必须标明
pinNo（强制要求）**。同一 pin 连接桩上的端口**不去重**——每根导线独占端口 `pinNo_N`。**同一插件标识的所有连接桩（pin）必须垂直
聚拢为一组（间距 120px），组内按 pin 数字升序连续排列，不得与其它元素交错**。

### 绞接点（type = "hinge"）

每条独立，不合并。shape=`circle`，20×20，无端口。
id 格式：`<输入id>_<序号>`。**拆分判断（强制，2026-09-17 修订）**：两个条件同时满足才拆 ——
（a）挂在**同一绞接点上的导线数 > 3 根**（按 wires 的 source/target 端点统计，一根线两端同指该点只计一次）；
（b）该绞接点端点上出现过 **≥2 个不同 pin**（只有 1 个 pin 或全部没带 pin 时无法按 pin 落位）。
不满足则保持**单个圆点**、不拆分。满足时每个 pin 一个圆点（`SP_X_1`、`SP_X_2`…，按 pin 升序编号），
**pin 相同的多根导线共用同一个圆点**（物理上是同一个铰接点），没带 pin 的导线落到第一个实例上。
**同一原始绞接点拆出的多个圆点必须同一行水平排列，按 pin 升序从左到右，圆点旁标注原编号。**
圆点之间的水平净间距按编号文字宽度撑开（`偏移 22px + 编号宽 + 留白 6px`，下限 48px）——
固定 48px 时 `SP_DTIP02A1` 这类长编号会被下一个圆点压住（2026-09-17 用户反馈）。
实例之间按序号用实线依次串联（`SP_X_1 → SP_X_2 → …`）——串联线因此是一段短横线（参考图样式）。
**若输入 nodes 缺失该绞接点（wires 已引用），按「输入规则 1」补建后仍按上述规则拆分。**

```
id: <输入id>_<序号>
```

### 保险丝盒（`fuse_box`）

保险丝盒作为**后端返回的独立框架节点**，前端仅按灰底长方形渲染，**不在前端自动包裹/围住其它节点**；是否框住保险丝/继电器等由人工后期调整。

- 当图中存在保险丝/继电器（电源电路）时，输出一个 `fuse_box` 节点：
    - `shape`：`fuse_box`
    - `label`：`保险丝盒`
    - `id`：唯一（如 `FB`、`FUSEBOX` 或按序号生成）
    - 位置由模型给出，作为可人工拖拽/缩放的框架；**不要**为它计算包围盒去包裹其它节点
- 保险盒（`type: fuse`）**保持 `fuse_box` 形状，不再降级为 `circuit-component`**；与普通元件一样在导线端点处挂载端口
  （`IP79-1`/`IP79-2` 这类针脚），端口分组同样只允许 top/bottom。尺寸为基线 200×120，不参与自适应撑宽。

### 端口定义

`circuit-component`、`circuit-terminal` 和 `circuit-ground` 端口统一 top/bottom；`ports.groups` 由前端模板提供，AI **不得输出
**。

对接插件（`circuit-terminal`）的连接桩（pin）**必须**位于**顶端（top）和底端（bottom）**，每个连接桩上**必须**标注对应
pinNo（强制要求，pinNo 为节点 label）。
端口条目 id 中的 pinNo 若为空，用对应 pin 代替。

**针脚定义（`definition`）**按导线的端点分别赋值，原样写入对应端口条目（`ports.items[].definition`）。

- 起点端口使用 `source.definition`，终点端口使用 `target.definition`，两端允许不同。
- 端口功能必须与该端原始节点和物理针脚匹配得到的输入定义相同。
- 端点 definition 字段缺失或为 null 时使用历史 `lineAttribute.definition`，端点显式为空字符串时保留为空。
- `definition` 为空时连接桩只显示 pinNo，边标签仅放线色和线径。

**端口引用（强制）**：`edges[].source.port` / `edges[].target.port` 必须等于该端点节点 `ports.items[].id` 的原始值（不是
`group` 名），前端据此把导线与连接桩绑定，并把 `definition` 显示在正确的连接桩上。

AI 输出只含端口条目（对接插件/端子，每根导线独占端口）：

```json
{
  "ports": {
    "items": [
      {
        "id": "<pinNo>_N",
        "group": "top",
        "definition": "<该连接桩对应的 source.definition>"
      },
      {
        "id": "<pinNo>_N",
        "group": "bottom",
        "definition": "<该连接桩对应的 target.definition>"
      }
    ]
  }
}
```

普通节点/接地节点：

```json
{
  "ports": {
    "items": [
      {
        "id": "<pinNo>",
        "group": "top",
        "definition": "<该连接桩对应的 source.definition>"
      },
      {
        "id": "<pinNo>",
        "group": "bottom",
        "definition": "<该连接桩对应的 target.definition>"
      }
    ]
  }
}
```

## 阶段二：节点位置

- **纵向排版**：从上到下排列，起始(50,50)，行间距≥220px，列间距≥140px
- 节点位置统一输出为 `"position": { "x": <数字>, "y": <数字> }`，禁止使用顶层 `x`/`y`
- 顺序：电源/保险丝/继电器（顶部）→ 控制器/信号（中部）→ 接地（底部）
- 对接插件按插件标识（id 去掉末尾 pin 段）拆成独立连接桩，**不聚拢**——每个桩独立参与分层与重心排序，
  贴到它那根导线的端点旁（2026-09-17 起；聚拢成列会把画布拉成上千 px 的天梯，把设备挤到图底）
- 绞接点放关联节点附近，偏移 60-100px；同一 nodeNo 拆分出的多个圆点必须**同一行横排**（间距按编号宽度撑开，下限 48px）
- **同类元素水平对齐**：同列的对接插件/节点/继电器 y 一致；线色标注行一致

## 阶段三：边

### 单色线

```json
{
  "source": {
    "cell": "<id>",
    "port": "<port>"
  },
  "target": {
    "cell": "<id>",
    "port": "<port>"
  },
  "labels": [
    {
      "attrs": {
        "label": {
          "text": "<中文线色> <area>"
        }
      },
      "position": 0.5
    }
  ],
  "attrs": {
    "line": {
      "targetMarker": null,
      "stroke": "<CSS>",
      "strokeWidth": 3
    }
  }
}
```

### 双色线（输出 2 条边）

主边 — 外层色，有 label：

```json
{
  "source": {
    "cell": "<id>",
    "port": "<port>"
  },
  "target": {
    "cell": "<id>",
    "port": "<port>"
  },
  "labels": [
    {
      "attrs": {
        "label": {
          "text": "<外层中文>/<内层中文> <area>"
        }
      },
      "position": 0.5
    }
  ],
  "attrs": {
    "line": {
      "targetMarker": null,
      "stroke": "<外层CSS>",
      "strokeWidth": 3
    }
  }
}
```

副边 — 内层色，无 label（与主边同为直角折线，不输出 connector）：

```json
{
  "source": {
    "cell": "<id>",
    "port": "<port>"
  },
  "target": {
    "cell": "<id>",
    "port": "<port>"
  },
  "attrs": {
    "line": {
      "targetMarker": null,
      "stroke": "<内层CSS>",
      "strokeWidth": 0.8
    }
  }
}
```

**导线颜色规则（必须遵守）**：

- 线色编码 → 中文/CSS 按上方 **线色映射表**（`L`→蓝色 `#0033CC`，`Y`→黄色 `#CCCC00`，`P`→粉色 `#FF69B4`…）
- 双色编码 `外层/内层`（如 `P/L`）：外层=主边 stroke（strokeWidth 3），内层=副边 stroke（strokeWidth 0.8）
- 未知编码 → `#333333`
- 所有导线 `targetMarker` 一律 `null`（无箭头）
- 中文标签格式：单色 `<中文> <area>`（如 `蓝色 0.35`），双色 `<外层中文>/<内层中文> <area>`（如 `粉色/蓝色 0.35`）

### 绞接点边（绞接点侧不指定 port）

```json
{
  "source": {
    "cell": "<绞接点id>"
  },
  "target": {
    "cell": "<节点id>",
    "port": "<port>"
  }
}
```

### 绞接点互连（同一绞接点 id 依次串联，实线）

线宽 **0.8**（2026-10-10 起与双色线内径一致）：细线，观感上不抢真实导线。
可见性不靠加粗 —— 前端会把这条边抬到最顶层（`toFront()` 抬 zIndex）保证叠加后仍可辨认。
颜色保持灰色 `#999999`，与彩色实际导线区分。

```json
{
  "source": {
    "cell": "<id1>"
  },
  "target": {
    "cell": "<id2>"
  },
  "attrs": {
    "line": {
      "targetMarker": null,
      "stroke": "#999999",
      "strokeWidth": 0.8
    }
  }
}
```

## 阶段四：端口取反

涉及对接插件的边：source 与 target 的 group 必须相反（top↔bottom），不符合则交换两端 group。

# 自检

1. 纵向排版：整图从上到下，无横向散排
2. 同类元素对齐：对接插件/节点/继电器 y 对齐，线色标注行一致
3. 相连端口 x 一致（垂直线）或 y 一致（水平线）
4. 端口方向 top↔bottom 垂直相对
5. 对接插件已按插件标识（id 去掉末尾 pin 段）分组聚拢，组内按 pin 升序且无其它元素插入
6. **（强制）逐一对每个 `plugin`/`circuit-terminal` 节点校验：所有连接桩均位于 top/bottom，且每个连接桩均已标明
   pinNo；发现不合格立即修正**
7. 节点间距≥180px，无重叠
8. 连线无交叉
9. 布局紧凑
10. **导线样式由后端完整输出（attrs/labels/connector）；双色线输出主边+副边两条边；所有导线无箭头（targetMarker=null）；节点不含
    width/height/attrs/ports.groups/端口文字**
11. **绞接点导线数 > 3 且 pin ≥ 2 时已按 pin 拆分为多个并依次实线串联；pin 相同的导线共用同一个圆点；同编号圆点同一行横排
    （间距按编号宽度撑开、下限 48px）、圆点旁标原编号；绞接点均无端口、尺寸 20×20**
12. **（强制）对照参考图 `references/reference_circuit_diagram.png`**：生成的 JSON 经前端渲染后应为「顶部电源/保险丝盒 →
    中部信号与对接插件 → 底部接地」
    的纵向布局；线色为中文标注、无线头、白底、布局紧凑；若风格或结构与参考图不一致，立即修正
13. **端口功能标注**使用对应的 `source.definition` 或 `target.definition`，两端允许不同。
    定义缺失或为空时保留为空并正常生成电路，已有定义完整写入对应端口，边标签仅显示线色和线径。
14. **（强制）节点类型映射完整**：输入的 6 种 type（`component`/`partial_component`/`plugin`/`hinge`/`ground`/`fuse`）全部正确映射，
    其中 `partial_component` 输出为 `circuit-component-incomplete`（140×100，端口 top/bottom）；不得出现未映射或自造的 type

# 边界

`{"nodes":[],"wires":[]}`→`{"nodes":[],"edges":[]}`；颜色未知→`#333333`；同一节点自环→自环边；绞接点<2→跳过互连
