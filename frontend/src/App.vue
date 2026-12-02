<script setup lang="ts">
import { computed } from 'vue'
import { ConfigProvider, theme } from 'ant-design-vue'
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import BasicLayout from './layouts/BasicLayout.vue'
import { useVcTheme } from './stores/vcTheme'

const { defaultAlgorithm, darkAlgorithm } = theme
const { isDark } = useVcTheme()

/**
 * antd 组件级主题：跟随全局图纸蓝图风，并随应用框架主题（浅/暗）切换算法。
 *
 * <p>暗色下只改 antd 的算法与少量容器色 —— 具体色值统一来自 {@code styles/theme.css}
 * 的设计令牌（CSS 变量），这里不重复抄一份，避免两处漂移。
 * 画布（电路图绘制面）不参与：它的契约色见 theme.css 文件头铁律。
 */
const themeConfig = computed(() => ({
  algorithm: isDark.value ? darkAlgorithm : defaultAlgorithm,
  token: {
    colorPrimary: isDark.value ? '#60a5fa' : '#1d4ed8',
    colorInfo: isDark.value ? '#60a5fa' : '#1d4ed8',
    colorSuccess: isDark.value ? '#4ade80' : '#16a34a',
    colorWarning: isDark.value ? '#fbbf24' : '#d97706',
    colorError: isDark.value ? '#f87171' : '#dc2626',
    colorBgLayout: isDark.value ? '#0f172a' : '#eef2f8',
    colorBgContainer: isDark.value ? '#16203a' : '#ffffff',
    colorBgElevated: isDark.value ? '#1b2745' : '#ffffff',
    colorBorder: isDark.value ? '#2b3a5c' : '#cbd7e8',
    colorBorderSecondary: isDark.value ? '#22345c' : '#dbe4f0',
    colorText: isDark.value ? '#e6edf9' : '#1b2a44',
    colorTextSecondary: isDark.value ? '#a8b8d4' : '#5b6b84',
    colorTextTertiary: isDark.value ? '#7c8cad' : '#8b99b0',
    colorSplit: isDark.value ? '#22345c' : '#dbe4f0',
    borderRadius: 6,
    fontFamily:
      "-apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif",
  },
}))
</script>

<template>
  <ConfigProvider :theme="themeConfig" :locale="zhCN">
    <BasicLayout />
  </ConfigProvider>
</template>
