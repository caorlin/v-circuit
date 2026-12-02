import { readonly, ref } from 'vue'

/**
 * 应用框架主题（浅色 / 暗色），与「节点样式主题」{@code stores/nodeTheme} 是两件事：
 * 那个管**画布里**的符号样式（按项目隔离），这个管**应用框架**（页面/面板/工具栏/弹窗）。
 *
 * <p><b>为什么是模块级单例</b>：与 nodeTheme 同理 —— 主题要在 App.vue（antd
 * ConfigProvider 的 algorithm/token）与任意深层组件（工具栏切换按钮）之间共享，
 * 且切换后两边都要立即响应。模块级 ref 是最薄的一层。
 *
 * <p><b>为什么不进画布</b>：画布的底/端口圆点/线色/标注字色都是「岚图标准」契约值，
 * 还必须与 SVG 导出一致（见 {@code styles/theme.css} 文件头铁律）。
 * 暗色只换应用框架，绘制面永远是图纸浅底。
 *
 * <p>持久化在 localStorage（键 {@link STORAGE_KEY}）；读取时做白名单校验，
 * 坏值/缺失一律回落浅色，不让一个脏键把界面卡在不可用状态。
 */

export type VcThemeMode = 'light' | 'dark'

const STORAGE_KEY = 'vc-theme'

/** 默认浅色：图纸蓝图风的默认观感，也作为脏值的回落 */
const DEFAULT_MODE: VcThemeMode = 'light'

const isDark = ref(false)

/** 从 localStorage 恢复主题（白名单校验，坏值回落浅色） */
function restore() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    isDark.value = raw === 'dark'
  } catch {
    // 隐私模式 / 存储被禁用：不影响使用，只用内存态
    isDark.value = false
  }
}

/** 把当前主题写到 <html data-vc-theme>，供 theme.css 的令牌块选择 */
function applyToDocument() {
  if (typeof document === 'undefined') return
  document.documentElement.dataset.vcTheme = isDark.value ? 'dark' : 'light'
}

/** 切换主题并持久化（幂等：同一模式重复调用不产生额外写入） */
function toggleTheme() {
  isDark.value = !isDark.value
  try {
    localStorage.setItem(STORAGE_KEY, isDark.value ? 'dark' : 'light')
  } catch {
    /* 存储不可用时仅本次生效，不阻断切换 */
  }
  applyToDocument()
}

restore()
applyToDocument()

export function useVcTheme() {
  return {
    isDark: readonly(isDark),
    toggleTheme,
  }
}
