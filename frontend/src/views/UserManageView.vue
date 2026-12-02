<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import {
  Button,
  Form,
  Input,
  message,
  Modal,
  Popconfirm,
  Select,
  Space,
  Spin,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue'
import { DeleteOutlined, EditOutlined, PlusOutlined, SearchOutlined } from '@ant-design/icons-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import { addUser, deleteUser, getUserList, updateUser } from '@/api/userController'
import { getProjectList } from '@/api/projectController'
import { toLongParam, type LongId } from '@/utils/json'
import { formatDateTime } from '@/utils/datetime'
import { SYSTEM_ADMIN_ROLE } from '@/stores/user'

/** 角色选项：角色代码 -> 显示名称 */
const roleOptions = [
  { value: SYSTEM_ADMIN_ROLE, label: '系统管理员' },
  { value: 'user', label: '普通用户' },
]

const roleNameMap = new Map(roleOptions.map((item) => [item.value, item.label]))

function roleLabel(roleCode?: string) {
  if (!roleCode) return '-'
  return roleNameMap.get(roleCode) ?? roleCode
}

/** 是否系统管理员账号：这类账号不允许在界面里修改和删除 */
const isAdminRow = (record: API.UserVO) =>
  (record.roleVOList ?? []).some((role) => role.roleCode === SYSTEM_ADMIN_ROLE)

const userList = ref<API.UserVO[]>([])
const loading = ref(false)

/** 分页参数 */
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

/** 搜索条件 */
const searchForm = reactive({
  username: '',
  roleCode: undefined as string | undefined,
})

/** 表格列定义 */
const columns = [
  {
    title: '序号',
    key: 'index',
    width: 80,
    // 跨页连续序号：由当前页号与页内索引计算得出，不展示后端 ID
    customRender: ({ index }: { index: number }) =>
      (pageNum.value - 1) * pageSize.value + index + 1,
  },
  { title: '用户名', dataIndex: 'username', key: 'username', width: 160 },
  { title: '角色', key: 'role', width: 160 },
  {
    title: '创建时间',
    dataIndex: 'createTime',
    key: 'createTime',
    width: 180,
    customRender: ({ text }: { text?: string }) => formatDateTime(text),
  },
  {
    title: '更新时间',
    dataIndex: 'updateTime',
    key: 'updateTime',
    width: 180,
    customRender: ({ text }: { text?: string }) => formatDateTime(text),
  },
  { title: '操作', key: 'action', width: 160, fixed: 'right' as const },
]

async function fetchAll() {
  loading.value = true
  try {
    const res = await getUserList({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      username: searchForm.username || undefined,
      roleCode: searchForm.roleCode || undefined,
    })
    userList.value = res.data?.records ?? []
    // total 是记录数（安全整数）不是 Long ID，转 Number 才能满足 Pagination 的类型要求
    total.value = Number(res.data?.total ?? 0) || 0
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取用户列表失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pageNum.value = 1
  fetchAll()
}

function handleReset() {
  searchForm.username = ''
  searchForm.roleCode = undefined
  pageNum.value = 1
  fetchAll()
}

onMounted(() => {
  fetchAll()
})

/** 新增/编辑弹窗 */
const modalOpen = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
/** 新增/编辑表单：自己定形状，避免与 API 类型（projectIds 为 number[]）交叉后 Long ID 变窄 */
const formState = reactive<{
  id?: LongId
  username: string
  password: string
  roleCode?: string
  projectIds: LongId[]
}>({
  username: '',
  password: '',
  roleCode: undefined,
  projectIds: [],
})
const submitting = ref(false)

/* ------------------------------ 项目（绑定用） ------------------------------ */

const projectOptions = ref<Array<{ label: string; value: LongId }>>([])
const projectLoading = ref(false)
/** 编辑时的初始绑定：用于判断用户是否真的改过，没改就不提交 projectIds（后端空数组=不修改） */
const initialProjectIds = ref<string[]>([])

async function loadProjects() {
  if (projectOptions.value.length || projectLoading.value) return
  projectLoading.value = true
  try {
    const res = await getProjectList({ pageNum: 1, pageSize: 200 })
    projectOptions.value = (res.data?.records ?? [])
      .map((p) => ({ label: p.name ?? String(p.id ?? ''), value: toLongParam(p.id) }))
      .filter((item): item is { label: string; value: LongId } => item.value != null)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取项目列表失败')
  } finally {
    projectLoading.value = false
  }
}

/** 归一化 id 便于比较（后端返回可能是字符串或数字） */
const idKey = (id: LongId | undefined) => String(id)
const sameIds = (a: LongId[], b: string[]) =>
  a.length === b.length && [...a].map(idKey).sort().join() === [...b].sort().join()

/** 行数据里能读到的现有绑定（后端 UserVO 目前不带；带了 projectIds/userProjectVO 就自动生效） */
function boundProjectIdsOf(record: API.UserVO): LongId[] {
  const anyRecord = record as unknown as {
    projectIds?: LongId[]
    userProjectVO?: Array<{ id?: LongId }>
  }
  if (Array.isArray(anyRecord.projectIds)) return anyRecord.projectIds
  return (anyRecord.userProjectVO ?? []).map((p) => p.id).filter((id): id is LongId => id != null)
}

function resetForm() {
  formState.id = undefined
  formState.username = ''
  formState.password = ''
  formState.roleCode = undefined
  formState.projectIds = []
  initialProjectIds.value = []
}

function openAddModal() {
  isEdit.value = false
  resetForm()
  void loadProjects()
  modalOpen.value = true
}

function openEditModal(record: API.UserVO) {
  // 系统管理员账号不可修改：入口已禁用，这里再兜一道（防止其它调用路径绕过）
  if (isAdminRow(record)) {
    message.warning('系统管理员账号不可修改')
    return
  }
  isEdit.value = true
  formState.id = record.id
  formState.username = record.username ?? ''
  formState.password = ''
  formState.roleCode = record.roleVOList?.[0]?.roleCode
  const bound = boundProjectIdsOf(record)
  formState.projectIds = [...bound]
  initialProjectIds.value = bound.map(idKey)
  void loadProjects()
  modalOpen.value = true
}

async function handleSubmit() {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    if (isEdit.value && formState.id != null) {
      // 只有用户真的改过项目多选才提交 projectIds：后端空数组视为「不修改」，误提交会静默覆盖
      const projectsChanged = !sameIds(formState.projectIds ?? [], initialProjectIds.value)
      // Long ID 用 toLongParam 透传，避免 Number() 丢精度（openapi 类型仍为 number，需断言）
      await updateUser({
        id: toLongParam(formState.id) as number,
        username: formState.username,
        password: formState.password || undefined,
        roleCode: formState.roleCode,
        ...(projectsChanged
          ? { projectIds: (formState.projectIds ?? []).map((id) => toLongParam(id) as number) }
          : {}),
      })
      message.success('更新成功')
    } else {
      await addUser({
        username: formState.username,
        password: formState.password,
        roleCode: formState.roleCode,
        projectIds: (formState.projectIds ?? []).map((id) => toLongParam(id) as number),
      })
      message.success('新增成功')
    }
    modalOpen.value = false
    resetForm()
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : isEdit.value ? '更新失败' : '新增失败')
  } finally {
    submitting.value = false
  }
}

