<script setup lang="ts">
import { computed, h, ref } from 'vue'
import type { Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Layout, Menu } from 'ant-design-vue'
import {
  AppstoreOutlined,
  BgColorsOutlined,
  CarOutlined,
  FolderOutlined,
  PartitionOutlined,
  ProfileOutlined,
  ProjectOutlined,
  SearchOutlined,
  TeamOutlined,
  UnorderedListOutlined,
} from '@ant-design/icons-vue'
import { useUserStore } from '@/stores/user'

const { Sider } = Layout

/** 功能菜单配置：新增功能页只需在数组中追加一项 */
interface MenuItemConfig {
  /** 菜单 key，同时作为路由路径 */
  key: string
  /** 菜单显示文本 */
  label: string
  /** 菜单图标（可选） */
  icon?: Component
  /** 子菜单（存在时渲染为可展开的分组） */
  children?: MenuItemConfig[]
  /** 可见性控制：返回 false 时隐藏该菜单项 */
  visible?: () => boolean
}

const userStore = useUserStore()

const menuConfig: MenuItemConfig[] = [
  { key: '/circuit', label: '电路图', icon: PartitionOutlined },
  { key: '/vehicle-model', label: '车型管理', icon: CarOutlined },
  { key: '/file-manage', label: '文件管理', icon: FolderOutlined },
  { key: '/schematic-pins', label: '针脚查询', icon: SearchOutlined },
  { key: '/pin-definitions', label: '针脚定义', icon: ProfileOutlined },
  {
    // 项目设置分组位于文件管理与系统管理之间：清单配置、标准配置、线色配置归入其下
    key: 'project',
    label: '项目设置',
    icon: ProjectOutlined,
    children: [
      // 原顶级菜单「电器清单」，归入项目设置并改名「清单配置」
      { key: '/system/list-config', label: '清单配置', icon: UnorderedListOutlined },
      { key: '/system/standard-config', label: '标准配置', icon: ProfileOutlined },
      { key: '/system/wire-color', label: '线色配置', icon: BgColorsOutlined },
    ],
  },
  {
    key: 'system',
    label: '系统管理',
    icon: AppstoreOutlined,
    // 整组仅系统管理员可见（普通用户不显示系统管理）
    visible: () => userStore.isSystemAdmin,
    children: [
      {
        key: '/system/user',
        label: '用户管理',
        icon: TeamOutlined,
      },
      { key: '/system/project', label: '项目管理', icon: UnorderedListOutlined },
    ],
  },
]

/** 按可见性过滤后的菜单配置 */
const visibleMenuConfig = computed(() =>
  menuConfig
    .filter((item) => item.visible?.() !== false)
    .map((item) =>
      item.children
        ? { ...item, children: item.children.filter((child) => child.visible?.() !== false) }
        : item,
    )
    // 分组下所有子菜单都被隐藏时，隐藏整个分组（如非管理员看不到系统管理）
    .filter((item) => !item.children || item.children.length > 0),
)

const route = useRoute()
const router = useRouter()
const collapsed = ref(false)

/** 展平菜单配置，便于选中/展开状态匹配 */
function flattenItems(items: MenuItemConfig[]): MenuItemConfig[] {
  return items.flatMap((item) =>
    item.children ? [...item.children, ...flattenItems(item.children)] : [item],
  )
}

/** 当前选中菜单项与路由同步 */
const selectedKeys = computed(() => {
  const matched = flattenItems(visibleMenuConfig.value).find(
    (item) => route.path === item.key || route.path.startsWith(`${item.key}/`),
  )
  return matched ? [matched.key] : [route.path]
})

/** 当前路由命中子菜单时自动展开对应分组 */
const openKeys = computed(() =>
  visibleMenuConfig.value
    .filter((item) => item.children?.some((child) => selectedKeys.value.includes(child.key)))
    .map((item) => item.key),
)

/** 适配 Menu 组件的 items 配置 */
const menuItems = computed(() =>
  visibleMenuConfig.value.map((item) => {
    const icon = item.icon
    if (item.children) {
      return {
        key: item.key,
        label: item.label,
        icon: icon ? () => h(icon) : undefined,
        children: item.children.map((child) => ({
          key: child.key,
          label: child.label,
          icon: child.icon ? () => h(child.icon as Component) : undefined,
        })),
      }
    }
    return {
      key: item.key,
      label: item.label,
      icon: icon ? () => h(icon) : undefined,
    }
  }),
)

const onMenuClick = (info: { key: string | number }) => {
  const path = String(info.key)
  if (path !== route.path) {
    router.push(path)
  }
}
</script>

<template>
  <Sider
    v-model:collapsed="collapsed"
    class="global-sider"
    theme="dark"
    :width="200"
    :collapsed-width="64"
    breakpoint="lg"
    collapsible
  >
    <Menu
      class="global-sider__menu"
      theme="dark"
      mode="inline"
      :selected-keys="selectedKeys"
      :open-keys="openKeys"
      :items="menuItems"
      @click="onMenuClick"
    />
  </Sider>
</template>

<style scoped>
.global-sider {
  background: var(--vc-bg-sider);
  border-right: 1px solid var(--vc-navy-border);
  /* 骨架已锁成视口高度、滚动交给内容区，侧栏只要铺满这一行；
     菜单比可视区高时由自身滚动，底部留出折叠按钮（48px）的位置 */
  height: 100%;
  padding-bottom: 48px;
  overflow-y: auto;
  overflow-x: hidden;
}

.global-sider__menu {
  padding-top: 8px;
  border-inline-end: none;
}

.global-sider :deep(.ant-menu) {
  background: var(--vc-bg-sider);
}

.global-sider :deep(.ant-menu-item) {
  color: var(--vc-on-navy-muted);
}

.global-sider :deep(.ant-menu-item-selected) {
  color: var(--vc-on-navy);
  background: rgba(59, 130, 246, 0.28);
  border-right: 2px solid #60a5fa;
}

.global-sider :deep(.ant-menu-item:hover) {
  color: var(--vc-on-navy);
  background: rgba(255, 255, 255, 0.08);
}

.global-sider :deep(.ant-menu-submenu-title) {
  color: var(--vc-on-navy-muted);
}

.global-sider :deep(.ant-menu-submenu-title:hover) {
  color: var(--vc-on-navy);
  background: rgba(255, 255, 255, 0.08);
}

.global-sider :deep(.ant-menu-submenu-open > .ant-menu-submenu-title) {
  color: var(--vc-on-navy);
}

.global-sider :deep(.ant-menu-submenu > .ant-menu-sub) {
  background: rgba(0, 0, 0, 0.18);
}
</style>
