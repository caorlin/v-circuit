<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Modal,
  Popconfirm,
  Select,
  Spin,
  Table,
  Tag,
  Upload,
} from 'ant-design-vue'
import {
  DeleteOutlined,
  DownloadOutlined,
  EditOutlined,
  InboxOutlined,
  PlusOutlined,
  UnorderedListOutlined,
  UploadOutlined,
} from '@ant-design/icons-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import type { UploadFile } from 'ant-design-vue/es/upload'
import {
  deleteApplianceList,
  deleteApplianceListItem,
  downloadApplianceTemplate,
  exportApplianceList,
  getApplianceList,
  getApplianceLists,
  updateApplianceList,
  uploadApplianceList,
} from '@/api/circuitApplianceListController'
import { getVehicleModelList } from '@/api/vehicleModelController'
import { toLongParam } from '@/utils/json'
import { buildXlsxBlob, invalidSheetNameReason } from '@/utils/xlsx-write'
import { useProjectStore } from '@/stores/project'
import NoProjectResult from '@/components/NoProjectResult.vue'
import type { BlobDownload } from '@/request'

const projectStore = useProjectStore()

/** 车型分组数据 */
interface VehicleModelGroup {
  vehicleModelId: number
  vehicleModelName: string
  lists: API.ApplianceListVO[]
  loading: boolean
}

const groups = ref<VehicleModelGroup[]>([])
const loading = ref(false)

/** 车型列表 */
const vehicleModelList = ref<API.VehicleModelVO[]>([])

const projectId = computed(() => projectStore.currentProjectId)

/** 主表列定义 */
const mainColumns = [
  { title: '车型', dataIndex: 'vehicleModelName', key: 'vehicleModelName', width: 200 },
  { title: '清单数量', key: 'listCount', width: 120 },
  { title: '操作', key: 'action', width: 170, fixed: 'right' as const },
]

/** 展开行中的清单表格列 */
const listColumns = [
  { title: '模块名称', dataIndex: 'moduleName', key: 'moduleName', width: 200 },
  { title: '操作', key: 'action', width: 160 },
]

async function fetchAll() {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    groups.value = []
    return
  }
  loading.value = true
  try {
    const vmRes = await getVehicleModelList(
      { projectId: toLongParam(pid) as number },
      { pageNum: 1, pageSize: 100 },
    )
    vehicleModelList.value = vmRes.data?.records ?? []

    const result: VehicleModelGroup[] = []
    for (const vm of vehicleModelList.value) {
      if (vm.id == null) continue
      result.push({
        vehicleModelId: vm.id,
        vehicleModelName: vm.modelName ?? `车型${vm.id}`,
        lists: [],
        loading: true,
      })
    }
    // 先渲染出行骨架，再并发拉取各车型清单；原先逐个 await，车型多时耗时线性增长
    groups.value = result
    await Promise.all(
      groups.value.map(async (group) => {
        try {
          const res = await getApplianceList({
            projectId: toLongParam(pid) as number,
            vehicleModelId: group.vehicleModelId,
          })
          group.lists = res.data ?? []
        } catch {
          group.lists = []
        } finally {
          group.loading = false
        }
      }),
    )
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取数据失败')
  } finally {
    loading.value = false
  }
}

watch(projectId, () => fetchAll(), { immediate: true })

/** 上传清单弹窗 */
const uploadModalOpen = ref(false)
const uploadSubmitting = ref(false)
const uploadVehicleModelId = ref<number | undefined>(undefined)
const uploadFileList = ref<UploadFile[]>([])
const selectedUploadFile = ref<File | null>(null)

const uploadVehicleModelOptions = computed(() =>
  vehicleModelList.value
    .filter((m) => m.id !== undefined && m.id !== null)
    .map((m) => ({ value: m.id as number, label: m.modelName ?? `车型${m.id}` })),
)

/** 允许的 Excel 扩展名 */
const EXCEL_ACCEPT = ['.xlsx', '.xls']
/** 单文件大小上限：50MB */
const EXCEL_MAX_SIZE = 50 * 1024 * 1024

