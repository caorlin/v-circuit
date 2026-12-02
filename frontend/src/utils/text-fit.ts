/**
 * 文本截断/测宽的**共用实现** —— 画布（HTML 文本）与 SVG 导出（`<text>`）必须用同一份，
 * 否则「同一个超长名，画布与导出可见文字不同」的口径分裂会反复出现。
 *
 * 估算口径（与导出原实现一致，勿单独改动某一侧）：CJK（charCode > 255）按 1 个字号宽，
 * 其余按 0.62 个字号宽。此估算对拉丁字符偏保守（不低于真实宽度），因此按它截断的文本
 * 在浏览器里一定不会超出给定宽度 —— 画布据此预截断后无需再依赖 CSS `ellipsis`。
 */

/** 估算文本像素宽（CJK 全角、其余 0.62 倍字号） */
export function textWidth(text: string, fontSize: number): number {
  let width = 0
  for (let i = 0; i < text.length; i += 1) {
    width += text.charCodeAt(i) > 255 ? fontSize : fontSize * 0.62
  }
  return width
}

/** 按估算宽度截断文本（超出部分以 `…` 结尾；未超出则原样返回） */
export function fitText(text: string, fontSize: number, maxWidth: number): string {
  if (!text) return ''
  let width = 0
  let cut = text.length
  for (let i = 0; i < text.length; i += 1) {
    width += text.charCodeAt(i) > 255 ? fontSize : fontSize * 0.62
    if (width > maxWidth) {
      cut = i
      break
    }
  }
  return cut < text.length ? `${text.slice(0, Math.max(0, cut - 1))}…` : text
}

/**
 * 画在符号**外侧**（节点框之外）的文本的统一像素预算 —— 画布组件与 SVG 导出**共用同一份口径**。
 *
 * 外侧文本（对接插件标识、元件插头编号、至CAN/至LIN 说明文字…）不占符号内部空间，不会挤压图元，
 * 但仍需一个统一上限：否则一个超长名会把导出图的两侧留白（`vueNodeRightOverflow` /
 * `vueNodeLeftOverflow`）撑得极大。
 *
 * 取值 **200px**：沿用导出侧原有的最保守预算（元件插头 `fitText(..., 200)`），
 * 约 20 个中文字 / 32 个拉丁字 —— 足以容纳任何真实编号（`CN04-1` / `FB40-122` / `CN08《IP69`
 * / `至CAN系统原理图`），正常长度名不会触发截断。原先至CAN/至LIN 的 240px 一并收敛到 200px，
 * 以做到「外侧文本只有一个预算」。
 */
export const OUTSIDE_LABEL_MAX_WIDTH = 200

/**
 * 外侧文本的**最终可见值**（画布组件与 `svg-export.ts` 的所有「外侧文本」分支都调它）：
 * 先用各符号的判据函数（`elementPlugCodeOf` / `jumpCanLabel` / `jumpLinLabel` /
 * `pluginDisplayLines` 拆出的每行）算出要画的文字，再按 {@link OUTSIDE_LABEL_MAX_WIDTH} 截断。
 * 判据逻辑不在此处（各符号各司其职），这里只统一**渲染时的截断**。
 */
export function outsideLabelText(text: string, fontSize: number): string {
  return fitText(text, fontSize, OUTSIDE_LABEL_MAX_WIDTH)
}
