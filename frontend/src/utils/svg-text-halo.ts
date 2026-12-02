/**
 * 导出 SVG 时的「文本白色描边光晕」清理工具。
 *
 * 背景：画布上端口针脚号 / 针脚定义 / 绞接点编号等文本，为了压住同层元素（如端口圆点）
 * 使用了白描边 + `paint-order: stroke`（先画描边、再画填充）。X6 会把这些样式同时写成
 * **属性**（`stroke="#ffffff"`、`paint-order="stroke"`）和内联 **style**（`stroke: rgb(...)`），
 * 导出工具 `svg-export.ts` 又会把计算样式内联固化进文件。
 *
 * 问题：`paint-order` 是较新的 SVG2 属性，很多查看器（WPS / Illustrator / 照片 等）不支持它。
 * 不支持时白描边会画在填充之上，把 9px 的黑字完全盖住，只剩白色糊块。
 *
 * 方案：仅针对导出产物，把所有 text / tspan 的描边相关样式显式清成 `stroke: none`，
 * 使文字在任何查看器里都只按填充色（黑色）渲染。**绝不触碰图形元素**（rect / path / circle /
 * line 等）的 stroke —— 那是元件框边线、导线等必需外观。
 *
 * 本文件刻意不 import 任何模块（无 `@/` 别名、无 `@antv/x6`），因而可以被 node 脚本直接加载
 * 做离线验证（见 `stripTextHaloInMarkup`）。
 */

/** 需要从 text / tspan 上移除的描边相关属性名（不含 `stroke` 本身，它需显式置 none） */
const HALO_ATTR_NAMES = [
  'paint-order',
  'stroke-width',
  'stroke-opacity',
  'stroke-linejoin',
  'stroke-linecap',
  'stroke-dasharray',
  'stroke-dashoffset',
  'stroke-miterlimit',
] as const

/** 需要从 text / tspan 上移除的内联 style 属性名（含 `stroke`，随后显式写回 none） */
const HALO_STYLE_PROPS = ['paint-order', 'stroke', ...HALO_ATTR_NAMES] as const

/** 内联 style 中需要删除的声明集合（快速查表） */
const STYLE_DROP_SET = new Set<string>(HALO_STYLE_PROPS)

/**
 * 清洗单个 text / tspan 开始标签的内容：删除描边相关属性，并把 `stroke` 显式置为 `none`。
 *
 * 语义与 DOM 版 `stripTextHalo` 对齐：都是**无条件**保证标签带 `stroke: none`
 * （有 stroke 属性则改写、没有则追加），从而让字符串版能真实代表生产行为。
 *
 * @param tagName 原始标签名（保留大小写）
 * @param attrs 原始标签名之后的属性串（含前导空格）
 * @param selfClose 自闭合斜杠（`/` 或空串），原样保留在标签尾部
 * @returns 清洗后的完整开始标签
 */
function cleanTextStartTag(tagName: string, attrs: string, selfClose: string): string {
  let out = attrs

  // 1. 属性形式：删除 paint-order / stroke-width / stroke-linejoin 等
  for (const name of HALO_ATTR_NAMES) {
    const re = new RegExp(`\\s${name}\\s*=\\s*("[^"]*"|'[^']*'|[^\\s>]+)`, 'gi')
    out = out.replace(re, '')
  }

  // 2. 属性形式 stroke：无条件确保为 none —— 有则改写、无则追加。
  //    与 DOM 版 stripTextHalo 的无条件 setAttribute('stroke','none') 语义一致。
  if (/\sstroke\s*=/i.test(out)) {
    out = out.replace(/\sstroke\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/i, ' stroke="none"')
  } else {
    out += ' stroke="none"'
  }

  // 3. 内联 style 形式：清理 style="..." 内部的描边声明
  out = out.replace(/\sstyle\s*=\s*("[^"]*"|'[^']*')/i, (_match, quoted: string) => {
    const quote = quoted.charAt(0)
    const body = quoted.slice(1, -1)
    return ` style=${quote}${cleanStyleDecls(body)}${quote}`
  })

  // 4. 还原自闭合斜杠，避免把 `<text ... />` 误改成非自闭合的 `<text ...>`
  return `<${tagName}${out}${selfClose}>`
}