const beforeUpload = (file: File) => {
  const lowerName = file.name.toLowerCase()
  const isExcel = EXCEL_ACCEPT.some((ext) => lowerName.endsWith(ext))
  if (!isExcel) {
    message.warning('仅支持 Excel 文件（.xlsx / .xls）')
    return Upload.LIST_IGNORE
  }
  if (file.size > EXCEL_MAX_SIZE) {
    message.warning('文件过大，请控制在 50MB 以内')
    return Upload.LIST_IGNORE
  }
  selectedUploadFile.value = file
  uploadFileList.value = [{ uid: `-${Date.now()}`, name: file.name, status: 'done' }]
  return false
}

const handleRemoveUploadFile = () => {
  selectedUploadFile.value = null
  uploadFileList.value = []
}

const openUploadModal = (vehicleModelId?: number) => {
  uploadVehicleModelId.value = vehicleModelId
  uploadModalOpen.value = true
}

const handleUpload = async () => {
  const pid = projectStore.currentProjectId
  const vmId = uploadVehicleModelId.value
  if (pid == null || vmId == null) {
    message.warning('请先选择车型')
    return
  }
  if (!selectedUploadFile.value) {
    message.warning('请先选择要上传的文件')
    return
  }
  uploadSubmitting.value = true
  try {
    // openapi2ts 生成的 uploadApplianceList 默认把 file 拆成查询参数并强制 JSON
    // Content-Type，文件内容发不出去；options 在生成代码中最后展开，这里通过它
    // 覆盖为 multipart FormData（request 对 FormData 不设 Content-Type，浏览器自动补边界）
    const formData = new FormData()
    formData.append('file', selectedUploadFile.value)
    await uploadApplianceList(
      {
        projectId: toLongParam(pid) as number,
        vehicleModelId: vmId,
      } as API.uploadApplianceListParams,
      {},
      { headers: {}, data: formData },
    )
    message.success('上传成功')
    uploadModalOpen.value = false
    handleRemoveUploadFile()
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '上传失败')
  } finally {
    uploadSubmitting.value = false
  }
}

/** 下载导入模板：取后端模板文件，保证表头 / 示例与导入解析口径完全一致 */
const downloadingTemplate = ref(false)

async function handleDownloadTemplate() {
  if (downloadingTemplate.value) return
  downloadingTemplate.value = true
  try {
    const res = (await downloadApplianceTemplate({
      responseType: 'blob',
      timeout: 60000,
    })) as BlobDownload
    // 文件名优先用后端 Content-Disposition 提供的，缺失时固定为「电器清单模板.xlsx」
    downloadBlob(res.blob, res.fileName || '电器清单模板.xlsx')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '模板下载失败')
  } finally {
    downloadingTemplate.value = false
  }
}

/** 重命名弹窗 */
const renameModalOpen = ref(false)
const renameFormRef = ref<FormInstance>()
const renameFormState = reactive<{ id?: number; applianceListName: string }>({
  id: undefined,
  applianceListName: '',
})
const renameSubmitting = ref(false)

const openRenameModal = (item: API.ApplianceListVO) => {
  renameFormState.id = item.id
  renameFormState.applianceListName = item.moduleName ?? ''
  renameModalOpen.value = true
}

const handleRename = async () => {
  try {
    await renameFormRef.value?.validate()
  } catch {
    return
  }
  renameSubmitting.value = true
  try {
    await updateApplianceList({
      id: renameFormState.id,
      applianceListName: renameFormState.applianceListName.trim(),
    })
    message.success('重命名成功')
    renameModalOpen.value = false
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '重命名失败')
  } finally {
    renameSubmitting.value = false
  }
}

