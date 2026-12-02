/**
 * 对接插件的显示标识 —— 画布 `TerminalNode.vue` 与导出 `svg-export.ts` 共用同一份判据。
 *
 * <p>后端会把「一个插件对」按 pin 拆成多个独立连接桩，节点 id 形如 `CN08《IP69-26_2`：
 * <ul>
 *   <li>`_2` 是拆分后缀（保证 id 唯一），不属于插件名；</li>
 *   <li>`CN08《IP69` 是插件对名称，由后端 `connector_a + connector_symbol + connector_b` 拼成，
 *       即「CN08 侧对接 IP69 侧」；</li>
 *   <li>`-26` 是该侧针脚号。</li>
 * </ul>
 *
 * <p>约定的显示形态是**两行**：`CN08` / `IP69`，**不显示针脚号** ——
 * 同一插件对拆出的多个桩显示完全一致，靠导线位置区分是哪个桩。
 */

/** 去掉末尾拆分后缀（`_2`）与历史格式的 pin 段（`_pin_2`） */
function stripSuffix(rawId: string): string {
  return rawId.replace(/[_-]?pin[\w-]*$/i, '').replace(/_\d+$/, '')
}

/**
 * 插件对名称 → 逐行文本（通常两行）。
 *
 * <p>只识别「插件对」形态（含分隔符 `《` / `<`，如 `CN08《IP69-26_2`）；
 * 否则返回**空数组**（不显示任何标识）。这样前端手工新增的对接插件
 * （id 形如 `circuit-terminal-1791787113248`）不会把自动生成的 id 当成插件名画出来 ——
 * 手工新增时本就没有插件编号，等落库/后端下发带 `A《B` 的 id 后再显示。
 */
export function pluginCodeLines(rawId: unknown): string[] {
  const raw = String(rawId ?? '').trim()
  if (!raw) return []
  const base = stripSuffix(raw)
  // 无插件对分隔符 → 不是插件对，不显示（区分「手工新增的占位 id」与「后端下发的真实插件对」）
  if (!/[《<]/.test(base)) return []
  // 插件对分隔符是中书名号（`CN08《IP69`），兼容写成 `<` / `>` 的数据
  const parts = base
    .split(/[《<]/)
    .map((part) => part.replace(/[》>]/g, '').trim())
    .filter(Boolean)
  if (parts.length < 2) return [base]
  const head = parts[0] ?? ''
  // 末段可能仍带着该侧针脚号（`IP69-26`），显示时去掉
  const tail = (parts[parts.length - 1] ?? '').replace(/[-_]\d+$/, '').trim()
  if (!head) return [base]
  return tail ? [head, tail] : [head]
}

/** 单行形式的插件标识（用于 title 提示等无法换行的地方） */
export function pluginCodeText(rawId: unknown): string {
  return pluginCodeLines(rawId).join(' / ')
}

/** 名称拆行：空白 / 插件对分隔符都算分隔，`CN08 IP69` 与 `CN08《IP69` 都拆成两行 */
function splitPluginName(name: string): string[] {
  return name
    .split(/[\s《<]+/)
    .map((part) => part.replace(/[》>]/g, '').trim())
    .filter(Boolean)
}

/**
 * 自动生成的占位 id（调色板新增节点 `placePaletteNode` 的 `shape-Date.now()` 形态，
 * 如 `circuit-terminal-1791787113248`）——不是名称，不显示。
 *
 * 正则：`^[a-z0-9_-]+-\d{10,}$`（`i`）。
 * · 字符集 `[a-z0-9_-]` 覆盖 `placePaletteNode` 实际可能产生的 shape 名 —— 除小写字母/连字符外，
 *   还含**数字与下划线**（`fuse_10a`、`fuse_7_5a` 等，旧写 `[a-z-]` 会漏掉它们）；
 * · 末尾 `-\d{10,}` 是「`-` + 毫秒时间戳」的判据，**必须保留**（不可放松成任意数字结尾，
 *   否则 `FB40-122`、`87a-1`、`EN36-2` 这类真实编号会被误判成占位 id）。
 */
const PLACEHOLDER_ID_RE = /^[a-z0-9_-]+-\d{10,}$/i

/**
 * 是否为「调色板新增节点」自动生成的**占位 id**（`placePaletteNode` 的 `shape-Date.now()` 形态）。
 * 抽成导出函数供多条显示链路共用（对接插件 / 保险丝 / 继电器 / 搭铁），避免各写一份正则再次漂移。
 * 注意：它只判定 id 形态，不涉及具体节点类型。
 */
export function isPlaceholderNodeId(id: unknown): boolean {
  return PLACEHOLDER_ID_RE.test(String(id ?? '').trim())
}

/**
 * 「名称」是否是一个**真实器件名** —— 各节点显示链路的统一口径：
 * 非空、不等于节点 id（加载链路在无名称时会把 id 兜底写进 name/label）、且不是调色板占位 id。
 *
 * <p>判为 `false` 时：保险丝不画编号容量、继电器回落「继电器」、搭铁回落「GND」。
 * 对接插件的回退更细（名称无效时才按 id 解析插件对，见 {@link pluginDisplayLines}），
 * 但「名称是否有效」这一步与这里同源。
 *
 * @param rawName 待判定的名称（节点 data 的 name / label）
 * @param nodeId  节点 id（用于识别「名称就是自动 id」）
 */
export function isRealNodeName(rawName: unknown, nodeId: unknown): boolean {
  const name = String(rawName ?? '').trim()
  if (!name) return false
  const id = String(nodeId ?? '').trim()
  if (id && name === id) return false
  return !isPlaceholderNodeId(name)
}

/**
 * 对接插件标识（**名称优先**）—— 画布 `TerminalNode.vue` 与导出 `svg-export.ts` 共用。
 *
 * <p>名称真源是**节点名称**（属性面板「名称」/ 后端 {@code nodes[].label}，如 {@code CN08 IP69}）：
 * 直接取 {@code label | name} 并按空白/分隔符拆行，**不再从节点 id 里解析** ——
 * 属性面板改名后画布即时同步，也不会把 `circuit-terminal-<时间戳>` 这类自动 id 当名称画出来。
 *
 * <p>回退顺序：名称 → 名称缺失时才按 id 解析（兼容历史存图里只有 id 的插件对）。
 * 两者都没有时返回空数组（不显示任何标识）。
 *
 * @param data 节点数据（至少含 `id` / `label` / `name` 之一）
 */
export function pluginDisplayLines(data: unknown): string[] {
  const d = (data && typeof data === 'object' ? data : {}) as Record<string, unknown>
  const id = String(d.id ?? '').trim()
  const rawName = String(d.label ?? d.name ?? '').trim()
  // 名称无效（空 / 就是节点 id / 调色板占位 id）→ 视为「无名称」，回退按 id 解析插件对
  const name = isRealNodeName(rawName, id) ? rawName : ''
  if (name) return splitPluginName(name)
  return pluginCodeLines(id)
}

/** {@link pluginDisplayLines} 的单行形式（title 提示用） */
export function pluginDisplayText(data: unknown): string {
  return pluginDisplayLines(data).join(' / ')
}
