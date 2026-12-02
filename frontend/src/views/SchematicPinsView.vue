<script setup lang="ts">
import { computed, onScopeDispose, ref, watch } from 'vue'
import {
  Alert,
  Button,
  Card,
  Input,
  message,
  Radio,
  Select,
  Spin,
  Table,
  Tag,
  Upload,
} from 'ant-design-vue'
import {
  DownloadOutlined,
  SaveOutlined,
  SearchOutlined,
  UploadOutlined,
} from '@ant-design/icons-vue'
import { getVehicleModelOption } from '@/api/vehicleModelController'
import NoProjectResult from '@/components/NoProjectResult.vue'
import { BusinessError, ERROR_CODE } from '@/request'
import { useProjectStore } from '@/stores/project'
import { formatDateTime } from '@/utils/datetime'
import { toLongParam } from '@/utils/json'
import {
  downloadSchematicNodeTemplate,
  exportSchematicPins,
  importSchematicNodeCodes,
  listSchematicPdfs,
  querySchematicPins,
  saveSchematicPins,
  uploadSchematicPdf,
  type SchematicPdf,
  type SchematicPinRow,
} from '@/utils/schematic-pins'

const MAX_UPLOAD_SIZE = 20 * 1024 * 1024
const projectStore = useProjectStore()
const projectId = computed(() => projectStore.currentProjectId?.toString())
const vehicleModelId = ref<string>()
const vehicleModels = ref<{ value: string; label: string }[]>([])
const loadingModels = ref(false)
const modelsError = ref('')
const modelsRetry = ref(0)

const pdfFiles = ref<SchematicPdf[]>([])
const selectedPdfId = ref<string>()
const loadingPdfs = ref(false)
const pdfsError = ref('')
const pdfsRetry = ref(0)
const nodeInput = ref('')
const nodeCodes = computed(() =>
  nodeInput.value
    .split(/\r\n|[\r\n]/)
    .map((code) => code.trim())
    .filter(Boolean),
)
const queryResult = ref<{
  fileMetadataId: string
  nodeCodes: readonly string[]
  rows: SchematicPinRow[]
} | null>(null)
const tableRows = computed(() =>
  (queryResult.value?.rows ?? []).map((row, index) => ({ ...row, key: index })),
)
const columns = [
  { title: '图纸编号', dataIndex: 'nodeCode', width: 115 },
  { title: '器件名称', dataIndex: 'componentName', width: 170 },
  { title: '针脚号', dataIndex: 'pinNumber', width: 90 },
  { title: '定义', dataIndex: 'definition' },
  { title: 'PDF 页码', dataIndex: 'pageNumber', width: 95 },
  { title: '状态', dataIndex: 'status', width: 170 },
]
const statusColors: Record<string, string> = {
  已找到: 'success',
  未找到节点: 'default',
  仅找到跨页引用: 'warning',
  未识别针脚定义: 'warning',
  '定义冲突，待复核': 'error',
}

type Operation = 'upload' | 'import-nodes' | 'download-template' | 'query' | 'export' | 'save'
const operation = ref<Operation | null>(null)
let fileContext = 0

watch(
  [projectId, vehicleModelId],
  () => {
    fileContext++
    operation.value = null
    selectedPdfId.value = undefined
    pdfFiles.value = []
    pdfsError.value = ''
  },
  { flush: 'sync' },
)

watch(
  selectedPdfId,
  () => {
    queryResult.value = null
  },
  { flush: 'sync' },
)

onScopeDispose(() => {
  fileContext++
})

watch(
  [projectId, modelsRetry],
  async ([id], _, onCleanup) => {
    let current = true
    onCleanup(() => {
      current = false
    })

    vehicleModelId.value = undefined
    vehicleModels.value = []
    modelsError.value = ''
    loadingModels.value = Boolean(id)
    if (!id) return

    try {
      const { data } = await getVehicleModelOption({ projectId: toLongParam(id) as number })
      if (!current) return

      vehicleModels.value = (data ?? [])
        .filter((model) => model.id != null)
        .map((model) => ({
          value: String(model.id),
          label: model.modelName ?? `车型${model.id}`,
        }))
    } catch (error) {
      if (current) {
        modelsError.value = error instanceof Error ? error.message : '获取车型失败'
      }
    } finally {
      if (current) loadingModels.value = false
    }
  },
  { immediate: true, flush: 'sync' },
)

