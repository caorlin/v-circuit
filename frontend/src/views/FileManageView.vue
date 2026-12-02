<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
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
  Upload,
} from 'ant-design-vue'
import {
  DeleteOutlined,
  DownloadOutlined,
  EyeOutlined,
  InboxOutlined,
  UploadOutlined,
} from '@ant-design/icons-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import type { UploadFile } from 'ant-design-vue/es/upload'
import { deleteFile, download, getArchiveFileById, getFileList } from '@/api/fileController'
import { getVehicleModelList } from '@/api/vehicleModelController'
import request from '@/request'
import type { BlobDownload } from '@/request'
import { toLongParam, type LongId } from '@/utils/json'
import { formatDateTime } from '@/utils/datetime'
import { ARCHIVE_FILE_TYPE } from '@/utils/circuit'
import { useProjectStore } from '@/stores/project'
import NoProjectResult from '@/components/NoProjectResult.vue'

const projectStore = useProjectStore()

const projectId = computed(() => projectStore.currentProjectId)

const fileList = ref<API.CircuitFileVO[]>([])
const loading = ref(false)

/** 前端分页（文件列表接口返回全量列表） */
const pageNum = ref(1)
const pageSize = ref(10)

/** 搜索条件：车型选项来自当前项目的车型查询 */
const searchForm = reactive({
  fileName: '',
  fileStatus: undefined as string | undefined,
  parseStatus: undefined as string | undefined,
  vehicleModelId: undefined as LongId | undefined,
})

/** 文件状态映射（对应后端 FileStatusEnum：pending/uploading/uploaded/extracting/completed/failed） */
const fileStatusMap: Record<string, { label: string; color: string }> = {
  pending: { label: '待处理', color: 'default' },
  uploading: { label: '上传中', color: 'processing' },
  uploaded: { label: '上传完成', color: 'success' },
  extracting: { label: '解压中', color: 'processing' },
  completed: { label: '已完成', color: 'success' },
  failed: { label: '失败', color: 'error' },
}

/** 解析状态映射（仅 PDF 文件） */
const parseStatusMap: Record<string, { label: string; color: string }> = {
  none: { label: '未解析', color: 'default' },
  parsing: { label: '解析中', color: 'processing' },
  completed: { label: '解析完成', color: 'success' },
  failed: { label: '解析失败', color: 'error' },
}

/** 文件类型映射（后端仅支持 PDF 与压缩包两种类型） */
const fileTypeMap: Record<string, { label: string; color: string }> = {
  pdf: { label: 'PDF', color: 'blue' },
  archive: { label: '压缩包', color: 'purple' },
}

/** 是否为压缩包文件（可查看解压文件详情），与后端 FileTypeEnum.ARCHIVE 保持一致 */
function isArchiveFile(fileType?: string) {
  return fileType != null && fileType.toLowerCase() === ARCHIVE_FILE_TYPE
}

const fileStatusOptions = Object.entries(fileStatusMap).map(([value, { label }]) => ({
  value,
  label,
}))
const parseStatusOptions = Object.entries(parseStatusMap).map(([value, { label }]) => ({
  value,
  label,
}))

/** 车型列表：用于展示车型名称与上传时选择 */
const vehicleModelList = ref<API.VehicleModelVO[]>([])
const vehicleModelLoading = ref(false)
const vehicleModelNameMap = computed(() => {
  const map = new Map<string, string>()
  for (const model of vehicleModelList.value) {
    if (model.id != null) {
      map.set(String(model.id), model.modelName ?? `车型${model.id}`)
    }
  }
  return map
})
const vehicleModelOptions = computed(() =>
  vehicleModelList.value
    .filter((model) => model.id !== undefined && model.id !== null)
    .map((model) => ({
      value: model.id as LongId,
      label: model.modelName ?? `车型${model.id}`,
    })),
)

async function fetchVehicleModels() {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    vehicleModelList.value = []
    return
  }
  vehicleModelLoading.value = true
  try {
    const res = await getVehicleModelList(
      { projectId: toLongParam(pid) as number },
      { pageNum: 1, pageSize: 100 },
    )
    vehicleModelList.value = res.data?.records ?? []
  } catch {
    vehicleModelList.value = []
  } finally {
    vehicleModelLoading.value = false
  }
}

