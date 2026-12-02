<script setup lang="ts">
import { Layout } from 'ant-design-vue'

const { Footer } = Layout

withDefaults(
  defineProps<{
    /** 版权信息文案，可通过 props 覆盖 */
    copyright?: string
  }>(),
  {
    copyright: `Copyright © ${new Date().getFullYear()} V-Circuit. All Rights Reserved.`,
  },
)
</script>

<template>
  <Footer class="global-footer">
    <span class="global-footer__text">{{ copyright }}</span>
    <span class="global-footer__divider">|</span>
    <span class="global-footer__tag vc-mono">V-Circuit · 汽车电路工作台</span>
  </Footer>
</template>

<style scoped>
.global-footer {
  padding: 16px 24px;
  text-align: center;
  background: var(--vc-navy);
  border-top: 1px solid var(--vc-navy-border);
  flex-shrink: 0;
}

.global-footer__text,
.global-footer__tag {
  color: var(--vc-on-navy-muted);
  font-size: 13px;
  line-height: 1.5;
}

.global-footer__divider {
  margin: 0 10px;
  color: var(--vc-navy-border);
}

.global-footer__tag {
  letter-spacing: 1px;
}
</style>