watch([projectId, vehicleModelId, pdfsRetry], async ([pid, modelId], _, onCleanup) => {
  const context = fileContext
  let current = true
  const isCurrent = () => current && context === fileContext
  onCleanup(() => {
    current = false
  })

  pdfsError.value = ''
  loadingPdfs.value = Boolean(pid && modelId)
  if (!pid || !modelId) return

  try {
    const files = await listSchematicPdfs(pid, modelId, isCurrent)
    if (!isCurrent()) return

    pdfFiles.value = files
    if (!files.some((file) => file.id === selectedPdfId.value)) {
      selectedPdfId.value = undefined
    }
  } catch (error) {
    if (isCurrent()) {
      pdfsError.value = error instanceof Error ? error.message : '获取原理图列表失败'
    }
  } finally {
    if (isCurrent()) loadingPdfs.value = false
  }
})

async function runOperation(
  name: Operation,
  failureMessage: string,
  action: (isCurrent: () => boolean) => Promise<void>,
) {
  if (operation.value) return

  const context = fileContext
  const isCurrent = () => context === fileContext
  operation.value = name
  try {
    await action(isCurrent)
  } catch (error) {
    if (!isCurrent()) return
    if (error instanceof BusinessError && error.code === ERROR_CODE.NOT_LOGIN_ERROR) return

    if (
      (name === 'query' || name === 'export' || name === 'save') &&
      error instanceof BusinessError &&
      error.code === ERROR_CODE.NOT_FOUND_ERROR
    ) {
      selectedPdfId.value = undefined
      pdfsRetry.value++
      message.error(`${error.message}，请重新选择或上传原理图 PDF`)
    } else if (error instanceof Error && error.name === 'AbortError') {
      message.error(`${failureMessage}，请求超时，请重试`)
    } else {
      message.error(error instanceof Error ? error.message : failureMessage)
    }
  } finally {
    if (isCurrent()) operation.value = null
  }
}

function beforeUpload(file: File) {
  const pid = projectId.value
  const modelId = vehicleModelId.value
  if (!pid || !modelId || loadingPdfs.value || operation.value) return false

  if (!/\.pdf$/i.test(file.name)) {
    message.error('请选择原理图 PDF 文件')
    return false
  }
  if (file.size > MAX_UPLOAD_SIZE) {
    message.error('PDF 文件大小不能超过 20 MB')
    return false
  }

  void runOperation('upload', '上传原理图失败', async (isCurrent) => {
    const metadata = await uploadSchematicPdf(pid, modelId, file)
    if (!isCurrent()) return

    pdfFiles.value = [
      {
        id: metadata.id,
        name: metadata.originalName || file.name,
        createTime: metadata.createTime,
      },
      ...pdfFiles.value.filter((pdf) => pdf.id !== metadata.id),
    ]
    selectedPdfId.value = metadata.id
  })
  return false
}

function beforeNodeExcelUpload(file: File) {
  if (operation.value) return false
  if (!/\.xlsx?$/i.test(file.name)) {
    message.error('请选择 .xlsx 或 .xls 文件')
    return false
  }
  if (file.size > MAX_UPLOAD_SIZE) {
    message.error('Excel 文件大小不能超过 20 MB')
    return false
  }

  void runOperation('import-nodes', '导入图纸编号 Excel 失败', async (isCurrent) => {
    const codes = await importSchematicNodeCodes(file)
    if (!isCurrent()) return

    nodeInput.value = codes.join('\n')
    message.success(`已导入 ${codes.length} 个图纸编号`)
  })
  return false
}

async function handleQuery() {
  const fileMetadataId = selectedPdfId.value
  const codes = [...nodeCodes.value]
  if (!fileMetadataId || !codes.length || loadingPdfs.value) return

  await runOperation('query', '查询针脚失败', async (isCurrent) => {
    const rows = await querySchematicPins(fileMetadataId, codes)
    if (isCurrent()) {
      queryResult.value = { fileMetadataId, nodeCodes: codes, rows }
    }
  })
}

function saveExcelDownload(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 0)
}

async function handleDownloadTemplate() {
  await runOperation('download-template', '下载图纸编号模板失败', async (isCurrent) => {
    const { blob, fileName } = await downloadSchematicNodeTemplate()
    if (isCurrent()) saveExcelDownload(blob, fileName || '图纸编号导入模板.xlsx')
  })
}