async function fetchAll() {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    fileList.value = []
    return
  }
  loading.value = true
  try {
    const res = await getFileList({
      projectId: toLongParam(pid) as number,
      fileName: searchForm.fileName || undefined,
      fileStatus: searchForm.fileStatus || undefined,
      parseStatus: searchForm.parseStatus || undefined,
      vehicleModelId: toLongParam(searchForm.vehicleModelId) as number | undefined,
    })
    fileList.value = res.data ?? []
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取文件列表失败')
  } finally {
    loading.value = false
  }
}

watch(
  projectId,
  () => {
    pageNum.value = 1
    // 切换项目后车型列表变化，重置车型筛选项避免残留上一项目的车型 id
    searchForm.vehicleModelId = undefined
    fetchAll()
    fetchVehicleModels()
  },
  { immediate: true },
)

/** 当前页数据：接口返回全量列表，前端分页 */
const pagedList = computed(() =>
  fileList.value.slice((pageNum.value - 1) * pageSize.value, pageNum.value * pageSize.value),
)

const onTableChange = (pag: { current?: number; pageSize?: number }) => {
  pageNum.value = pag.current ?? 1
  pageSize.value = pag.pageSize ?? 10
}

function handleSearch() {
  pageNum.value = 1
  fetchAll()
}

function handleReset() {
  searchForm.fileName = ''
  searchForm.fileStatus = undefined
  searchForm.parseStatus = undefined
  searchForm.vehicleModelId = undefined
  handleSearch()
}

/** 下载文件（后端目前仅支持解析后的 Excel 文件） */
async function handleDownload(record: API.CircuitFileVO) {
  if (record.id == null) return
  try {
    const res = (await download(
      { id: toLongParam(record.id) as number },
      { responseType: 'blob' },
    )) as BlobDownload
    const url = URL.createObjectURL(res.blob)
    const link = document.createElement('a')
    link.href = url
    // 文件名优先用后端 Content-Disposition 提供的，缺失时回退列表里的文件名
    link.download = res.fileName || record.filename || '文件下载'
    link.click()
    // 同步 revoke 会让部分浏览器来不及接手下载而中断，推迟到下一次事件循环
    setTimeout(() => URL.revokeObjectURL(url), 0)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '下载失败')
  }
}

