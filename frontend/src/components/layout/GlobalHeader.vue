<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { Avatar, Button, Select, Tooltip } from 'ant-design-vue'
import { LoginOutlined } from '@ant-design/icons-vue'
import { useUserStore } from '@/stores/user'
import { useProjectStore } from '@/stores/project'
import type { LongId } from '@/utils/json'

const router = useRouter()
const userStore = useUserStore()
const projectStore = useProjectStore()

const isLoggedIn = computed(() => userStore.isLoggedIn)
const username = computed(() => userStore.username)

/** 当前项目选中值（Select 不接受 null；Long 精度保留，可能为字符串） */
const currentProjectValue = computed<LongId | undefined>(
  () => projectStore.currentProjectId ?? undefined,
)

/** 项目切换下拉：选项来自当前登录用户的项目列表；value 透传不做 Number() 转换（Long 精度） */
const projectOptions = computed(() =>
  projectStore.projects
    .filter((project) => project.id !== undefined && project.id !== null)
    .map((project) => ({
      value: project.id as LongId,
      label: project.projectName ?? `项目${project.id}`,
    })),
)

/** 无可选项目时说明原因：区分「拉取失败」与「账号未绑定项目」，两者都由控件置灰承载 */
const projectHint = computed(() => {
  if (projectOptions.value.length) return ''
  return projectStore.projectsError
    ? '项目列表获取失败，请稍后重试或联系管理员确认项目权限'
    : '当前账号未绑定任何项目，请联系管理员在「系统管理 - 用户管理」中分配项目'
})

const handleProjectChange = (value: unknown) => {
  projectStore.setCurrentProject(
    typeof value === 'number' || typeof value === 'string' ? value : null,
  )
}

const handleLogin = () => {
  router.push('/login')
}

const handleLogout = async () => {
  await userStore.logout()
  router.push('/login')
}
</script>

<template>
  <div class="global-header">
    <div class="global-header__wire vc-wire-strip" />
    <!-- 品牌区：logo + 网站标题 -->
    <RouterLink class="global-header__brand" to="/">
      <img class="global-header__logo" src="/logo.png" alt="logo" />
      <span class="global-header__title">V-Circuit</span>
      <span class="global-header__subtitle">汽车电路</span>
    </RouterLink>

    <!-- 右侧操作区：项目切换 + 用户区 -->
    <div class="global-header__actions">
      <template v-if="isLoggedIn">
        <!-- 无可选项目时仍保留控件位置（置灰），避免页面「请使用右上角项目切换」的指引落空；
             外层 span 保证置灰控件上仍能触发悬停提示 -->
        <Tooltip :title="projectHint" placement="bottom">
          <span class="global-header__project-wrap">
            <Select
              class="global-header__project"
              size="small"
              :value="currentProjectValue"
              :options="projectOptions"
              :disabled="!projectOptions.length"
              :placeholder="projectOptions.length ? '选择项目' : '暂无可选项目'"
              @change="handleProjectChange"
            />
          </span>
        </Tooltip>

        <span class="global-header__user">
          <Avatar :size="28" class="global-header__avatar">
            {{ username.charAt(0).toUpperCase() }}
          </Avatar>
          <span class="global-header__nickname">{{ username }}</span>
        </span>
        <Button type="link" size="small" class="global-header__logout" @click="handleLogout">
          退出
        </Button>
      </template>
      <Button v-else type="primary" class="global-header__login" @click="handleLogin">
        <template #icon>
          <LoginOutlined />
        </template>
        <span>登录</span>
      </Button>
    </div>
  </div>
</template>

<style scoped>
.global-header {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  height: 100%;
}

/* 顶部线缆色强调条 */
.global-header__wire {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 3px;
}

.global-header__brand {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  gap: 10px;
  text-decoration: none;
}

.global-header__logo {
  width: 32px;
  height: 32px;
  border-radius: 4px;
  border: 1px solid var(--vc-navy-border);
}

.global-header__title {
  color: var(--vc-on-navy);
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.4px;
  white-space: nowrap;
}

.global-header__subtitle {
  color: var(--vc-on-navy-muted);
  font-size: 12px;
  font-weight: 400;
  letter-spacing: 2px;
  border-left: 1px solid var(--vc-navy-border);
  padding-left: 10px;
  margin-left: 2px;
  white-space: nowrap;
}

.global-header__actions {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  gap: 12px;
}

.global-header__project-wrap {
  display: inline-flex;
}

.global-header__project {
  width: 160px;
}

.global-header__user {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--vc-on-navy);
  cursor: pointer;
}

.global-header__avatar {
  background: linear-gradient(135deg, var(--vc-primary) 0%, var(--vc-primary-strong) 100%);
  color: #ffffff;
  font-weight: 600;
  box-shadow: var(--vc-glow-primary);
}

.global-header__nickname {
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--vc-on-navy-muted);
}

.global-header__logout {
  color: var(--vc-on-navy-muted);
}

.global-header__logout:hover {
  color: var(--vc-wire-red);
}

@media (max-width: 768px) {
  .global-header__project {
    width: 120px;
  }

  .global-header__title {
    font-size: 16px;
  }

  .global-header__subtitle {
    display: none;
  }
}

@media (max-width: 480px) {
  .global-header__title {
    display: none;
  }
}
</style>
