<script setup lang="ts">
import { computed, onScopeDispose, reactive, ref, watch } from 'vue'
import {
  Alert,
  Button,
  Card,
  Form,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
  message,
} from 'ant-design-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import { PlusOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { getVehicleModelOption } from '@/api/vehicleModelController'
import NoProjectResult from '@/components/NoProjectResult.vue'
import { useProjectStore } from '@/stores/project'
import { formatDateTime } from '@/utils/datetime'
import { toLongParam } from '@/utils/json'
import {
  deletePinDefinition,
  listPinDefinitions,
  savePinDefinition,
  type PinDefinitionRow,
} from '@/utils/pin-definitions'

const projectStore = useProjectStore()
const projectId = computed(() => projectStore.currentProjectId?.toString())
const modelId = ref<string>()
const models = ref<{ value: string; label: string }[]>([])
const loadingModels = ref(false)
const modelError = ref('')
const modelRetry = ref(0)
const filters = reactive({ nodeCode: '', definition: '' })
const appliedFilters = ref({ nodeCode: '', definition: '' })
const rows = ref<PinDefinitionRow[]>([])
const loading = ref(false)
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const saving = ref(false)
const deletingId = ref<string>()
const busy = computed(() => saving.value || deletingId.value !== undefined)
const modalOpen = ref(false)
const editingId = ref<string>()
const editingPdfRecord = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ nodeCode: '', pinNumber: '', componentName: '', definition: '' })
let context = 0
let listRequest = 0

onScopeDispose(() => {
  context++
  listRequest++
})

const columns = [
  { title: '图纸编号', dataIndex: 'nodeCode', width: 130 },
  { title: '器件名称', dataIndex: 'componentName', width: 180 },
  { title: '针脚号', dataIndex: 'pinNumber', width: 95 },
  { title: '功能定义', dataIndex: 'definition', width: 280 },
  { title: '来源', key: 'source', width: 300 },
  { title: '状态', dataIndex: 'status', width: 170 },
  { title: '更新时间', dataIndex: 'updateTime', width: 180 },
  { title: '操作', key: 'actions', width: 130, fixed: 'right' as const },
]
const statusColors: Record<string, string> = {
  已找到: 'success',
  未找到节点: 'default',
  未识别针脚定义: 'warning',
  仅找到跨页引用: 'warning',
  '定义冲突，待复核': 'error',
}
const rules = {
  nodeCode: [{ required: true, whitespace: true, message: '请输入图纸编号' }],
  pinNumber: [{ required: true, whitespace: true, message: '请输入针脚号' }],
  definition: [{ required: true, whitespace: true, message: '请输入功能定义' }],
}

watch(
  [projectId, modelRetry],
  async ([id], _, onCleanup) => {
    let current = true
    onCleanup(() => {
      current = false
    })
    modelId.value = undefined
    models.value = []
    modelError.value = ''
    loadingModels.value = Boolean(id)
    if (!id) return
    try {
      const result = await getVehicleModelOption({ projectId: toLongParam(id) as number })
      if (current) {
        models.value = (result.data ?? [])
          .filter((model) => model.id != null)
          .map((model) => ({
            value: String(model.id),
            label: model.modelName || `车型 ${model.id}`,
          }))
      }
    } catch (error) {
      if (current) modelError.value = error instanceof Error ? error.message : '获取车型失败'
    } finally {
      if (current) loadingModels.value = false
    }
  },
  { immediate: true, flush: 'sync' },
)

watch(
  [projectId, modelId],
  () => {
    // 切换项目或车型后让旧请求失效，防止上一车型的结果和保存提示覆盖当前页面。
    context++
    listRequest++
    rows.value = []
    total.value = 0
    pageNum.value = 1
    filters.nodeCode = ''
    filters.definition = ''
    appliedFilters.value = { ...filters }
    modalOpen.value = false
    saving.value = false
    deletingId.value = undefined
    loading.value = false
    if (projectId.value && modelId.value) void loadRows()
  },
  { flush: 'sync' },
)

