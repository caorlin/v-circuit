import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getLoginUser, logout as logoutApi, userLogin } from '@/api/userController'
import { clearToken, getToken, setToken } from '@/utils/auth'
import { useProjectStore } from '@/stores/project'

/** 用户信息本地持久化 key */
const USER_INFO_KEY = 'v_circuit_user_info'

/** 系统管理员角色代码 */
export const SYSTEM_ADMIN_ROLE = 'system_admin'

function readStoredUser(): API.LoginUserVO | null {
  try {
    const raw = localStorage.getItem(USER_INFO_KEY)
    return raw ? (JSON.parse(raw) as API.LoginUserVO) : null
  } catch {
    return null
  }
}

export const useUserStore = defineStore('user', () => {
  const token = ref<string | null>(getToken())
  const userInfo = ref<API.LoginUserVO | null>(readStoredUser())

  const isLoggedIn = computed(() => !!token.value)
  const username = computed(() => userInfo.value?.username ?? '')

  /** 当前用户是否为系统管理员（仅 system_admin 可见用户管理等敏感模块） */
  const isSystemAdmin = computed(() => userInfo.value?.roleCode === SYSTEM_ADMIN_ROLE)

  /** 登录：保存 sa-token 凭证与用户信息 */
  async function login(loginForm: API.UserLoginRequest) {
    const res = await userLogin(loginForm)
    const saTokenInfo = res.data?.saTokenInfo
    if (!saTokenInfo?.tokenValue) {
      throw new Error(res.message || '登录失败，未获取到登录凭证')
    }
    setToken(saTokenInfo.tokenValue)
    token.value = saTokenInfo.tokenValue
    userInfo.value = res.data ?? null
    localStorage.setItem(USER_INFO_KEY, JSON.stringify(userInfo.value))
    useProjectStore().syncProjects(res.data?.userProjectVO ?? [])
    // 以项目列表接口为准刷新完整项目数据
    useProjectStore().fetchProjects()
    return res
  }

  /** 退出登录：调用后端接口并清理本地凭证 */
  async function logout() {
    try {
      await logoutApi()
    } catch {
      // 后端退出失败时也照常清理本地凭证
    }
    clearToken()
    token.value = null
    userInfo.value = null
    localStorage.removeItem(USER_INFO_KEY)
    useProjectStore().reset()
  }

  /** 刷新当前登录用户信息 */
  async function fetchLoginUser() {
    const res = await getLoginUser()
    if (res.data) {
      // 后端 /user/get/login 目前不回 roleCode / userProjectVO（只回用户字段+token），
      // 直接覆盖会让「系统管理」菜单和角色判断在刷新后失效，故这两个字段缺省时沿用已存值
      const prev = userInfo.value
      const next: API.LoginUserVO = { ...(prev ?? {}), ...res.data }
      next.roleCode = res.data.roleCode ?? prev?.roleCode
      next.userProjectVO = res.data.userProjectVO?.length
        ? res.data.userProjectVO
        : (prev?.userProjectVO ?? [])
      userInfo.value = next
      localStorage.setItem(USER_INFO_KEY, JSON.stringify(userInfo.value))
      useProjectStore().syncProjects(next.userProjectVO ?? [])
      useProjectStore().fetchProjects()
    }
    return res
  }

  return { token, userInfo, isLoggedIn, username, isSystemAdmin, login, logout, fetchLoginUser }
})