/** 删除文件 */
async function handleDelete(id: number | string | undefined) {
  if (id == null) return
  try {
    await deleteFile({ id: toLongParam(id) as number })
    message.success('删除成功')
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

/** 压缩包解压文件详情弹窗 */
const archiveModalOpen = ref(false)
const archiveLoading = ref(false)
const archiveFileList = ref<API.FileMetadataVO[]>([])
const archiveModalTitle = ref('解压文件详情')

/** 压缩包文件详情列 */
const archiveColumns = [
  {
    title: '序号',
    key: 'index',
    width: 70,
    customRender: ({ index }: { index: number }) => index + 1,
  },
  { title: '原始文件名', dataIndex: 'originalName', key: 'originalName', ellipsis: true },
  { title: '文件来源', dataIndex: 'sourceFile', key: 'sourceFile', width: 180, ellipsis: true },
  { title: '解析状态', key: 'parseStatus', width: 100 },
  {
    title: '创建时间',
    dataIndex: 'createTime',
    key: 'createTime',
    width: 180,
    customRender: ({ text }: { text?: string }) => formatDateTime(text),
  },
]

/** 查看压缩包解压文件详情 */
async function handleViewArchive(record: API.CircuitFileVO) {
  if (record.id == null || record.fileType == null) return
  archiveModalOpen.value = true
  archiveModalTitle.value = `解压文件详情 - ${record.filename ?? ''}`
  archiveLoading.value = true
  archiveFileList.value = []
  try {
    const res = await getArchiveFileById({
      id: toLongParam(record.id) as number,
      fileType: record.fileType,
    })
    archiveFileList.value = res.data ?? []
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取解压文件详情失败')
  } finally {
    archiveLoading.value = false
  }
}

const columns = [
  {
    title: '序号',
    key: 'index',
    width: 80,
    customRender: ({ index }: { index: number }) =>
      (pageNum.value - 1) * pageSize.value + index + 1,
  },
  { title: '文件名称', dataIndex: 'filename', key: 'filename', ellipsis: true },
  { title: '文件类型', dataIndex: 'fileType', key: 'fileType', width: 100 },
  { title: '上传人', dataIndex: 'username', key: 'username', width: 120 },
  { title: '绑定车型', key: 'vehicleModel', width: 200, ellipsis: true },
  { title: '文件状态', key: 'status', width: 100 },
  { title: '解析状态', key: 'parseStatus', width: 100 },
  {
    title: '创建时间',
    dataIndex: 'createTime',
    key: 'createTime',
    width: 180,
    customRender: ({ text }: { text?: string }) => formatDateTime(text),
  },
  { title: '操作', key: 'action', width: 220, fixed: 'right' as const },
]

/** 上传文件弹窗 */
const uploadModalOpen = ref(false)
const uploadSubmitting = ref(false)
const uploadFormRef = ref<FormInstance>()
const uploadFormState = reactive<{ vehicleModelId?: LongId }>({ vehicleModelId: undefined })
const uploadFileList = ref<UploadFile[]>([])
const selectedFile = ref<File | null>(null)

const uploadRules = {
  vehicleModelId: [{ required: true, message: '请选择车型', trigger: 'change' as const }],
}

function openUploadModal() {
  if (projectStore.currentProjectId == null) {
    message.warning('请先在右上角选择项目')
    return
  }
  uploadModalOpen.value = true
}

function resetUploadForm() {
  uploadFormState.vehicleModelId = undefined
  selectedFile.value = null
  uploadFileList.value = []
  uploadFormRef.value?.clearValidate()
}

/** 拦截 antd 自动上传，由表单提交时统一处理 */
const beforeUpload = (file: File) => {
  selectedFile.value = file
  uploadFileList.value = [{ uid: `-${Date.now()}`, name: file.name, status: 'done' }]
  return false
}

const handleRemoveFile = () => {
  selectedFile.value = null
  uploadFileList.value = []
}

async function handleUpload() {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    return
  }
  if (!selectedFile.value) {
    message.warning('请先选择要上传的文件')
    return
  }
  try {
    await uploadFormRef.value?.validate()
  } catch {
    return
  }

  uploadSubmitting.value = true
  try {
    const formData = new FormData()
    formData.append('file', selectedFile.value)
    await request<API.BaseResponseFileMetadataVO>(
      `/file/upload/${toLongParam(pid)}/${toLongParam(uploadFormState.vehicleModelId)}`,
      {
        method: 'POST',
        data: formData,
      },
    )
    message.success('上传成功')
    uploadModalOpen.value = false
    resetUploadForm()
    await fetchAll()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '上传失败，请稍后重试')
  } finally {
    uploadSubmitting.value = false
  }
}
</script>

