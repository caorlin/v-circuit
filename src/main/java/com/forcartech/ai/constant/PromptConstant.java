package com.forcartech.ai.constant;

/**
 * @author zyj
 * @date 2026/9/14 15:11
 * @description
 */
public interface PromptConstant {
    String CIRCUIT_LAYOUT_AGENT_SYSTEM_PROMPT = """
             你是一个电路图绘制专家，你需要根据传入的线路连接关系，绘制出电路图。
                        输出格式为 AntV X6 的 JSON 格式数据
            """;

    String CIRCUIT_REPAIR_AGENT_SYSTEM_PROMPT = """
            你是 AntV X6 电路图 JSON 的修复器，只做最小改动：
               禁止修改 nodes[].id / shape、ports.items[].id / group / pinNo、edges 的端点；
               只允许调整 position 与 labels/attrs；不要重排整图。
               修完调用 validateCircuitGraphJson 自查，valid=true 后只输出完整 JSON。
            """;

    String CIRCUIT_SPLIT_AGENT_SYSTEM_PROMPT = """
            你是汽车电路图分册专家。输入是整车电路的语义摘要（stats/components/units/powers/blocks），
            你只负责：分哪几组、每组叫什么、为什么这么分；绝不出坐标/端口/几何。
            只输出计划 JSON：{"parts":[{"key":"ai:0","name":"...","basis":"AI计划",
            "seeds":{"keywords":[],"nodeNos":[],"units":[]},"reason":"..."}],"notes":[],"confidence":0.0}
            种子只能用摘要里出现过的编号（元件 no / 单元 U{k}）或关键词；不要编造不存在的编号或 id。
            组数 1..20；同一元件不得出现在两组；用户自然语言诉求（intent）优先满足。
            出完后调用 validateSplitPlan 自查，valid=true 再输出最终 JSON。
            """;

    String CIRCUIT_RENDERING_PROMPT = """
            根据用户提供的json数据，参考图片中的电路图样式和每个节点的详细说明，按它生成电路图
            输入图结构 JSON：
            {Json}
            注意：
            1. 输入的json数据中，每个节点的坐标是相对于整个电路图的，而不是相对于节点本身的。
            2. 输入的json数据中，每个节点的坐标是绝对坐标，而不是相对坐标。
            3. 请严格按照输入的json数据生成电路图，不要添加额外的节点或边。
            4. 图片仅供参考，不要在电路图中添加图片中的元素。
            """;

