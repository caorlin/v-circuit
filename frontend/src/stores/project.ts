import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getProjectList } from '@/api/projectController'
import type { LongId } from '@/utils/json'

/** 当前项目 id 本地持久化 key */
const CURRENT_PROJECT_KEY = 'v_circuit_current_project'
/** 项目列表本地持久化 key（刷新页面后无需等待接口即可恢复） */
const PROJECTS_KEY = 'v_circuit_projects'

function readStoredProjects(): API.UserProjectVO[] {
  try {
    const raw = localStorage.getItem(PROJECTS_KEY)
    const list = raw ? JSON.parse(raw) : []
    return Array.isArray(list) ? list : []
  } catch {
    return []
  }
}

/** 从本地缓存读取当前项目 id：保持字符串/数字原样，禁止 Number() 转换（Long 精度） */
function readCurrentProjectId(): LongId | null {
  const raw = localStorage.getItem(CURRENT_PROJECT_KEY)
  if (!raw) return null
  const trimmed = raw.trim()
  return /^\d+$/.test(trimmed) ? trimmed : null
}

export const useProjectStore = defineStore('project', () => {
  const projects = ref<API.UserProjectVO[]>(readStoredProjects())
  const currentProjectId = ref<LongId | null>(readCurrentProjectId())
  /** 项目列表拉取失败原因：null 表示最近一次拉取成功，页面引导态据此区分「无项目」与「请求失败」 */
  const projectsError = ref<string | null>(null)

  // id 可能为 number 或字符串（Long 精度保留），比较统一转字符串，避免 123 !== '123'
  const isSameProject = (id: unknown) =>
    id != null && currentProjectId.value != null && String(id) === String(currentProjectId.value)

  const currentProject = computed(
    () => projects.value.find((project) => isSameProject(project.id)) ?? null,
  )

  /** 同步用户项目列表，并保证存在一个有效的当前项目 */
  function syncProjects(list: API.UserProjectVO[] = []) {
    projects.value = list
    localStorage.setItem(PROJECTS_KEY, JSON.stringify(projects.value))
    const exists = list.some((project) => isSameProject(project.id))
    if (!exists) {
      setCurrentProject((list[0]?.id as LongId | undefined) ?? null)
    }
  }

  /** 从后端拉取项目列表（真实的项目数据来源） */
  async function fetchProjects() {
    try {
      const res = await getProjectList({ pageNum: 1, pageSize: 100 })
      const list: API.UserProjectVO[] = (res.data?.records ?? [])
        .filter((project) => project.id !== undefined && project.id !== null)
        .map((project) => ({ id: project.id as number, projectName: project.name }))
      projectsError.value = null
      syncProjects(list)
    } catch (error) {
      // 拉取失败时保留已有项目数据，避免项目切换消失；仅记录原因供页面引导态展示
      projectsError.value = error instanceof Error ? error.message : '项目列表获取失败'
    }
  }

  function setCurrentProject(id: LongId | null) {
    currentProjectId.value = id
    if (id === null) {
      localStorage.removeItem(CURRENT_PROJECT_KEY)
    } else {
      localStorage.setItem(CURRENT_PROJECT_KEY, String(id))
    }
  }

  /** 退出登录时清空项目状态 */
  function reset() {
    projects.value = []
    projectsError.value = null
    localStorage.removeItem(PROJECTS_KEY)
    setCurrentProject(null)
  }

  return {
    projects,
    projectsError,
    currentProjectId,
    currentProject,
    syncProjects,
    fetchProjects,
    setCurrentProject,
    reset,
  }
})
