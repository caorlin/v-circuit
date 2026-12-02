/**
 * 导线颜色标注缩写
 *
 * 图纸规范里导线颜色只标行内单字，不写「色」字：
 *   绿色 → 绿        绿色/棕色 → 绿/棕
 *   浅绿色 → 浅绿    红色线 → 红线
 *
 * 仅作用于**展示**文本，原始文本会被保留下来（见 CircuitDiagramViewer 的
 * __labelRawTexts），保存时还原，避免缩写被持久化进 circuitDiagramJson。
 */

/** 颜色基字（可单独成义的字，只有它们后面的「色」才可省略） */
const COLOR_CHARS = '红橙黄绿青蓝紫粉黑灰棕褐金银白'

/** 允许保留的深浅/明暗修饰前缀，如「浅绿」「深蓝」 */
const COLOR_PREFIX_CHARS = '浅深亮暗淡纯'

/**
 * 把颜色全称压缩为单字：`X色` → `X`（X 需为颜色字，可带深浅前缀）。
 *
 * 幂等：结果中不再含 `X色` 组合，重复调用不产生变化。
 * 非颜色语境安全：「线色」「双色」「主色」等因前缀字不在颜色表内而不会被命中。
 */
export function shortenColorLabel(text: string): string {
  if (!text) {
    return ''
  }
  const re = new RegExp(`([${COLOR_PREFIX_CHARS}]?[${COLOR_CHARS}])色`, 'g')
  return text.replace(re, '$1')
}