const onTableChange = (pag: { current?: number; pageSize?: number }) => {
  pageNum.value = pag.current ?? 1
  pageSize.value = pag.pageSize ?? 10
  fetchAll()
}

async function handleDelete(id: number | string | undefined) {
  if (id == null) return
  // 兜底：系统管理员账号不可删除，避免其他调用路径绕过界面置灰
  const record = userList.value.find((item) => String(item.id) === String(id))
  if (record && isAdminRow(record)) {
    message.warning('系统管理员账号不可删除')
    return
  }
  try {
    await deleteUser({ id: toLongParam(id) as number })
    message.success('删除成功')
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}
</script>

<template>
  <div class="user-manage-page">
    <div class="user-manage-page__toolbar">
      <h2 class="user-manage-page__title">用户管理</h2>
      <Button type="primary" @click="openAddModal">
        <template #icon>
          <PlusOutlined />
        </template>
        新增用户
      </Button>
    </div>

    <!-- 条件查询 -->
    <div class="user-manage-page__search">
      <Form layout="inline">
        <Form.Item label="用户名">
          <Input
            v-model:value="searchForm.username"
            placeholder="请输入用户名"
            allow-clear
            style="width: 180px"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="角色">
          <Select
            v-model:value="searchForm.roleCode"
            placeholder="请选择角色"
            allow-clear
            :options="roleOptions"
            style="width: 160px"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">
              <template #icon>
                <SearchOutlined />
              </template>
              查询
            </Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </div>

    <Spin :spinning="loading">
      <Table
        :data-source="userList"
        :columns="columns"
        row-key="id"
        :locale="{ emptyText: '暂无用户数据' }"
        :pagination="{
          current: pageNum,
          pageSize: pageSize,
          total: total,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
        }"
        size="middle"
        @change="onTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'role'">
            <Tag v-if="record.roleVOList?.length" color="blue">
              {{ roleLabel(record.roleVOList[0].roleCode) }}
            </Tag>
            <span v-else>-</span>
          </template>
          <template v-else-if="column.key === 'action'">
            <template v-if="isAdminRow(record)">
              <Tooltip title="系统管理员账号不可修改">
                <span class="user-manage-page__locked">编辑</span>
              </Tooltip>
              <Tooltip title="系统管理员账号不可删除">
                <span class="user-manage-page__locked">删除</span>
              </Tooltip>
            </template>
            <template v-else>
              <Button type="link" size="small" @click="openEditModal(record)">
                <template #icon>
                  <EditOutlined />
                </template>
                编辑
              </Button>
              <Popconfirm
                title="确认删除该用户？"
                ok-text="删除"
                cancel-text="取消"
                @confirm="handleDelete(record.id)"
              >
                <Button type="link" size="small" danger>
                  <template #icon>
                    <DeleteOutlined />
                  </template>
                  删除
                </Button>
              </Popconfirm>
            </template>
          </template>
        </template>
      </Table>
    </Spin>

    <!-- 新增/编辑弹窗 -->
    <Modal
      v-model:open="modalOpen"
      :title="isEdit ? '编辑用户' : '新增用户'"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="submitting"
      @ok="handleSubmit"
      @cancel="resetForm"
    >
      <Form ref="formRef" :model="formState" layout="vertical">
        <Form.Item
          name="username"
          label="用户名"
          :rules="[{ required: true, message: '请输入用户名' }]"
        >
          <Input v-model:value="formState.username" placeholder="请输入用户名" />
        </Form.Item>
        <Form.Item
          name="password"
          label="密码"
          :rules="[{ required: !isEdit, message: '请输入密码' }]"
        >
          <Input.Password
            v-model:value="formState.password"
            :placeholder="isEdit ? '留空则不修改密码' : '请输入密码'"
          />
        </Form.Item>
        <Form.Item
          name="roleCode"
          label="角色"
          :rules="[{ required: true, message: '请选择角色' }]"
        >
          <Select
            v-model:value="formState.roleCode"
            placeholder="请选择角色"
            :options="roleOptions"
          />
        </Form.Item>
        <Form.Item name="projectIds" label="所属项目">
          <Select
            v-model:value="formState.projectIds"
            mode="multiple"
            placeholder="可留空"
            :options="projectOptions"
            :loading="projectLoading"
            option-filter-prop="label"
            :max-tag-count="3"
            show-search
            allow-clear
          />
        </Form.Item>
        <div class="user-manage-page__hint">
          {{
            isEdit
              ? '说明：不改动项目绑定请保持原样；一旦调整勾选，保存后会以勾选结果覆盖该用户现有的全部项目绑定。'
              : '说明：可同时勾选多个项目；留空表示暂不绑定，之后可在编辑里补。'
          }}
        </div>
      </Form>
    </Modal>
  </div>
</template>

<style scoped>
.user-manage-page__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.user-manage-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.user-manage-page__search {
  margin-bottom: 16px;
}

.user-manage-page__hint {
  margin-top: -8px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
}

/* 不可操作项（如系统管理员账号的「编辑」「删除」）：置灰但仍可悬停看原因 */
.user-manage-page__locked {
  margin-right: 8px;
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.25));
  cursor: not-allowed;
}

.user-manage-page__title::before {
  content: '';
  display: inline-block;
  width: 4px;
  height: 20px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
  vertical-align: middle;
  margin-right: 10px;
}
</style>
