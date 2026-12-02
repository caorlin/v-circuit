<script setup lang="ts">
import { computed, ref } from 'vue'
import { Button, Result } from 'ant-design-vue'
import { useProjectStore } from '@/stores/project'

/**
 * 需要当前项目的页面共用的引导态（电路图/车型管理/电器清单/文件管理）。
 * 顶栏项目控件在无可选项目时仍会置灰展示，因此文案与控件保持同一口径，避免指引落空。
 */
const projectStore = useProjectStore()

const refreshing = ref(false)
const hasProject = computed(() => projectStore.projects.length > 0)

const status = computed(() =>
  !hasProject.value && projectStore.projectsError ? 'error' : 'warning',
)
const title = computed(() => {
  if (hasProject.value) return '请先选择项目'
  return projectStore.projectsError ? '项目列表获取失败' : '暂未获取到可访问的项目'
})
const subTitle = computed(() => {
  if (hasProject.value) return '请使用右上角的项目切换功能选择当前项目'
  if (projectStore.projectsError) return `${projectStore.projectsError}，可点击「重新获取项目」重试`
  return '当前账号还没有绑定项目，可点击「重新获取项目」刷新；若仍无项目，请联系管理员在用户管理中绑定项目权限。'
})

async function retry() {
  refreshing.value = true
  await projectStore.fetchProjects()
  refreshing.value = false
}
</script>

<template>
  <Result :status="status" :title="title" :sub-title="subTitle">
    <template #extra>
      <Button :loading="refreshing" @click="retry">重新获取项目</Button>
    </template>
  </Result>
</template>
