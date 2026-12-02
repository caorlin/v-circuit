<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import { Layout } from 'ant-design-vue'
import GlobalHeader from '@/components/layout/GlobalHeader.vue'
import GlobalSider from '@/components/layout/GlobalSider.vue'
import GlobalFooter from '@/components/layout/GlobalFooter.vue'
import { useUserStore } from '@/stores/user'
import { useProjectStore } from '@/stores/project'

const { Header, Content } = Layout

const route = useRoute()
const userStore = useUserStore()
const projectStore = useProjectStore()

/** 公开页面（如登录页）独立渲染，不套用上中下布局 */
const isPublicPage = computed(() => route.meta.publicPage === true)

onMounted(() => {
  // 已登录时刷新项目列表（页面刷新后恢复项目数据）
  if (userStore.isLoggedIn) {
    projectStore.fetchProjects()
  }
})
</script>

<template>
  <RouterView v-if="isPublicPage" />

  <Layout v-else class="basic-layout">
    <Header class="basic-layout__header">
      <GlobalHeader />
    </Header>

    <Layout class="basic-layout__body">
      <GlobalSider />

      <Content class="basic-layout__content">
        <RouterView />
      </Content>
    </Layout>

    <GlobalFooter />
  </Layout>
</template>

<style scoped>
/* 骨架锁死视口高度（html/body/#app 已是 height:100%），滚动只发生在内容区：
   顶栏与页脚因此常驻，不再随内容滚走 */
.basic-layout {
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background:
    linear-gradient(var(--vc-grid-line) 1px, transparent 1px),
    linear-gradient(90deg, var(--vc-grid-line) 1px, transparent 1px),
    var(--vc-bg-page);
  background-size:
    var(--vc-grid-size) var(--vc-grid-size),
    var(--vc-grid-size) var(--vc-grid-size),
    auto;
}

.basic-layout__header {
  flex: 0 0 auto;
  height: 64px;
  padding: 0 24px;
  line-height: 64px;
  background: var(--vc-bg-header);
  border-bottom: 1px solid var(--vc-navy-border);
  box-shadow: 0 1px 8px rgba(17, 40, 84, 0.18);
}

/* 中间区域撑满剩余空间；min-height:0 是关键，否则内容把这一行撑高、页脚又被推走 */
.basic-layout__body {
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
  background: transparent;
}

.basic-layout__content {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;
  padding: 24px;
  overflow-y: auto;
  overscroll-behavior: contain;
  background: transparent;
}

@media (max-width: 768px) {
  .basic-layout__header {
    height: 56px;
    padding: 0 12px;
    line-height: 56px;
  }

  .basic-layout__content {
    padding: 16px;
  }
}
</style>
