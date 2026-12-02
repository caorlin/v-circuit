import { createRouter, createWebHistory } from 'vue-router'
import { getToken } from '@/utils/auth'
import { useUserStore, SYSTEM_ADMIN_ROLE } from '@/stores/user'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      redirect: '/circuit',
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
      meta: { publicPage: true, title: '登录' },
    },
    {
      path: '/circuit',
      name: 'circuit',
      component: () => import('../views/CircuitView.vue'),
      meta: { title: '电路图' },
    },
    {
      path: '/circuit/detail/:diagramId',
      name: 'circuit-detail',
      component: () => import('../views/CircuitDetailView.vue'),
      meta: { title: '电路图详情' },
    },
    {
      path: '/circuit/dev/:diagramId',
      name: 'circuit-dev',
      component: () => import('../views/CircuitDevView.vue'),
      meta: { title: '电路图开发' },
    },
    {
      path: '/vehicle-model',
      name: 'vehicle-model',
      component: () => import('../views/VehicleModelView.vue'),
      meta: { title: '车型管理' },
    },
    {
      // 原「电器清单」已归入「项目设置 → 清单配置」，旧入口保留重定向避免书签失效
      path: '/appliance-list',
      redirect: { path: '/system/list-config' },
    },
    {
      path: '/file-manage',
      name: 'file-manage',
      component: () => import('../views/FileManageView.vue'),
      meta: { title: '文件管理' },
    },
    {
      path: '/schematic-pins',
      name: 'schematic-pins',
      component: () => import('../views/SchematicPinsView.vue'),
      meta: { title: '针脚查询' },
    },
    {
      path: '/pin-definitions',
      name: 'pin-definitions',
      component: () => import('../views/PinDefinitionsView.vue'),
      meta: { title: '针脚定义' },
    },
    {
      path: '/system/user',
      name: 'system-user',
      component: () => import('../views/UserManageView.vue'),
      meta: { title: '用户管理', requiresRole: SYSTEM_ADMIN_ROLE },
    },
    {
      path: '/system/project',
      name: 'system-project',
      component: () => import('../views/ProjectManageView.vue'),
      meta: { title: '项目管理', requiresRole: SYSTEM_ADMIN_ROLE },
    },
    {
      path: '/system/standard-config',
      name: 'system-standard-config',
      component: () => import('../views/StandardConfigView.vue'),
      meta: { title: '标准配置' },
    },
    {
      path: '/system/wire-color',
      name: 'system-wire-color',
      component: () => import('../views/WireColorDictView.vue'),
      meta: { title: '线色配置' },
    },
    {
      path: '/system/list-config',
      name: 'list-config',
      component: () => import('../views/ApplianceListView.vue'),
      meta: { title: '清单配置' },
    },
    {
      // 未匹配的路径统一回到电路图页
      path: '/:pathMatch(.*)*',
      redirect: '/circuit',
    },
  ],
})

// 全局登录守卫：未登录一律跳转登录页，已登录访问登录页则回到首页；
// 角色受限页面（如用户管理）非对应角色无权访问，回到首页
router.beforeEach((to) => {
  const isLoggedIn = !!getToken()
  if (to.path === '/login') {
    return isLoggedIn ? { path: '/' } : true
  }
  if (!isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  const requiresRole = to.meta.requiresRole as string | undefined
  if (requiresRole && useUserStore().userInfo?.roleCode !== requiresRole) {
    return { path: '/' }
  }
  return true
})

export default router