/**
 * 清洗内联 style 字符串：删除 paint-order 与所有 stroke-* 声明，并显式写入 `stroke: none`。
 *
 * @param style 原始 style 内容（不含外层引号）
 * @returns 清洗后的 style 内容（以 `;` 结尾）
 */
function cleanStyleDecls(style: string): string {
  const kept: string[] = []
  for (const raw of style.split(';')) {
    const decl = raw.trim()
    if (!decl) continue
    const idx = decl.indexOf(':')
    if (idx < 0) continue
    const prop = decl.slice(0, idx).trim().toLowerCase()
    // stroke 与 stroke-* / paint-order 一律丢弃，其余保留
    if (STYLE_DROP_SET.has(prop)) continue
    kept.push(decl)
  }
  // 显式写入 stroke: none —— 内联 style 优先级高于属性，能真正压住白色描边
  kept.unshift('stroke: none')
  return `${kept.join('; ')};`
}

/**
 * 匹配 text / tspan 开始标签（不匹配 textPath：`\b` 保证 `text` 后不能紧跟字母）。
 *
 * 属性串用 `"[^"]*" | '[^']*' | [^>"']` 交替，能正确处理属性值中出现的 `>`（如 data URL），
 * 且不会跨越标签边界；第三个捕获组单独取出自闭合斜杠（`/`），保证 `<text ... />` 的结构完整。
 */
const TEXT_OPEN_TAG_RE = /<(text|tspan)\b((?:"[^"]*"|'[^']*'|[^>"'])*?)(\/?)>/gi

/**
 * 【字符串版】对已序列化的 SVG 文本做描边光晕清理，供 node 脚本离线验证。
 *
 * 只作用于 `text` / `tspan` 开始标签，不会误伤 `rect` / `path` / `circle` / `line` 等
 * 图形元素的描边。
 *
 * @param svg SVG 序列化文本
 * @returns 清理后的 SVG 文本
 */
export function stripTextHaloInMarkup(svg: string): string {
  return svg.replace(TEXT_OPEN_TAG_RE, (_match, tagName: string, attrs: string, selfClose: string) =>
    cleanTextStartTag(tagName, attrs, selfClose),
  )
}

/**
 * 【DOM 版】遍历 root 内所有 text / tspan，显式把 stroke 置为 `none`，并移除描边相关样式。
 *
 * 为什么必须「显式设 stroke: none」而不是只跳过内联：X6 把描边写成**属性**
 * （`stroke="#ffffff"`），删除 inline style 并不会去掉属性；而 inline style 优先级高于属性，
 * 因此必须同时清掉属性并把 style 写成 none，才能真正让黑色填充不被白描边覆盖。
 *
 * @param root 需要清理的 DOM 子树根节点（如克隆出来的 `<svg>`）
 */
export function stripTextHalo(root: ParentNode): void {
  const texts = root.querySelectorAll<SVGElement>('text, tspan')
  texts.forEach((el) => {
    // 1. 清除 inline style 中的描边声明（X6 会把计算样式内联固化）
    for (const prop of HALO_STYLE_PROPS) {
      try {
        el.style.removeProperty(prop)
      } catch {
        // 个别只读 / 非法属性忽略
      }
    }
    // 2. 清除元素属性形式的描边声明
    for (const name of HALO_ATTR_NAMES) {
      el.removeAttribute(name)
    }
    // 3. 显式把 stroke 置为 none：属性 + inline style 双写，确保任何查看器都不再描边
    el.setAttribute('stroke', 'none')
    el.style.setProperty('stroke', 'none')
  })
}
