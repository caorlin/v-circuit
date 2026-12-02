<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Popconfirm,
  Space,
  Spin,
  Table,
} from 'ant-design-vue'
import { DeleteOutlined, EditOutlined, PlusOutlined, SearchOutlined } from '@ant-design/icons-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import {
  addVehicleModel,
  deleteVehicleModel,
  getVehicleModelList,
  updateVehicleModel,
} from '@/api/vehicleModelController'
import { toLongParam, type LongId } from '@/utils/json'
import { formatDateTime } from '@/utils/datetime'
import { useProjectStore } from '@/stores/project'
import NoProjectResult from '@/components/NoProjectResult.vue'

const projectStore = useProjectStore()

const vehicleModelList = ref<API.VehicleModelVO[]>([])
const loading = ref(false)

const projectId = computed(() => projectStore.currentProjectId)

/** 分页参数 */
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

/** 搜索条件 */
const searchForm = reactive({
  vin: '',
  brandName: '',
  seriesName: '',
  modelName: '',
})

/** 表格列定义 */
const columns = [
  { title: '品牌', dataIndex: 'brandName', key: 'brandName', width: 120 },
  { title: '系列', dataIndex: 'seriesName', key: 'seriesName', width: 140 },
  { title: '车型名称', dataIndex: 'modelName', key: 'modelName', width: 160 },
  { title: 'VIN', dataIndex: 'vin', key: 'vin', width: 180 },
  { title: '年款', dataIndex: 'year', key: 'year', width: 80 },
  {
    title: '创建人',
    dataIndex: 'creator',
    key: 'creator',
    width: 100,
    // 后端按 creator_id 反查用户名，历史数据可能为空，用占位符区分「无值」与「未渲染」
    customRender: ({ text }: { text?: string }) => text || '—',
  },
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
  const pid = projectStore.currentProjectId
  if (pid == null) {
    vehicleModelList.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const res = await getVehicleModelList(
      { projectId: toLongParam(pid) as number },
      {
        pageNum: pageNum.value,
        pageSize: pageSize.value,
        vin: searchForm.vin || undefined,
        brandName: searchForm.brandName || undefined,
        seriesName: searchForm.seriesName || undefined,
        modelName: searchForm.modelName || undefined,
      },
    )
    vehicleModelList.value = res.data?.records ?? []
    // total 是记录数（安全整数）不是 Long ID，转 Number 才能满足 Pagination 的类型要求
    total.value = Number(res.data?.total ?? 0) || 0
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取车型列表失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pageNum.value = 1
  fetchAll()
}

function handleReset() {
  searchForm.vin = ''
  searchForm.brandName = ''
  searchForm.seriesName = ''
  searchForm.modelName = ''
  pageNum.value = 1
  fetchAll()
}

watch(
  projectId,
  () => {
    pageNum.value = 1
    fetchAll()
  },
  { immediate: true },
)

/** 新增/编辑弹窗 */
const modalOpen = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
const formState = reactive<
  Omit<API.VehicleModelAddRequest, 'projectId'> & { id?: LongId; projectId?: LongId }
>({
  projectId: undefined,
  brandName: '',
  seriesName: '',
  modelName: '',
  year: undefined,
})
const submitting = ref(false)

function resetForm() {
  formState.id = undefined
  formState.projectId = undefined
  formState.brandName = ''
  formState.seriesName = ''
  formState.modelName = ''
  formState.year = undefined
}

function openAddModal() {
  isEdit.value = false
  resetForm()
  modalOpen.value = true
}

function openEditModal(record: API.VehicleModelVO) {
  isEdit.value = true
  formState.id = record.id
  formState.projectId = projectStore.currentProjectId ?? undefined
  formState.brandName = record.brandName ?? ''
  formState.seriesName = record.seriesName ?? ''
  formState.modelName = record.modelName ?? ''
  formState.year = record.year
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
      // Long ID 用 toLongParam 透传，避免精度丢失（openapi 类型仍为 number，需断言）
      await updateVehicleModel({
        id: toLongParam(formState.id) as number,
        brandName: formState.brandName,
        seriesName: formState.seriesName,
        modelName: formState.modelName,
        year: formState.year,
      })
      message.success('更新成功')
    } else {
      await addVehicleModel({
        projectId: toLongParam(projectStore.currentProjectId) as number,
        brandName: formState.brandName,
        seriesName: formState.seriesName,
        modelName: formState.modelName,
        year: formState.year,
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

async function handleDelete(id: number | undefined) {
  if (id == null) return
  try {
    await deleteVehicleModel({ id })
    message.success('删除成功')
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}
</script>

<template>
  <div class="vehicle-model-page">
    <div class="vehicle-model-page__toolbar">
      <h2 class="vehicle-model-page__title">车型管理</h2>
      <Button type="primary" @click="openAddModal">
        <template #icon>
          <PlusOutlined />
        </template>
        新增车型
      </Button>
    </div>

    <!-- 条件查询 -->
    <div class="vehicle-model-page__search">
      <Form layout="inline">
        <Form.Item label="VIN">
          <Input
            v-model:value="searchForm.vin"
            placeholder="请输入 VIN"
            allow-clear
            style="width: 180px"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="品牌">
          <Input
            v-model:value="searchForm.brandName"
            placeholder="请输入品牌"
            allow-clear
            style="width: 140px"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="系列">
          <Input
            v-model:value="searchForm.seriesName"
            placeholder="请输入系列"
            allow-clear
            style="width: 140px"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="车型名称">
          <Input
            v-model:value="searchForm.modelName"
            placeholder="请输入车型名称"
            allow-clear
            style="width: 160px"
            @press-enter="handleSearch"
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
      <NoProjectResult v-if="projectId == null" />

      <Table
        v-else
        :data-source="vehicleModelList"
        :columns="columns"
        row-key="id"
        :locale="{ emptyText: '暂无车型数据' }"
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
          <template v-if="column.key === 'action'">
            <Button type="link" size="small" @click="openEditModal(record)">
              <template #icon>
                <EditOutlined />
              </template>
              编辑
            </Button>
            <Popconfirm
              title="确认删除该车型？"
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
      :title="isEdit ? '编辑车型' : '新增车型'"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="submitting"
      @ok="handleSubmit"
      @cancel="resetForm"
    >
      <Form ref="formRef" :model="formState" layout="vertical">
        <Form.Item
          name="brandName"
          label="品牌名称"
          :rules="[{ required: true, message: '请输入品牌名称' }]"
        >
          <Input v-model:value="formState.brandName" placeholder="请输入品牌名称" />
        </Form.Item>
        <Form.Item
          name="seriesName"
          label="车系名称"
          :rules="[{ required: true, message: '请输入车系名称' }]"
        >
          <Input v-model:value="formState.seriesName" placeholder="请输入车系名称" />
        </Form.Item>
        <Form.Item
          name="modelName"
          label="车型名称"
          :rules="[{ required: true, message: '请输入车型名称' }]"
        >
          <Input v-model:value="formState.modelName" placeholder="请输入车型名称" />
        </Form.Item>
        <Form.Item name="year" label="年款">
          <InputNumber
            v-model:value="formState.year"
            placeholder="请输入年款"
            :min="1900"
            :max="2100"
            style="width: 100%"
          />
        </Form.Item>
      </Form>
    </Modal>
  </div>
</template>

<style scoped>
.vehicle-model-page__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.vehicle-model-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.vehicle-model-page__search {
  margin-bottom: 16px;
}

.vehicle-model-page__title::before {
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