async function loadRows() {
  const pid = projectId.value
  const vid = modelId.value
  if (!pid || !vid) return
  const request = ++listRequest
  const activeContext = context
  const isCurrent = () => request === listRequest && activeContext === context
  loading.value = true
  try {
    const result = await listPinDefinitions({
      projectId: pid,
      vehicleModelId: vid,
      ...appliedFilters.value,
      pageNum: pageNum.value,
      pageSize: pageSize.value,
    })
    if (isCurrent()) {
      rows.value = result.records
      total.value = result.total
    }
  } catch (error) {
    if (isCurrent()) message.error(error instanceof Error ? error.message : '查询针脚定义失败')
  } finally {
    if (isCurrent()) loading.value = false
  }
}

function search() {
  appliedFilters.value = {
    nodeCode: filters.nodeCode.trim(),
    definition: filters.definition.trim(),
  }
  pageNum.value = 1
  void loadRows()
}

function resetSearch() {
  filters.nodeCode = ''
  filters.definition = ''
  search()
}

function changePage(pagination: { current?: number; pageSize?: number }) {
  pageNum.value = pagination.current ?? 1
  pageSize.value = pagination.pageSize ?? 20
  void loadRows()
}

function openEditor(row?: PinDefinitionRow) {
  editingId.value = row?.id
  editingPdfRecord.value = Boolean(row?.fileMetadataId)
  Object.assign(form, {
    nodeCode: row?.nodeCode ?? '',
    pinNumber: row?.pinNumber ?? '',
    componentName: row?.componentName ?? '',
    definition: row?.definition ?? '',
  })
  formRef.value?.clearValidate()
  modalOpen.value = true
}

async function save() {
  if (saving.value || !projectId.value || !modelId.value) return
  const activeContext = context
  const scope = { projectId: projectId.value, vehicleModelId: modelId.value }
  const id = editingId.value
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  if (activeContext !== context || !modalOpen.value) return
  saving.value = true
  try {
    await savePinDefinition({ ...scope, ...form }, id)
    if (activeContext !== context) return
    modalOpen.value = false
    message.success('针脚定义已保存')
    await loadRows()
  } catch (error) {
    if (activeContext === context)
      message.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    if (activeContext === context) saving.value = false
  }
}

async function remove(row: PinDefinitionRow) {
  if (busy.value || !projectId.value || !modelId.value) return
  const activeContext = context
  deletingId.value = row.id
  try {
    await deletePinDefinition({ projectId: projectId.value, vehicleModelId: modelId.value }, row.id)
    if (activeContext !== context) return
    message.success('针脚定义已删除')
    if (rows.value.length === 1 && pageNum.value > 1) pageNum.value--
    await loadRows()
  } catch (error) {
    if (activeContext === context)
      message.error(error instanceof Error ? error.message : '删除失败')
  } finally {
    if (activeContext === context) deletingId.value = undefined
  }
}
</script>