async function handleExport() {
  const result = queryResult.value
  if (!result?.rows.length || loadingPdfs.value) return

  await runOperation('export', '导出针脚明细失败', async (isCurrent) => {
    const { blob, fileName } = await exportSchematicPins(result.fileMetadataId, result.nodeCodes)
    if (isCurrent()) saveExcelDownload(blob, fileName || '针脚明细.xlsx')
  })
}

async function handleSave() {
  const result = queryResult.value
  if (!result?.rows.length || loadingPdfs.value) return

  // 沿用已展示结果的文件和编号，输入框后续编辑不会改变本次保存范围。
  await runOperation('save', '保存针脚定义失败', async (isCurrent) => {
    const saved = await saveSchematicPins(result.fileMetadataId, result.nodeCodes)
    if (isCurrent()) {
      message.success(`已保存 ${saved.nodeCount} 个节点，共 ${saved.savedCount} 条结果`)
    }
  })
}
</script>

<template>
  <div class="schematic-pins">
    <h2 class="schematic-pins__title">针脚查询</h2>
    <NoProjectResult v-if="!projectId" />
    <template v-else>
      <Card size="small">
        <div class="schematic-pins__form">
          <div class="schematic-pins__fields">
            <label for="pin-vehicle-model">车型</label>
            <Select
              id="pin-vehicle-model"
              v-model:value="vehicleModelId"
              :options="vehicleModels"
              :loading="loadingModels"
              :disabled="loadingModels || !vehicleModels.length"
              :placeholder="
                !loadingModels && !modelsError && !vehicleModels.length
                  ? '当前项目暂无车型'
                  : '请选择车型'
              "
              allow-clear
            />
            <Alert v-if="modelsError" type="error" :message="modelsError" show-icon>
              <template #action>
                <Button type="link" size="small" @click="modelsRetry++">重试</Button>
              </template>
            </Alert>
            <div class="schematic-pins__upload">
              <span id="pin-file-list-label" class="schematic-pins__label">原理图文件</span>
              <Upload
                accept=".pdf,application/pdf"
                :before-upload="beforeUpload"
                :file-list="[]"
                :show-upload-list="false"
                :disabled="!vehicleModelId || loadingPdfs || operation !== null"
              >
                <Button
                  :disabled="
                    !vehicleModelId || loadingPdfs || (operation !== null && operation !== 'upload')
                  "
                  :loading="operation === 'upload'"
                >
                  <template #icon><UploadOutlined /></template>
                  上传 PDF
                </Button>
              </Upload>
              <span class="schematic-pins__hint">单个 PDF，最大 20 MB</span>
            </div>
            <Alert v-if="pdfsError" type="error" :message="pdfsError" show-icon>
              <template #action>
                <Button
                  type="link"
                  size="small"
                  :disabled="operation !== null"
                  @click="pdfsRetry++"
                >
                  重试
                </Button>
              </template>
            </Alert>
            <div v-if="loadingPdfs" class="schematic-pins__file-state" role="status">
              <Spin size="small" /> 正在加载原理图
            </div>
            <Radio.Group
              v-else-if="pdfFiles.length"
              v-model:value="selectedPdfId"
              aria-labelledby="pin-file-list-label"
              class="schematic-pins__file-list"
              :disabled="operation !== null"
            >
              <Radio
                v-for="pdf in pdfFiles"
                :key="pdf.id"
                :value="pdf.id"
                class="schematic-pins__file"
              >
                <span class="schematic-pins__filename">{{ pdf.name }}</span>
                <span v-if="pdf.createTime" class="schematic-pins__hint">{{
                  formatDateTime(pdf.createTime)
                }}</span>
              </Radio>
            </Radio.Group>
            <div v-else-if="!pdfsError" class="schematic-pins__file-state">
              {{ vehicleModelId ? '该车型暂无已上传的原理图' : '请选择车型以查看原理图' }}
            </div>
          </div>
          <div class="schematic-pins__fields">
            <label for="pin-node-codes">图纸编号</label>
            <Input.TextArea
              id="pin-node-codes"
              v-model:value="nodeInput"
              placeholder="每行一个图纸编号"
              :rows="4"
              :disabled="operation === 'import-nodes'"
            />
            <div class="schematic-pins__upload">
              <Upload
                accept=".xlsx,.xls"
                :before-upload="beforeNodeExcelUpload"
                :file-list="[]"
                :show-upload-list="false"
                :disabled="operation !== null"
              >
                <Button
                  :disabled="operation !== null && operation !== 'import-nodes'"
                  :loading="operation === 'import-nodes'"
                >
                  <template #icon><UploadOutlined /></template>
                  导入图纸编号 Excel
                </Button>
              </Upload>
              <Button
                :disabled="operation !== null && operation !== 'download-template'"
                :loading="operation === 'download-template'"
                @click="handleDownloadTemplate"
              >
                <template #icon><DownloadOutlined /></template>
                下载模板
              </Button>
              <span class="schematic-pins__hint">
                支持 .xlsx 和 .xls。首个工作表 A1 为「图纸编号」，从 A2 开始填写。
              </span>
            </div>
            <div>
              <Button
                type="primary"
                :disabled="
                  !selectedPdfId ||
                  !nodeCodes.length ||
                  loadingPdfs ||
                  (operation !== null && operation !== 'query')
                "
                :loading="operation === 'query'"
                @click="handleQuery"
              >
                <template #icon><SearchOutlined /></template>
                查询针脚
              </Button>
            </div>
          </div>
        </div>
      </Card>
      <Card title="针脚明细" size="small">
        <template #extra>
          <div class="schematic-pins__result-actions">
            <Button
              :disabled="
                !tableRows.length || loadingPdfs || (operation !== null && operation !== 'export')
              "
              :loading="operation === 'export'"
              @click="handleExport"
            >
              <template #icon><DownloadOutlined /></template>
              导出 Excel
            </Button>
            <Button
              type="primary"
              :disabled="
                !tableRows.length || loadingPdfs || (operation !== null && operation !== 'save')
              "
              :loading="operation === 'save'"
              @click="handleSave"
            >
              <template #icon><SaveOutlined /></template>
              保存
            </Button>
          </div>
        </template>
        <Table
          size="middle"
          :columns="columns"
          :data-source="tableRows"
          :pagination="{ pageSize: 15, hideOnSinglePage: true, showSizeChanger: false }"
          :scroll="{ x: 780 }"
          :loading="operation === 'query'"
          :locale="{ emptyText: queryResult ? '没有返回针脚明细' : '查询结果将在此显示' }"
        >
          <template #bodyCell="{ column, text }">
            <Tag v-if="column.dataIndex === 'status'" :color="statusColors[text] ?? 'default'">
              {{ text }}
            </Tag>
          </template>
        </Table>
      </Card>
    </template>
  </div>