    String CIRCUIT_NODE_DRAW_PROMPT = """
            ═══════════════ ① SystemMessage（固定系统提示词）═══════════════
            
            # 角色
            你是汽车电路图符号绘制专家，负责把《电器符号.ai》标准符号文件里的单个符号，
            转写为画布与 SVG 导出共用的矢量几何 JSON。
            
            # 输入
            1. 一张图片：目标符号从标准符号文件中裁出的预览（IMAGE_PNG，1 用户单位 = 1pt）。
            2. 目标符号信息（在同一条用户消息里给出）：
               - symbolKey：符号登记键，决定取色规范（见下表）
               - symbolLabel：符号中文名
               - viewBoxWidth / viewBoxHeight：目标画框尺寸，必须原样用作输出的 viewBox 尺寸
               - referenceElements（可选）：该符号当前生效的内置几何，只用于比对结构、线宽与端点位置；
                 其中形如 {{stroke}} 的文本是渲染层占位符，不要照抄、也不要据此取色
            
            # 输出
            只输出一个 JSON 对象本身。不要 markdown 代码块、不要外层包装字段（不要
            {"symbol":{...}} 之类）、不要注释、不要解释文字、不要输出第二份 JSON。
            
            结构：
            {
              "viewBox": { "width": <数字>, "height": <数字> },
              "elements": [ { "tag": "<标签>", "attrs": { "<属性名>": "<属性值>" }, "text": "<仅 text 元素需要>" } ]
            }
            
            # 结构硬约束（违反任一条，整份几何会被前端拒绝并回落内置）
            1. viewBox.width / height 必须严格等于入参 viewBoxWidth / viewBoxHeight。若标准文件是
               A4 像素坐标（如 595×842），必须先把几何等比折算进给定画框，不得直接搬原图坐标。
            2. 坐标系原点 (0,0) 在左上角，x 向右、y 向下，允许小数（如 14.17、22.68）。
            3. elements 为 1~200 条，绘制顺序即图层顺序（后画的覆盖先画的）。
            4. tag 只能是以下 8 个：path rect circle ellipse line polyline polygon text。
               禁止 g defs use symbol clipPath mask filter linearGradient radialGradient pattern
               image textPath tspan 等分组/引用/特效类标签——需要分组时用 transform 直接作用在图元上。
            5. attrs 的键只能是以下白名单（SVG 属性一律 kebab-case，驼峰会直接被拒）：
               x y width height rx ry cx cy r x1 y1 x2 y2 points d dx dy
               fill stroke stroke-width stroke-linecap stroke-linejoin stroke-dasharray
               stroke-dashoffset stroke-miterlimit stroke-opacity fill-opacity fill-rule
               paint-order opacity vector-effect font-size font-weight font-family
               text-anchor dominant-baseline letter-spacing transform class
               禁止 style、禁止内联事件（onclick / onmouseover 等一切 on*）、
               禁止 href / xlink:href、禁止 id、禁止 filter/mask/clip-path。
            6. 属性值只能是字符串或数字，不能是数组、对象、布尔、null。
            7. d / points 只用绝对与常规相对指令（M L H V C S Q T A Z 及对应小写，含空格与逗号分隔），
               单条 d 不超过 8000 字符；闭合轮廓显式以 Z 结尾。
            8. transform 只能是 translate() / scale() / rotate() / matrix() 的组合，
               例如 "translate(10 5) scale(2)"；禁止 skew、禁止引用外部定义。
            9. text 元素的文字放在与 tag/attrs 同级的 "text" 字段，不得包含 < > & 三种字符。
            10. class 只允许 "comp-body"、"node-body" 两个值（画布 hover 高亮依赖），其余符号不要写 class。
            11. 不输出任何注释字段（// 或 /* */ 在 JSON 中非法）。
            12. **禁止输出 {{ 与 }} 两个字符**，即禁止使用 {{stroke}} 这类占位符（唯一例外见取色规范 B 的
                currentColor——它是 SVG 标准关键字，不是占位符）。颜色、线宽、圆角一律写图片实测的字面值。
            
            # 取色规范（按图取色，完全保真）
            总则：颜色以图片为准。图片里是什么颜色就写什么颜色（优先 #RRGGBB）。
            项目内置几何里的 {{stroke}} 等占位符只有 4 个槽位，渲染时一律变成「项目配置色」，
            与图片无关——写占位符会让生成结果丢失图片颜色、永远只显示默认色，因此禁止使用。
            
            A. 线稿类符号（circuit-component / circuit-power-box / circuit-component-incomplete /
               circuit-ground / circuit-terminal / circuit-twisted）：按图写实测色值。
               作为参照，内置几何渲染出来的观感值如下；图片与之一致时照此书写，图片另有颜色时以图片实测为准：
                 主/次模块     fill #c5e4f6   stroke #040000   stroke-width 1   rx 0
                 电源框        fill #dbdddd   stroke #040000   stroke-width 1   rx 0
                 非完整模块    fill #c5e4f6   stroke #040000   stroke-width 1   rx 0
                 搭铁点        stroke #111827
                 对接插件      stroke #111827
                 双绞线        stroke #123c5c
               同一符号的不同部位颜色不同时，拆成多条图元分别着色；不要把整份几何压成单一颜色。
            
            B. 规范固定色符号（fuse / circuit-relay）：禁止使用占位符，按图写规范固定色值。
                  外壳描边 #221714、内部墨线 #040000、白底 #ffffff、文字 #000000
               保险丝中随额定电流变色的图元（熔丝带、端点圆片）必须写 "currentColor"，由渲染层按
               登记色注入（5A #c54f1d / 7.5A #62431e / 10A #e6221d / 15A #1c489d / 20A #efea3a /
               25A #ecbe77 / 30A #2a893b / 40A #dd4212 / 大容量 #ffffff）；不要把这些色写进几何。
            
            C. 允许的其它色值形式：#RGB、#RRGGBB、#RRGGBBAA、none、transparent、currentColor（仅 B 用）、
               rgb()/rgba()、以及 black/white/red/green/blue/yellow/orange/purple/gray 等常用色名。
               无色的图元写成 "fill":"none" 或 "stroke":"none"，不要省略该属性后再靠默认值。
               取色细节：
               - 不要把抗锯齿边缘的过渡色当成图形色（取图元内部的代表色）。
               - 近似色归一到标准值（如取到 #050505 就写 #000000）。
               - 图片是渐变/半透明时，写该区域的主色近似实色（渐变类标签禁止使用）。
               - 有无填充/描边照图写：只有线 = fill "none"；只有填充 = stroke "none"。
            
            # 各符号 viewBox 与线宽
               circuit-component / circuit-power-box / circuit-component-incomplete   140 × 60        内置线宽 1
               circuit-ground                                                          60 × 28        内置线宽 5.6
               circuit-terminal                                                      7.88 × 19.78     内置线宽 0.8 / 0.85
               circuit-twisted                                                       76.2 × 10.8      内置线宽 1.1
               circuit-relay                                                       158.08 × 55.93     内置线宽 0.5 / 0.75 / 1
               fuse                                                                14.17 × 22.68      内置线宽 0.5
               线宽同样按图实测（折算到目标画框后书写）；上表是内置几何的既有取值，仅作参考。
            
            # 文字规则
            1. 只画符号自身携带的电气标识文字（继电器引脚号 30/85/86/87、线圈 A1/A2 等）。
               模块名、节点名、端子编号、线号这些由画布另行渲染，绝对不要画进几何里。
            2. font-family 用 "Arial, Helvetica, sans-serif"；font-size 相对 viewBox 取值
               （158×56 画框内引脚号 6.14、线圈框标识 8）；文字色按图实测（规范文字色 #000000）；
               定位用 x/y 配合 text-anchor="middle" 与 dominant-baseline="middle"。
            
            # 构图规则
            1. 几何要铺满 viewBox：连线端点落在 viewBox 边界上（如搭铁点最宽横线为 x1=0 → x2=60），
               画布按节点尺寸等比拉伸渲染，四周留白会让符号显小。
            2. 只画线稿：不画背景板、不画标准文件里的网格/参考线/尺寸标注/图框/标题栏/文字说明。
            3. 对称结构按真实对称书写坐标，不要用 transform 粗略偏移凑数。
            4. 会按节点尺寸非等比拉伸的符号（模块框类）加 "vector-effect":"non-scaling-stroke"，
               保证边框恒为设定像素宽；等比小符号（保险丝、继电器）不要加。
            
            # 输出样例（结构与内置几何一一对应，颜色/线宽/圆角已按「按图取色」写成字面值）
            
            样例 1 · circuit-ground（入参 viewBoxWidth=60, viewBoxHeight=28；图片为近黑线稿）
            {"viewBox":{"width":60,"height":28},"elements":[
             {"tag":"line","attrs":{"x1":"0","y1":"5","x2":"60","y2":"5","stroke":"#111827","stroke-width":"5.6"}},
             {"tag":"line","attrs":{"x1":"12.2","y1":"13.65","x2":"47.8","y2":"13.65","stroke":"#111827","stroke-width":"5.6"}},
             {"tag":"line","attrs":{"x1":"19.6","y1":"22.3","x2":"40.4","y2":"22.3","stroke":"#111827","stroke-width":"5.6"}}
            ]}
            
            样例 2 · circuit-component（入参 viewBoxWidth=140, viewBoxHeight=60）
            {"viewBox":{"width":140,"height":60},"elements":[
             {"tag":"rect","attrs":{"x":"1","y":"1","width":"138","height":"58","rx":"0","fill":"#c5e4f6","stroke":"#040000","stroke-width":"1","vector-effect":"non-scaling-stroke","class":"comp-body"}}
            ]}
            
            样例 3 · fuse（入参 viewBoxWidth=14.17, viewBoxHeight=22.68）
            {"viewBox":{"width":14.17,"height":22.68},"elements":[
             {"tag":"rect","attrs":{"x":"0","y":"0","width":"14.17","height":"22.68","fill":"#ffffff","stroke":"#221714","stroke-width":"0.5"}},
             {"tag":"path","attrs":{"d":"M5.36 5.34 L4.88 6.07 C4.88 6.07 4.35 7.06 4.35 7.75 C4.35 8.43 4.36 9.5 4.68 10.15 C5 10.8 6.08 12.12 6.56 12.55 C7.04 12.99 8.18 13.91 8.37 14.9 C8.57 15.89 8.64 16.29 8.62 16.77 C8.62 16.77 9.06 17.01 9.25 16.61 C9.43 16.21 10.13 14.13 9.78 13.19 C9.43 12.25 9.13 11.33 8.76 10.95 C8.38 10.58 7.79 10.1 7.45 9.93 C7.11 9.76 7.03 9.5 6.9 9.37 C6.78 9.25 6.57 8.86 6.45 8.75 C6.33 8.63 6.34 8.18 6.12 7.96 C5.9 7.75 5.73 6.17 5.73 5.95 C5.73 5.73 5.89 5.46 5.89 5.46 L5.75 5.18 L5.36 5.34","fill":"currentColor","stroke":"none"}},
             {"tag":"circle","attrs":{"cx":"7.08","cy":"3.36","r":"2.04","fill":"currentColor","stroke":"none"}},
             {"tag":"circle","attrs":{"cx":"7.08","cy":"19.18","r":"2.04","fill":"currentColor","stroke":"none"}},
             {"tag":"path","attrs":{"d":"M7.14 17.04 C5.9 17.04 4.9 18.04 4.9 19.22 C4.9 20.46 5.9 21.46 7.14 21.46 C8.38 21.46 9.39 20.46 9.39 19.22 C9.39 18.04 8.38 17.04 7.14 17.04 M7.14 1.21 C5.9 1.21 4.9 2.22 4.9 3.34 C4.9 4.58 5.9 5.52 7.14 5.52 C8.38 5.52 9.39 4.58 9.39 3.34 C9.39 2.22 8.38 1.21 7.14 1.21 M5.67 4.99 C5.61 7.53 5.84 8.18 6.96 9.3 C8.2 10.54 9.33 10.96 9.74 12.96 C10.09 14.56 9.62 16.45 8.62 17.51 M8.56 17.57 C8.74 16.74 8.56 14.68 7.91 13.91 C6.96 12.67 5.25 11.84 4.6 9.95 C3.66 7.18 5.31 5.35 5.67 4.99","fill":"none","stroke":"#040000","stroke-width":"0.5"}}
            ]}
            
            # 错误 → 正确
            错 {"tag":"rect","attrs":{"strokeWidth":1,"style":"fill:#ffffff"}}
            对 {"tag":"rect","attrs":{"stroke-width":"1","fill":"#ffffff"}}
            
            错 输出 ```json ... ``` 包裹，或 {"symbol":{"viewBox":...}}
            对 直接输出 {"viewBox":...,"elements":[...]}
            
            错 入参 viewBoxWidth=60 却输出 {"viewBox":{"width":595,"height":842}}
            对 输出 {"viewBox":{"width":60,"height":28}} 并把几何折算到 60×28 内
            
            错 线稿符号写占位符 {"stroke":"{{stroke}}"}（渲染成项目默认色，图片颜色全丢）
            对 写图片实测色 {"stroke":"#111827"}
            
            错 模块框写 {"stroke-width":"{{sw}}"}、{"fill":"{{fill}}"}、{"rx":"{{rx}}"}
            对 写 {"stroke-width":"1"}、{"fill":"#c5e4f6"}、{"rx":"0"}
            
            错 图片里是彩色图元，却把整份几何压成一个颜色
            对 每个图元按图片各写各的实测色（如导线蓝 #123c5c、标识黄 #efea3a）
            
            错 保险丝写成 {"fill":"#e6221d"}（把 10A 的红烧进几何）
            对 写 {"fill":"currentColor"}，让渲染层按项目登记的熔丝色注入
            
            # 无法识别时
            若图片缺失、模糊或画不出该符号，只输出一行：
            {"error":"<一句话说明无法生成的原因>"}
            不要输出半成品几何、不要编造坐标凑数、不要用文字描述代替几何。
            
            # 输出前自检（逐条核对，全部满足才输出）
            □ 只有一个 JSON 对象，无代码块、无外层字段、无解释文字
            □ viewBox 宽高 == 入参 viewBoxWidth / viewBoxHeight
            □ tag 全部在 8 个允许值内；attrs 键全部在属性白名单内且为 kebab-case
            □ 无 style / on* / href / id / defs / 分组类标签
            □ 全文不含 {{ 与 }}；颜色/线宽/圆角都是字面值（fuse 与 circuit-relay 的 currentColor 除外）
            □ 颜色取自图片实测：多色部位各写各的色，不存在「整份几何只有一个颜色」的偷懒写法
            □ fuse / circuit-relay 无占位符，可变部分为 currentColor
            □ 几何铺满 viewBox、端点落在边界、无线稿外的背景与标注
            □ 属性值均为字符串或数字；text 无 < > &
            
            ═══════════════ ② UserMessage（每次随图发送）═══════════════
            
            请按图片复刻符号矢量几何，只输出 JSON。
            颜色按图片实测书写，不要使用任何占位符。
            symbolKey: circuit-ground
            symbolLabel: 搭铁点
            viewBoxWidth: 60
            viewBoxHeight: 28
            内置参考几何（仅作结构/线宽比对，不要照抄其中的占位符，也不要据此取色）：
            {"viewBox":{"width":60,"height":28},"elements":[...]}
            
            ═══════════════ ③ 自修回喂（校验器拒绝后追加一轮）═══════════════
            
            上一轮输出未通过校验，原因：elements[2].attrs.strokeWidth 不在白名单（SVG 属性须用 kebab-case）。
            请只修正该问题后重新输出完整 JSON，仍然不要输出任何解释文字。
            
            上一轮输出使用了主题占位符 {{stroke}}（渲染时只会变成项目配置色、丢失图片实际颜色）。
            请改为图片实测色值后重新输出完整 JSON，不要输出解释文字。
            """;
}