<template>
  <div class="pin-definitions">
    <h2 class="pin-definitions__title">针脚定义</h2>
    <NoProjectResult v-if="!projectId" />
    <template v-else>
      <Card size="small">
        <Form layout="inline" class="pin-definitions__filters" @finish="search">
          <Form.Item label="车型">
            <Select
              v-model:value="modelId"
              :options="models"
              :loading="loadingModels"
              :disabled="loadingModels || !models.length"
              placeholder="请选择车型"
              allow-clear
              class="pin-definitions__model"
            />
          </Form.Item>
          <Form.Item label="图纸编号">
            <Input
              v-model:value="filters.nodeCode"
              placeholder="输入完整图纸编号"
              :maxlength="100"
              allow-clear
              :disabled="!modelId"
            />
          </Form.Item>
          <Form.Item label="功能定义">
            <Input
              v-model:value="filters.definition"
              placeholder="输入功能定义关键字"
              allow-clear
              :disabled="!modelId"
            />
          </Form.Item>
          <Form.Item>
            <Space>
              <Button
                type="primary"
                html-type="submit"
                :disabled="!modelId || busy"
                :loading="loading"
              >
                <template #icon><SearchOutlined /></template>查询
              </Button>
              <Button :disabled="!modelId || busy" @click="resetSearch">重置</Button>
            </Space>
          </Form.Item>
        </Form>
        <Alert v-if="modelError" type="error" :message="modelError" show-icon>
          <template #action><Button type="link" @click="modelRetry++">重试</Button></template>
        </Alert>
      </Card>
      <Card title="针脚定义列表" size="small">
        <template #extra>
          <Button type="primary" :disabled="!modelId || busy" @click="openEditor()">
            <template #icon><PlusOutlined /></template>新增
          </Button>
        </template>
        <Table
          row-key="id"
          :columns="columns"
          :data-source="rows"
          :loading="loading"
          :scroll="{ x: 1500 }"
          :pagination="{
            current: pageNum,
            pageSize,
            total,
            showSizeChanger: true,
            showTotal: (count: number) => `共 ${count} 条`,
          }"
          :locale="{ emptyText: modelId ? '暂无针脚定义' : '请选择车型以查看针脚定义' }"
          @change="changePage"
        >
          <template #bodyCell="{ column, record, text }">
            <template v-if="column.key === 'actions'">
              <Space>
                <Button
                  type="link"
                  size="small"
                  :disabled="busy"
                  @click="openEditor(record as PinDefinitionRow)"
                  >修改</Button
                >
                <Popconfirm
                  title="确定删除这条针脚定义？"
                  ok-text="删除"
                  cancel-text="取消"
                  :disabled="busy"
                  @confirm="remove(record as PinDefinitionRow)"
                >
                  <Button
                    type="link"
                    size="small"
                    danger
                    :disabled="busy"
                    :loading="deletingId === record.id"
                    >删除</Button
                  >
                </Popconfirm>
              </Space>
            </template>
            <template v-else-if="column.key === 'source'">
              <div v-if="record.fileMetadataId" class="pin-definitions__source">
                <span>{{ record.sourceFileName || '来源文件不可用' }}</span>
                <span v-if="record.pageNumber" class="pin-definitions__source-page"
                  >第 {{ record.pageNumber }} 页</span
                >
              </div>
              <template v-else>手动录入</template>
            </template>
            <Tag
              v-else-if="column.dataIndex === 'status'"
              :color="statusColors[text] ?? 'default'"
              >{{ text }}</Tag
            >
            <template v-else-if="column.dataIndex === 'updateTime'">{{
              text ? formatDateTime(text) : '-'
            }}</template>
            <template v-else>{{ text || '-' }}</template>
          </template>
        </Table>
      </Card>
    </template>
    <Modal
      v-model:open="modalOpen"
      :title="editingId ? '修改针脚定义' : '新增针脚定义'"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="saving"
      :closable="!saving"
      :mask-closable="!saving"
      :keyboard="!saving"
      :cancel-button-props="{ disabled: saving }"
      @ok="save"
    >
      <Alert
        v-if="editingPdfRecord"
        type="info"
        show-icon
        class="pin-definitions__source-note"
        message="此记录来自 PDF，重新保存该 PDF 的查询结果会覆盖本次修改。"
      />
      <Form ref="formRef" :model="form" :rules="rules" layout="vertical">
        <Form.Item label="图纸编号" name="nodeCode"
          ><Input v-model:value="form.nodeCode" :maxlength="100"
        /></Form.Item>
        <Form.Item label="针脚号" name="pinNumber"
          ><Input v-model:value="form.pinNumber" :maxlength="50" placeholder="例如 01、H1、1-2"
        /></Form.Item>
        <Form.Item label="器件名称" name="componentName"
          ><Input v-model:value="form.componentName" :maxlength="255"
        /></Form.Item>
        <Form.Item label="功能定义" name="definition"
          ><Input.TextArea v-model:value="form.definition" :rows="4" :maxlength="65535"
        /></Form.Item>
      </Form>
    </Modal>
  </div>
</template>

<style scoped>
.pin-definitions {
  display: grid;
  gap: 16px;
  min-width: 0;
}
.pin-definitions__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}
.pin-definitions__title::before {
  display: inline-block;
  width: 4px;
  height: 20px;
  margin-right: 10px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
  vertical-align: middle;
  content: '';
}
.pin-definitions__filters {
  gap: 12px 0;
}
.pin-definitions__model {
  min-width: 200px;
}
.pin-definitions__source-note {
  margin-bottom: 16px;
}
.pin-definitions__source {
  display: grid;
  gap: 4px;
  overflow-wrap: anywhere;
}
.pin-definitions__source-page {
  color: var(--vc-text-secondary);
  font-size: 13px;
}
@media (max-width: 768px) {
  .pin-definitions__filters :deep(.ant-form-item) {
    width: 100%;
    margin-right: 0;
  }
}
</style>
