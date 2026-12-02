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
} from 'ant-design-vue'
import { DeleteOutlined, EditOutlined, PlusOutlined, SearchOutlined } from '@ant-design/icons-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import { addProject, deleteProject, getProjectList, updateProject } from '@/api/projectController'
import { toLongParam, type LongId } from '@/utils/json'
import { formatDateTime } from '@/utils/datetime'
import { useProjectStore } from '@/stores/project'

const projectStore = useProjectStore()

/** 状态选项：与后端约定 active-启用，inactive-停用 */
const statusOptions = [
  { value: 'active', label: '启用' },
  { value: 'inactive', label: '停用' },
]

const projectList = ref<API.ProjectVO[]>([])
const loading = ref(false)

/** 分页参数 */
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

/** 搜索条件 */
const searchForm = reactive({
  name: '',
  status: undefined as string | undefined,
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
  { title: '项目名称', dataIndex: 'name', key: 'name', width: 180 },
  { title: '描述', dataIndex: 'description', key: 'description', ellipsis: true },
  { title: '创建者', dataIndex: 'creator', key: 'creator', width: 120 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  {
    title: '创建时间',
    dataIndex: 'createTime',
    key: 'createTime',
    width: 180,
    customRender: ({ text }: { text?: string }) => formatDateTime(text),
  },
  { title: '操作', key: 'action', width: 160, fixed: 'right' as const },
]

async function fetchAll() {
  loading.value = true
  try {
    const res = await getProjectList({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      name: searchForm.name || undefined,
      status: searchForm.status || undefined,
    })
    projectList.value = res.data?.records ?? []
    // total 是记录数（安全整数）不是 Long ID，转 Number 才能满足 Pagination 的类型要求
    total.value = Number(res.data?.total ?? 0) || 0
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取项目列表失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pageNum.value = 1
  fetchAll()
}

function handleReset() {
  searchForm.name = ''
  searchForm.status = undefined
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
const formState = reactive<API.ProjectAddRequest & { id?: LongId }>({
  name: '',
  description: '',
  status: 'active',
})
const submitting = ref(false)

function resetForm() {
  formState.id = undefined
  formState.name = ''
  formState.description = ''
  formState.status = 'active'
}

function openAddModal() {
  isEdit.value = false
  resetForm()
  modalOpen.value = true
}

function openEditModal(record: API.ProjectVO) {
  isEdit.value = true
  formState.id = record.id
  formState.name = record.name ?? ''
  formState.description = record.description ?? ''
  formState.status = record.status ?? 'active'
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
      // Long ID 用 toLongParam 透传，避免 Number() 丢精度（openapi 类型仍为 number，需断言）
      await updateProject({
        id: toLongParam(formState.id) as number,
        name: formState.name,
        description: formState.description,
        status: formState.status,
      })
      message.success('更新成功')
    } else {
      await addProject({
        name: formState.name,
        description: formState.description,
        status: formState.status,
      })
      message.success('新增成功')
    }
    modalOpen.value = false
    resetForm()
    // 项目变动后刷新顶部项目切换列表
    projectStore.fetchProjects()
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
  try {
    await deleteProject({ id: toLongParam(id) as number })
    message.success('删除成功')
    projectStore.fetchProjects()
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}
</script>

<template>
  <div class="project-manage-page">
    <div class="project-manage-page__toolbar">
      <h2 class="project-manage-page__title">项目管理</h2>
      <Button type="primary" @click="openAddModal">
        <template #icon>
          <PlusOutlined />
        </template>
        新增项目
      </Button>
    </div>

    <!-- 条件查询 -->
    <div class="project-manage-page__search">
      <Form layout="inline">
        <Form.Item label="项目名称">
          <Input
            v-model:value="searchForm.name"
            placeholder="请输入项目名称"
            allow-clear
            style="width: 180px"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态">
          <Select
            v-model:value="searchForm.status"
            placeholder="请选择状态"
            allow-clear
            :options="statusOptions"
            style="width: 140px"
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
        :data-source="projectList"
        :columns="columns"
        row-key="id"
        :locale="{ emptyText: '暂无项目数据' }"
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
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'active' ? 'green' : 'red'">
              {{ record.status === 'active' ? '启用' : '停用' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Button type="link" size="small" @click="openEditModal(record)">
              <template #icon>
                <EditOutlined />
              </template>
              编辑
            </Button>
            <Popconfirm
              title="确认删除该项目？"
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
      </Table>
    </Spin>

    <!-- 新增/编辑弹窗 -->
    <Modal
      v-model:open="modalOpen"
      :title="isEdit ? '编辑项目' : '新增项目'"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="submitting"
      @ok="handleSubmit"
      @cancel="resetForm"
    >
      <Form ref="formRef" :model="formState" layout="vertical">
        <Form.Item
          name="name"
          label="项目名称"
          :rules="[{ required: true, message: '请输入项目名称' }]"
        >
          <Input v-model:value="formState.name" placeholder="请输入项目名称" />
        </Form.Item>
        <Form.Item name="description" label="描述">
          <Input.TextArea
            v-model:value="formState.description"
            placeholder="请输入项目描述"
            :rows="3"
          />
        </Form.Item>
        <Form.Item name="status" label="状态">
          <Select v-model:value="formState.status" :options="statusOptions" />
        </Form.Item>
      </Form>
    </Modal>
  </div>
</template>

<style scoped>
.project-manage-page__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.project-manage-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.project-manage-page__search {
  margin-bottom: 16px;
}

.project-manage-page__title::before {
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