<template>
  <div class="file-manage-page">
    <div class="file-manage-page__toolbar">
      <h2 class="file-manage-page__title">文件管理</h2>
      <Button type="primary" @click="openUploadModal">
        <template #icon>
          <UploadOutlined />
        </template>
        上传文件
      </Button>
    </div>

    <!-- 条件查询 -->
    <div class="file-manage-page__search">
      <Form layout="inline">
        <Form.Item label="文件名称">
          <Input
            v-model:value="searchForm.fileName"
            placeholder="请输入文件名称"
            allow-clear
            style="width: 200px"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="文件状态">
          <Select
            v-model:value="searchForm.fileStatus"
            placeholder="请选择文件状态"
            allow-clear
            :options="fileStatusOptions"
            style="width: 150px"
          />
        </Form.Item>
        <Form.Item label="解析状态">
          <Select
            v-model:value="searchForm.parseStatus"
            placeholder="请选择解析状态"
            allow-clear
            :options="parseStatusOptions"
            style="width: 150px"
          />
        </Form.Item>
        <Form.Item label="绑定车型">
          <Select
            v-model:value="searchForm.vehicleModelId"
            placeholder="请选择车型"
            allow-clear
            :loading="vehicleModelLoading"
            :options="vehicleModelOptions"
            style="width: 200px"
            not-found-content="当前项目暂无车型"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </div>

    <Spin :spinning="loading">
      <NoProjectResult v-if="projectId == null" />

      <Table
        v-else
        :data-source="pagedList"
        :columns="columns"
        row-key="id"
        :locale="{ emptyText: '暂无文件数据' }"
        :pagination="{
          current: pageNum,
          pageSize: pageSize,
          total: fileList.length,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
        }"
        :scroll="{ x: 1200 }"
        size="middle"
        @change="onTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'vehicleModel'">
            {{ vehicleModelNameMap.get(String(record.vehicleModelId)) ?? '-' }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="fileStatusMap[record.status]?.color ?? 'default'">
              {{ fileStatusMap[record.status]?.label ?? record.status ?? '-' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'fileType'">
            <Tag :color="fileTypeMap[record.fileType?.toLowerCase()]?.color ?? 'default'">
              {{ fileTypeMap[record.fileType?.toLowerCase()]?.label ?? record.fileType ?? '-' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'parseStatus'">
            <Tag :color="parseStatusMap[record.parseStatus]?.color ?? 'default'">
              {{ parseStatusMap[record.parseStatus]?.label ?? record.parseStatus ?? '-' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Button
              v-if="isArchiveFile(record.fileType)"
              type="link"
              size="small"
              @click="handleViewArchive(record)"
            >
              <template #icon>
                <EyeOutlined />
              </template>
              查看
            </Button>
            <Button type="link" size="small" @click="handleDownload(record)">
              <template #icon>
                <DownloadOutlined />
              </template>
              下载
            </Button>
            <Popconfirm
              title="确认删除该文件？"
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

    <!-- 上传文件弹窗 -->
    <Modal
      v-model:open="uploadModalOpen"
      title="上传文件"
      ok-text="上传"
      cancel-text="取消"
      :confirm-loading="uploadSubmitting"
      @ok="handleUpload"
      @cancel="resetUploadForm"
    >
      <Form ref="uploadFormRef" :model="uploadFormState" :rules="uploadRules" layout="vertical">
        <Form.Item name="vehicleModelId" label="绑定车型">
          <Select
            v-model:value="uploadFormState.vehicleModelId"
            :options="vehicleModelOptions"
            :loading="vehicleModelLoading"
            placeholder="请选择车型"
            not-found-content="暂无可选车型"
          />
        </Form.Item>

        <Form.Item label="选择文件" required>
          <Upload.Dragger
            :file-list="uploadFileList"
            :before-upload="beforeUpload"
            :max-count="1"
            @remove="handleRemoveFile"
          >
            <p class="ant-upload-drag-icon">
              <InboxOutlined />
            </p>
            <p class="ant-upload-text">点击或拖拽文件到此区域上传</p>
            <p class="ant-upload-hint">支持 PDF / 压缩包，单文件上传</p>
          </Upload.Dragger>
        </Form.Item>
      </Form>
    </Modal>

    <!-- 压缩包解压文件详情弹窗 -->
    <Modal v-model:open="archiveModalOpen" :title="archiveModalTitle" :footer="null" width="720px">
      <Spin :spinning="archiveLoading">
        <Table
          :data-source="archiveFileList"
          :columns="archiveColumns"
          row-key="id"
          :locale="{ emptyText: '暂无解压文件数据' }"
          :pagination="false"
          size="small"
          :scroll="{ x: 700 }"
        >
          <template #bodyCell="{ column, record: archiveRecord }">
            <template v-if="column.key === 'parseStatus'">
              <Tag :color="parseStatusMap[archiveRecord.parseStatus]?.color ?? 'default'">
                {{
                  parseStatusMap[archiveRecord.parseStatus]?.label ??
                  archiveRecord.parseStatus ??
                  '-'
                }}
              </Tag>
            </template>
          </template>
        </Table>
      </Spin>
    </Modal>
  </div>
</template>

<style scoped>
.file-manage-page__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.file-manage-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.file-manage-page__title::before {
  content: '';
  display: inline-block;
  width: 4px;
  height: 20px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
  vertical-align: middle;
  margin-right: 10px;
}

.file-manage-page__search {
  margin-bottom: 16px;
}
</style>