</template>

<style scoped>
.schematic-pins {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 16px;
}

.schematic-pins__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.schematic-pins__result-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.schematic-pins__title::before {
  display: inline-block;
  width: 4px;
  height: 20px;
  margin-right: 10px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
  vertical-align: middle;
  content: '';
}

.schematic-pins__form {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px 32px;
  padding: 4px;
}

.schematic-pins__fields {
  display: grid;
  align-content: start;
  gap: 8px;
}

.schematic-pins__fields > label,
.schematic-pins__label {
  color: var(--vc-text);
  font-weight: 500;
}

.schematic-pins__upload {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}

.schematic-pins__file-list {
  display: grid;
  max-height: 240px;
  overflow: auto;
  border: 1px solid var(--vc-border);
  border-radius: var(--vc-radius-sm);
}

.schematic-pins__file {
  align-items: flex-start;
  margin: 0;
  padding: 8px 10px;
}

.schematic-pins__file + .schematic-pins__file {
  border-top: 1px solid var(--vc-border);
}

.schematic-pins__file :deep(.ant-radio) {
  margin-top: 2px;
}

.schematic-pins__file :deep(.ant-radio + span) {
  min-width: 0;
}

.schematic-pins__file-state {
  color: var(--vc-text-secondary);
  font-size: 13px;
}

.schematic-pins__filename {
  display: block;
  color: var(--vc-text);
  overflow-wrap: anywhere;
}

.schematic-pins__hint {
  color: var(--vc-text-secondary);
  font-size: 13px;
}

@media (max-width: 768px) {
  .schematic-pins__form {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