async function handleDeleteList(id: number | undefined) {
  if (id == null) return
  try {
    await deleteApplianceList({ id })
    message.success('删除成功')
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

/** 清单项详情抽屉 */
const detailDrawerOpen = ref(false)
const detailLoading = ref(false)
const detailItems = ref<API.ApplianceListItemVO[]>([])
const detailTotal = ref(0)
const detailPage = ref(1)
const detailPageSize = ref(10)
const currentApplianceListId = ref<number | undefined>(undefined)
const currentApplianceListName = ref('')

const detailColumns = [
  { title: '清单名称', dataIndex: 'applianceListName', key: 'applianceListName', width: 120 },
  { title: '图纸编号', dataIndex: 'drawingNo', key: 'drawingNo', width: 120 },
  { title: '编号', dataIndex: 'number', key: 'number', width: 100 },
  { title: '元件/部件名称', dataIndex: 'partName', key: 'partName', width: 160 },
  { title: '针脚数量', dataIndex: 'pinCount', key: 'pinCount', width: 80 },
  {
    title: '元件类型',
    dataIndex: 'type',
    key: 'type',
    width: 120,
    customRender: ({ text }: { text?: string }) => text ?? '—',
  },
  { title: '说明', dataIndex: 'explanation', key: 'explanation', ellipsis: true },
  { title: '备注', dataIndex: 'remarks', key: 'remarks', ellipsis: true },
  { title: '创建者', dataIndex: 'creator', key: 'creator', width: 100 },
  { title: '操作', key: 'action', width: 110, fixed: 'right' as const },
]

async function openDetail(item: API.ApplianceListVO, vehicleModelId: number) {
  const pid = projectStore.currentProjectId
  if (pid == null || item.id == null) return
  currentApplianceListId.value = item.id
  currentApplianceListName.value = item.moduleName ?? ''
  detailDrawerOpen.value = true
  detailPage.value = 1
  await fetchDetailItems(vehicleModelId)
}

async function fetchDetailItems(vehicleModelId: number) {
  const pid = projectStore.currentProjectId
  if (pid == null || currentApplianceListId.value == null) return
  detailLoading.value = true
  try {
    const res = await getApplianceLists(
      { projectId: toLongParam(pid) as number, vehicleModelId },
      {
        pageNum: detailPage.value,
        pageSize: detailPageSize.value,
        applianceListId: currentApplianceListId.value,
      },
    )
    const data = res.data
    detailItems.value = data?.records ?? []
    detailTotal.value = data?.total ?? 0
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取清单详情失败')
  } finally {
    detailLoading.value = false
  }
}

const onDetailPageChange = (pagination: { current?: number; pageSize?: number }) => {
  detailPage.value = pagination.current ?? 1
  detailPageSize.value = pagination.pageSize ?? 10
  const vmId = currentVehicleModelId()
  if (vmId) fetchDetailItems(vmId)
}

async function handleDeleteItem(id: number | undefined) {
  if (id == null) return
  try {
    await deleteApplianceListItem({ id })
    message.success('删除成功')
    const vmId = currentVehicleModelId()
    if (vmId) await fetchDetailItems(vmId)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

/* ------------------------------ 清单项 新增 / 修改 ------------------------------ */

/**
 * 后端没有清单项的写接口，所以新增/修改走「整表重建」：
 * 拉全量行 → 改一行 → 前端生成同名 sheet 的 Excel → upload 接口导入 → 删掉旧清单。
 * 代价是清单与行的 id 会变（页面无感知），旧数据在上传成功前不会动。
 */

/** 元件类型下拉：与后端 CircuitNodeTypeEnum 的中文描述一一对应（导入时按描述转枚举码） */
const NODE_TYPE_OPTIONS = ['元件', '绞接点', '对插件', '接地点', '部分节点', '保险盒', '电源'].map(
  (label) => ({ value: label, label }),
)

/** Excel 表头：与后端 ApplianceListTableHeader 的 @ExcelProperty 同名同序 */
const ITEM_EXCEL_HEADER = ['图纸编号', '编号', '名称', '针脚', '类型', '说明', '备注']

interface ApplianceItemForm {
  drawingNo: string
  number: string
  partName: string
  pinCount: string
  type?: string
  explanation: string
  remarks: string
}

const itemModalOpen = ref(false)
const itemFormRef = ref<FormInstance>()
const itemSubmitting = ref(false)
/** 有值 = 修改这一行；无值 = 新增 */
const editingItemId = ref<string | undefined>(undefined)
const itemFormState = reactive<ApplianceItemForm>({
  drawingNo: '',
  number: '',
  partName: '',
  pinCount: '',
  type: undefined,
  explanation: '',
  remarks: '',
})

function resetItemForm() {
  itemFormState.drawingNo = ''
  itemFormState.number = ''
  itemFormState.partName = ''
  itemFormState.pinCount = ''
  itemFormState.type = undefined
  itemFormState.explanation = ''
  itemFormState.remarks = ''
}

function openAddItemModal() {
  resetItemForm()
  editingItemId.value = undefined
  itemModalOpen.value = true
}

function openEditItemModal(record: API.ApplianceListItemVO) {
  resetItemForm()
  itemFormState.drawingNo = record.drawingNo ?? ''
  itemFormState.number = record.number ?? ''
  itemFormState.partName = record.partName ?? ''
  itemFormState.pinCount = record.pinCount ?? ''
  // 列表接口已把类型码翻成中文描述；未知取值原样回填，保证保存时不被抹掉
  itemFormState.type = record.type ?? undefined
  itemFormState.explanation = record.explanation ?? ''
  itemFormState.remarks = record.remarks ?? ''
  editingItemId.value = record.id == null ? undefined : String(record.id)
  itemModalOpen.value = true
}

/** 当前明细对应的车型 id（按清单 id 反查） */
function currentVehicleModelId(): number | undefined {
  return groups.value.find((g) => g.lists.some((l) => l.id === currentApplianceListId.value))
    ?.vehicleModelId
}

/** 该清单的全量行（分页只加载了一页，重建需要全部） */
async function fetchAllDetailItems(vmId: number): Promise<API.ApplianceListItemVO[]> {
  const pid = projectStore.currentProjectId
  if (pid == null || currentApplianceListId.value == null) return []
  const pageSize = 500
  const params = { projectId: toLongParam(pid) as number, vehicleModelId: vmId }
  const first = await getApplianceLists(params, {
    pageNum: 1,
    pageSize,
    applianceListId: currentApplianceListId.value,
  })
  const total = first.data?.total ?? 0
  let rows = first.data?.records ?? []
  for (let page = 2; rows.length < total; page += 1) {
    const res = await getApplianceLists(params, {
      pageNum: page,
      pageSize,
      applianceListId: currentApplianceListId.value,
    })
    const records = res.data?.records ?? []
    if (!records.length) break
    rows = rows.concat(records)
  }
  return rows
}

function itemToExcelRow(item: API.ApplianceListItemVO): string[] {
  return [
    item.drawingNo ?? '',
    item.number ?? '',
    item.partName ?? '',
    item.pinCount ?? '',
    item.type ?? '',
    item.explanation ?? '',
    item.remarks ?? '',
  ]
}

async function handleSaveItem() {
  try {
    await itemFormRef.value?.validate()
  } catch {
    return
  }
  const pid = projectStore.currentProjectId
  const vmId = currentVehicleModelId()
  if (pid == null || vmId == null || currentApplianceListId.value == null) return
  const sheetName = currentApplianceListName.value
  const nameError = invalidSheetNameReason(sheetName)
  if (nameError) {
    message.warning(nameError)
    return
  }
  itemSubmitting.value = true
  try {
    const all = await fetchAllDetailItems(vmId)
    const rows: string[][] = [ITEM_EXCEL_HEADER, ...all.map(itemToExcelRow)]
    const edited: string[] = [
      itemFormState.drawingNo.trim(),
      itemFormState.number.trim(),
      itemFormState.partName.trim(),
      itemFormState.pinCount.trim(),
      itemFormState.type ?? '',
      itemFormState.explanation.trim(),
      itemFormState.remarks.trim(),
    ]
    const index =
      editingItemId.value == null
        ? -1
        : all.findIndex((row) => String(row.id) === editingItemId.value)
    if (index >= 0) {
      rows[index + 1] = edited
    } else {
      rows.push(edited)
    }

    const blob = buildXlsxBlob(sheetName, rows)
    const formData = new FormData()
    formData.append('file', new File([blob], `${sheetName}.xlsx`, { type: blob.type }))
    await uploadApplianceList(
      { projectId: toLongParam(pid) as number, vehicleModelId: vmId } as API.uploadApplianceListParams,
      {},
      { headers: {}, data: formData },
    )

    const oldListId = currentApplianceListId.value
    try {
      await deleteApplianceList({ id: oldListId })
    } catch {
      message.warning('数据已保存，但旧清单没删掉，请在列表里手动删除同名清单')
    }
    itemModalOpen.value = false
    message.success('已保存')
    await fetchAll()
    // 抽屉重新指向同名的新清单
    const fresh = groups.value
      .find((g) => g.vehicleModelId === vmId)
      ?.lists.find((l) => l.moduleName === sheetName)
    if (fresh?.id != null) {
      currentApplianceListId.value = fresh.id
      await fetchDetailItems(vmId)
    } else {
      detailDrawerOpen.value = false
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    itemSubmitting.value = false
  }
}

/* ------------------------------ 按车型导出 ------------------------------ */

/** 正在导出的车型 id（驱动按钮 loading） */
const exportingVehicleModelId = ref<number | undefined>(undefined)

/** 文件名里的非法字符换成「_」 */
function safeFileName(name: string): string {
  return (name || '车型').replace(/[\\/:*?"<>|]/g, '_').trim() || '车型'
}

/** 导出文件名的日期串（YYYYMMDD，本地时区） */
function dateStamp(): string {
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}`
}

function downloadBlob(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  // 同步 revoke 会让部分浏览器来不及接手下载而中断，推迟到下一次事件循环
  setTimeout(() => URL.revokeObjectURL(url), 0)
}

/** 按车型导出：后端一个清单写一个 sheet，前端只管下载 */
async function handleExportVehicleModel(record: Record<string, any>) {
  const pid = projectStore.currentProjectId
  if (pid == null) return
  const vehicleModelId: number = record.vehicleModelId
  exportingVehicleModelId.value = vehicleModelId
  try {
    const res = (await exportApplianceList(
      {
        projectId: toLongParam(pid) as number,
        vehicleModelId: vehicleModelId as number,
      },
      { responseType: 'blob', timeout: 60000 },
    )) as BlobDownload
    // 文件名优先用后端 Content-Disposition 提供的，缺失时按「车型-电器清单-日期」兜底
    downloadBlob(
      res.blob,
      res.fileName ||
        `${safeFileName(String(record.vehicleModelName ?? ''))}-电器清单-${dateStamp()}.xlsx`,
    )
    message.success('导出成功')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    exportingVehicleModelId.value = undefined
  }
}
</script>

<template>
  <div class="appliance-page">
    <div class="appliance-page__toolbar">
      <h2 class="appliance-page__title">清单配置</h2>
      <div class="appliance-page__toolbar-actions">
        <Button :loading="downloadingTemplate" @click="handleDownloadTemplate">
          <template #icon>
            <DownloadOutlined />
          </template>
          下载模板
        </Button>
        <Button type="primary" @click="openUploadModal()">
          <template #icon>
            <UploadOutlined />
          </template>
          上传清单
        </Button>
      </div>
    </div>

    <Spin :spinning="loading">
      <NoProjectResult v-if="projectId == null" />

      <Table
        v-else
        :data-source="groups"
        :columns="mainColumns"
        row-key="vehicleModelId"
        :locale="{ emptyText: '暂无车型数据' }"
        :pagination="false"
        size="middle"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'listCount'">
            <Tag v-if="record.lists.length" color="blue">{{ record.lists.length }} 个清单</Tag>
            <Tag v-else color="default">暂无清单</Tag>
          </template>
          <template v-if="column.key === 'action'">
            <Button
              type="link"
              size="small"
              :loading="exportingVehicleModelId === record.vehicleModelId"
              title="导出该车型全部清单"
              @click="handleExportVehicleModel(record)"
            >
              <template #icon>
                <DownloadOutlined />
              </template>
              导出
            </Button>
            <Button type="link" size="small" @click="openUploadModal(record.vehicleModelId)">
              <template #icon>
                <UploadOutlined />
              </template>
              上传
            </Button>
          </template>
        </template>

        <template #expandedRowRender="{ record }">
          <Spin :spinning="record.loading">
            <Table
              :data-source="record.lists"
              :columns="listColumns"
              row-key="id"
              :locale="{ emptyText: '该车型暂无电器清单' }"
              :pagination="false"
              size="small"
              class="appliance-page__sub-table"
            >
              <template #bodyCell="{ column, record: listItem }">
                <template v-if="column.key === 'action'">
                  <Button
                    type="link"
                    size="small"
                    @click="openDetail(listItem, record.vehicleModelId)"
                  >
                    <template #icon>
                      <UnorderedListOutlined />
                    </template>
                    明细
                  </Button>
                  <Button
                    type="link"
                    size="small"
                    title="重命名清单"
                    aria-label="重命名清单"
                    @click="openRenameModal(listItem)"
                  >
                    <template #icon>
                      <EditOutlined />
                    </template>
                  </Button>
                  <Popconfirm
                    title="确认删除该清单？"
                    ok-text="删除"
                    cancel-text="取消"
                    @confirm="handleDeleteList(listItem.id)"
                  >
                    <Button type="link" size="small" danger title="删除清单" aria-label="删除清单">
                      <template #icon>
                        <DeleteOutlined />
                      </template>
                    </Button>
                  </Popconfirm>
                </template>
              </template>
            </Table>
          </Spin>
        </template>
      </Table>
    </Spin>

    <!-- 上传清单弹窗 -->
    <Modal
      v-model:open="uploadModalOpen"
      title="上传电器清单"
      ok-text="上传"
      cancel-text="取消"
      :confirm-loading="uploadSubmitting"
      @ok="handleUpload"
      @cancel="handleRemoveUploadFile"
    >
      <Form layout="vertical">
        <Form.Item label="选择车型" required>
          <Select
            v-model:value="uploadVehicleModelId"
            :options="uploadVehicleModelOptions"
            placeholder="请选择车型"
            not-found-content="暂无可选车型"
          />
        </Form.Item>
        <Form.Item label="上传文件" required>
          <Upload.Dragger
            :file-list="uploadFileList"
            :before-upload="beforeUpload"
            :max-count="1"
            accept=".xlsx,.xls"
            @remove="handleRemoveUploadFile"
          >
            <p class="ant-upload-drag-icon">
              <InboxOutlined />
            </p>
            <p class="ant-upload-text">点击或拖拽文件到此区域上传</p>
            <p class="ant-upload-hint">支持 Excel 文件导入（.xlsx / .xls）</p>
          </Upload.Dragger>
        </Form.Item>
      </Form>
    </Modal>

    <!-- 重命名弹窗 -->
    <Modal
      v-model:open="renameModalOpen"
      title="重命名清单"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="renameSubmitting"
      @ok="handleRename"
    >
      <Form ref="renameFormRef" :model="renameFormState" layout="vertical">
        <Form.Item
          name="applianceListName"
          label="清单名称"
          :rules="[{ required: true, message: '请输入清单名称' }]"
        >
          <Input v-model:value="renameFormState.applianceListName" placeholder="请输入清单名称" />
        </Form.Item>
      </Form>
    </Modal>

    <!-- 清单明细抽屉 -->
    <Drawer
      v-model:open="detailDrawerOpen"
      :title="`清单明细 - ${currentApplianceListName}`"
      :width="900"
      destroy-on-close
    >
      <template #extra>
        <Button type="primary" size="small" @click="openAddItemModal">
          <template #icon>
            <PlusOutlined />
          </template>
          新增一项
        </Button>
      </template>
      <Table
        :data-source="detailItems"
        :columns="detailColumns"
        :pagination="{
          current: detailPage,
          pageSize: detailPageSize,
          total: detailTotal,
          showSizeChanger: true,
          showTotal: (total: number) => `共 ${total} 条`,
        }"
        :loading="detailLoading"
        row-key="id"
        size="small"
        :scroll="{ x: 1200 }"
        @change="onDetailPageChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'action'">
            <Button
              type="text"
              size="small"
              title="修改该项"
              aria-label="修改该项"
              @click="openEditItemModal(record)"
            >
              <template #icon>
                <EditOutlined />
              </template>
            </Button>
            <Popconfirm
              title="确认删除该项？"
              ok-text="删除"
              cancel-text="取消"
              @confirm="handleDeleteItem(record.id)"
            >
              <Button type="text" size="small" danger title="删除该项" aria-label="删除该项">
                <template #icon>
                  <DeleteOutlined />
                </template>
              </Button>
            </Popconfirm>
          </template>
        </template>
      </Table>
    </Drawer>

    <!-- 清单项 新增 / 修改 弹窗 -->
    <Modal
      v-model:open="itemModalOpen"
      :title="editingItemId ? '修改清单项' : '新增清单项'"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="itemSubmitting"
      @ok="handleSaveItem"
    >
      <Form ref="itemFormRef" :model="itemFormState" layout="vertical">
        <div class="appliance-page__item-form">
          <Form.Item label="图纸编号">
            <Input v-model:value="itemFormState.drawingNo" placeholder="如 D2700A" />
          </Form.Item>
          <Form.Item
            label="编号"
            name="number"
            :rules="[{ required: true, message: '请输入编号' }]"
          >
            <Input v-model:value="itemFormState.number" placeholder="如 CN15" />
          </Form.Item>
          <Form.Item label="元件/部件名称" class="appliance-page__item-form-full">
            <Input v-model:value="itemFormState.partName" placeholder="如 车载冰箱" />
          </Form.Item>
          <Form.Item label="针脚数量">
            <Input v-model:value="itemFormState.pinCount" placeholder="如 5" />
          </Form.Item>
          <Form.Item label="元件类型">
            <Select
              v-model:value="itemFormState.type"
              :options="NODE_TYPE_OPTIONS"
              placeholder="请选择元件类型"
              allow-clear
            />
          </Form.Item>
          <Form.Item
            label="说明"
            class="appliance-page__item-form-full"
            extra="填「删除」的行会按已删除导入，不再出现在明细里"
          >
            <Input v-model:value="itemFormState.explanation" placeholder="如 沿用 / 新增" />
          </Form.Item>
          <Form.Item label="备注" class="appliance-page__item-form-full">
            <Input v-model:value="itemFormState.remarks" placeholder="选填" />
          </Form.Item>
        </div>
        <div class="appliance-page__item-hint">
          保存后会按最新内容重新生成这份清单（其他清单不受影响，行的创建者记为当前账号）。
        </div>
      </Form>
    </Modal>
  </div>
</template>

<style scoped>
.appliance-page__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.appliance-page__toolbar-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.appliance-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.appliance-page__title::before {
  content: '';
  display: inline-block;
  width: 4px;
  height: 20px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
  vertical-align: middle;
  margin-right: 10px;
}

.appliance-page__sub-table {
  margin: 0;
}

/* 清单项表单：两列排布，名称/说明/备注跨整行 */
.appliance-page__item-form {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 12px;
}

.appliance-page__item-form-full {
  grid-column: 1 / -1;
}

.appliance-page__item-form :deep(.ant-form-item) {
  margin-bottom: 12px;
}

.appliance-page__item-hint {
  font-size: 12px;
  line-height: 1.5;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
}

.appliance-page__sub-table :deep(.ant-table-thead > tr > th) {
  background: var(--vc-bg-subtle);
}
</style>
