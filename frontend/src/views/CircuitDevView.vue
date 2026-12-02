<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Spin,
  Table,
  Tabs,
  Tag,
  Upload,
  type UploadFile,
} from 'ant-design-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import {
  ArrowLeftOutlined,
  DownloadOutlined,
  EditOutlined,
  InboxOutlined,
  PlusOutlined,
  UploadOutlined,
} from '@ant-design/icons-vue'
import {
  deleteCircuitDockingPlugin,
  deleteCircuitWire,
  exportCircuitDockingPlugin,
  exportCircuitWire,
  getCircuitDockingPluginList,
  insertCircuitWire,
  listCircuitWires,
  saveCircuitDockingPlugin,
  updateCircuitDockingPlugin,
  updateCircuitWire,
  uploadCircuitDockingPlugin,
  uploadCircuitWires,
  validCircuitWires,
} from '@/api/circuitController'
import { useProjectStore } from '@/stores/project'
import { toLongParam } from '@/utils/json'
import { formatDateTime } from '@/utils/datetime'
import { downloadCircuitDockingTemplate, downloadCircuitWireTemplate } from '@/utils/circuit'
import type { BlobDownload } from '@/request'
import WireColorSelect from '@/components/WireColorSelect.vue'

const route = useRoute()
const router = useRouter()
const projectStore = useProjectStore()

const diagramId = computed(() => String(route.params.diagramId ?? ''))
const diagramName = computed(() => String(route.query.name ?? route.query.diagramName ?? '电路图开发'))
const vehicleModelName = computed(() => String(route.query.vehicleModelName ?? ''))
/** 车型 id：由电路图列表跳转时经 query 带入，校验接口（/circuit/wires/valid/{projectId}/{vehicleModelId}）需要 */
const vehicleModelId = computed(() => {
  const raw = route.query.vehicleModelId
  return raw == null || raw === '' ? '' : String(raw)
})

/** 状态标签：开发页头部展示 */
const STATUS_META: Record<string, { color: string; text: string }> = {
  NOT_STARTED: { color: 'default', text: '未开始' },
  IN_PROGRESS: { color: 'processing', text: '进行中' },
  COMPLETED: { color: 'success', text: '已完成' },
  FAILED: { color: 'error', text: '失败' },
}

function goBack() {
  router.push({ name: 'circuit' })
}

/* ============ Tab 1：线束接线列表 ============ */
const wireLoading = ref(false)
const wireData = ref<API.CircuitWiresVO[]>([])
const wireTotal = ref(0)
const wirePageNum = ref(1)
const wirePageSize = ref(10)

const wireColumns = [
  { title: '线号', dataIndex: 'wireNo', key: 'wireNo', ellipsis: true },
  { title: 'From 节点', dataIndex: 'fromNode', key: 'fromNode' },
  { title: 'From 孔位', dataIndex: 'fromPin', key: 'fromPin' },
  { title: 'To 节点', dataIndex: 'toNode', key: 'toNode' },
  { title: 'To 孔位', dataIndex: 'toPin', key: 'toPin' },
  {
    title: '线色',
    dataIndex: 'wireColor',
    key: 'wireColor',
    width: 90,
    customRender: ({ text }: { text?: string }) => {
      if (!text) return '—'
      const isHex = /^#?[0-9a-fA-F]{3,8}$/.test(text.trim())
      if (isHex) {
        const color = text.trim().startsWith('#') ? text.trim() : `#${text.trim()}`
        return h('span', { style: 'display:inline-flex;align-items:center;gap:6px' }, [
          h('span', {
            style: `display:inline-block;width:12px;height:12px;border-radius:3px;background:${color};border:1px solid rgba(0,0,0,0.15)`,
          }),
          text,
        ])
      }
      return text
    },
  },
  { title: '线径', dataIndex: 'wireDiameter', key: 'wireDiameter', width: 80 },
  { title: '线规', dataIndex: 'wireGauge', key: 'wireGauge', width: 80 },
  { title: '模块代码', dataIndex: 'moduleCode', key: 'moduleCode' },
  {
    title: '创建人',
    dataIndex: 'creator',
    key: 'creator',
    width: 110,
    customRender: ({ text }: { text?: string }) => text ?? '—',
  },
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
  {
    title: '操作',
    key: 'action',
    width: 140,
    customRender: ({ record }: { record: API.CircuitWiresVO }) =>
      h('span', { class: 'circuit-dev__row-actions' }, [
        h(
          Button,
          { type: 'link', size: 'small', onClick: () => openWireEdit(record) },
          { default: () => '编辑' },
        ),
        h(
          Button,
          { type: 'link', size: 'small', danger: true, onClick: () => handleWireDelete(record) },
          { default: () => '删除' },
        ),
      ]),
  },
]

async function fetchWires() {
  const did = diagramId.value
  if (!did) {
    wireData.value = []
    wireTotal.value = 0
    return
  }
  wireLoading.value = true
  try {
    // 后端 listCircuitWires 现按电路图 id 查询（CircuitWiresQueryRequest.diagramId）
    const res = await listCircuitWires({
      pageNum: wirePageNum.value,
      pageSize: wirePageSize.value,
      // Long ID 按字符串透传：禁止 Number() 转换（2095781372815057000 这类雪花 ID 会丢精度）；
      // toLongParam 校验合法数字串后原样返回，由 request 层序列化为字符串发往后端
      diagramId: toLongParam(did) as number,
    })
    wireData.value = res.data?.records ?? []
    wireTotal.value = Number(res.data?.total ?? 0)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取线束接线列表失败')
  } finally {
    wireLoading.value = false
  }
}

function onWireTableChange(pag: { current?: number; pageSize?: number }) {
  wirePageNum.value = pag.current ?? 1
  wirePageSize.value = pag.pageSize ?? 10
  fetchWires()
}

/* ============ 通用：Excel 拖拽导入（各 Tab 复用） ============ */
const MAX_UPLOAD_SIZE = 50 * 1024 * 1024 // 50MB

/**
 * 生成一套「拖拽/点击选择 Excel → 确认上传」的状态与方法。
 * @param upload 实际上传动作（由调用方按各自端点构造 FormData）
 * @param onSuccess 上传成功后的回调（一般为刷新对应列表并回到第 1 页）
 */
function useExcelImport(upload: (file: File) => Promise<unknown>, onSuccess?: () => void) {
  const open = ref(false)
  const uploading = ref(false)
  const file = ref<File | null>(null)
  const fileList = ref<UploadFile[]>([])

  /** 校验：仅允许 .xlsx / .xls，且不超过 50MB；返回 false 阻止 antd 自动上传 */
  function beforeUpload(f: File) {
    const name = f.name.toLowerCase()
    const isExcel = name.endsWith('.xlsx') || name.endsWith('.xls')
    if (!isExcel) {
      message.error('仅支持 .xlsx / .xls 格式的 Excel 文件')
      return Upload.LIST_IGNORE
    }
    if (f.size > MAX_UPLOAD_SIZE) {
      message.error('文件大小不能超过 50MB')
      return Upload.LIST_IGNORE
    }
    file.value = f
    fileList.value = [{ uid: `import-${Date.now()}`, name: f.name, status: 'done' }]
    return false
  }

  function clear() {
    file.value = null
    fileList.value = []
  }

  function reset() {
    open.value = false
    clear()
  }

  function openModal() {
    if (!diagramId.value) {
      message.warning('电路图信息缺失，无法导入')
      return
    }
    clear()
    open.value = true
  }

  async function submit() {
    const f = file.value
    if (!f) {
      message.warning('请先选择 Excel 文件')
      return
    }
    if (!diagramId.value) {
      message.warning('电路图信息缺失，无法导入')
      return
    }
    uploading.value = true
    try {
      await upload(f)
      message.success('导入成功')
      reset()
      onSuccess?.()
    } catch (error) {
      message.error(error instanceof Error ? error.message : '导入失败')
    } finally {
      uploading.value = false
    }
  }

  return { open, uploading, file, fileList, beforeUpload, clear, reset, openModal, submit }
}

/* ---- 线束接线导入（Excel，支持拖拽） ---- */
const {
  open: wireImportOpen,
  uploading: wireUploading,
  file: wireImportFile,
  fileList: wireImportFileList,
  beforeUpload: beforeWireImport,
  clear: onWireImportRemove,
  reset: resetWireImport,
  openModal: openWireImport,
  submit: handleWireImport,
} = useExcelImport(
  (file) => {
    const formData = new FormData()
    formData.append('file', file)
    // 上传端点 POST /circuit/wires/upload/{diagramId}；
    // options 在生成代码中最后展开，可覆盖 data/headers 为 multipart（request 层对 FormData 不设置 Content-Type）
    return uploadCircuitWires(
      { diagramId: diagramId.value as unknown as number },
      {},
      { headers: {}, data: formData },
    )
  },
  () => {
    wirePageNum.value = 1
    fetchWires()
  },
)

/* ---- 导入前校验（POST /circuit/wires/valid/{projectId}/{vehicleModelId}，multipart file） ----
 * 后端返回问题清单（线号重复 / 清单不存在该节点 / 未知的导线颜色 / 未知的连接关系 /
 * 未知的针脚数量 / 针脚数量超过限制）：先展示再决定是否强制导入。
 * file 经 FormData 发送；request 层对 FormData 不设置 Content-Type，由浏览器带 boundary。 */
const wireValidOpen = ref(false)
const wireValidLoading = ref(false)
const wireValidIssues = ref<API.WireImportIssueVO[]>([])

/** 问题分类的中文标题：文案与后端 WireImportIssueEnum 的 type 一一对应。
 * 按 code 联合类型逐个列全，后端新增问题码（swagger 重生成后）漏配会直接编译不过，
 * 而不是在界面上退化成「其他问题」。 */
const WIRE_ISSUE_LABEL: Record<NonNullable<API.WireImportIssueVO['code']>, string> = {
  WIRE_NO_DUPLICATED: '线号存在重复',
  APPLIANCE_NOT_FOUND: '清单不存在该节点',
  WIRE_COLOR_NOT_FOUND: '未知的导线颜色',
  WIRE_CONNECTION_NOT_FOUND: '未知的连接关系',
  WIRE_PIN_COUNT_NOT_FOUND: '未知的针脚数量',
  WIRE_PIN_COUNT_EXCEEDED: '针脚数量超过限制',
  WIRE_PIN_DEFINITION_NOT_FOUND: '节点针脚定义未保存',
}

/** 标题取值：兼容后端下发了前端还没收录的码 */
function wireIssueLabel(code?: string): string {
  return (code && WIRE_ISSUE_LABEL[code as keyof typeof WIRE_ISSUE_LABEL]) || '其他问题'
}

/** 用于在 Excel 中定位的一行文本：`第 N 行 · 序号 M · 列 · 值` */
function wireIssueLocation(issue: API.WireImportIssueVO): string {
  const parts: string[] = [`第 ${issue.rowNo ?? '?'} 行`]
  if (issue.number != null) parts.push(`序号 ${issue.number}`)
  if (issue.column) parts.push(issue.column)
  return parts.join(' · ')
}

/** 确认导入：关闭校验弹窗，走原上传流程 */
function confirmForceWireImport() {
  wireValidOpen.value = false
  handleWireImport()
}

/**
 * 返回修改：关闭校验弹窗，回到导入弹窗并清空已选文件。
 * 注意不能直接用 resetWireImport——它只处理导入弹窗（wireImportOpen），
 * 不会关掉校验弹窗（wireValidOpen），表现为「点了没反应」。
 */
function backToModifyWireImport() {
  wireValidOpen.value = false
  wireValidIssues.value = []
  onWireImportRemove()
  message.info('请修改 Excel 后重新选择文件')
}

/**
 * 导入前置校验：调 validCircuitWires 拿问题清单。
 * - 校验请求失败（网络/后端异常）→ 提示并中止，不静默放行；
 * - 有问题 → 打开问题清单弹窗，由用户选「返回修改」或「仍然导入」；
 * - 无问题 → 直接上传。
 */
async function runWireValidThenImport(file: File) {
  if (!vehicleModelId.value) {
    message.warning('缺少车型信息，无法校验，请从电路图列表重新进入本页')
    return
  }
  wireValidLoading.value = true
  try {
    const formData = new FormData()
    formData.append('file', file)
    const res = await validCircuitWires(
      {
        projectId: String(projectStore.currentProjectId ?? '') as unknown as number,
        vehicleModelId: vehicleModelId.value as unknown as number,
      },
      {},
      { headers: {}, data: formData },
    )
    const issues = res.data ?? []
    if (issues.length === 0) {
      message.success('校验通过，开始导入')
      await handleWireImport()
      return
    }
    wireValidIssues.value = issues
    wireValidOpen.value = true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '校验失败，请稍后重试')
  } finally {
    wireValidLoading.value = false
  }
}

/** 覆盖「开始导入」：先校验再上传（useExcelImport 的 submit 无文件时自行提示） */
async function handleWireImportWithValid() {
  const f = wireImportFile.value
  if (!f) {
    message.warning('请先选择 Excel 文件')
    return
  }
  if (!diagramId.value) {
    message.warning('电路图信息缺失，无法导入')
    return
  }
  await runWireValidThenImport(f)
}

/* ---- 线束接线新增/编辑弹窗 ---- */
const wireEditMode = ref<'add' | 'edit'>('edit')
const wireModalTitle = computed(() => (wireEditMode.value === 'add' ? '新增线束接线' : '编辑线束接线'))
const wireEditOpen = ref(false)
const wireFormRef = ref<FormInstance>()

/** 必填校验：线号与连接信息（From/To 节点、孔位）必填；线缆参数选填。针脚定义由独立页面管理。 */
const wireFormRules = {
  wireNo: [{ required: true, message: '请输入线号', trigger: 'blur' as const }],
  fromNode: [{ required: true, message: '请输入 From 节点', trigger: 'blur' as const }],
  fromPin: [{ required: true, message: '请输入 From 孔位', trigger: 'blur' as const }],
  toNode: [{ required: true, message: '请输入 To 节点', trigger: 'blur' as const }],
  toPin: [{ required: true, message: '请输入 To 孔位', trigger: 'blur' as const }],
}
const wireSubmitting = ref(false)
const editRecord = ref<API.CircuitWiresVO | null>(null)
const wireFormState = reactive<{
  wireNo?: string
  fromNode?: string
  fromPin?: string
  toNode?: string
  toPin?: string
  wireDiameter?: number
  wireColor?: string
  wireGauge?: string
  moduleCode?: string
}>({
  wireNo: undefined,
  fromNode: undefined,
  fromPin: undefined,
  toNode: undefined,
  toPin: undefined,
  wireDiameter: undefined,
  wireColor: undefined,
  wireGauge: undefined,
  moduleCode: undefined,
})

function openWireEdit(record: API.CircuitWiresVO) {
  wireEditMode.value = 'edit'
  editRecord.value = record
  Object.assign(wireFormState, {
    wireNo: record.wireNo,
    fromNode: record.fromNode,
    fromPin: record.fromPin,
    toNode: record.toNode,
    toPin: record.toPin,
    wireDiameter: record.wireDiameter,
    wireColor: record.wireColor,
    wireGauge: record.wireGauge,
    moduleCode: record.moduleCode,
  })
  wireEditOpen.value = true
}

const resetWireForm = () => {
  editRecord.value = null
  Object.assign(wireFormState, {
    wireNo: undefined,
    fromNode: undefined,
    fromPin: undefined,
    toNode: undefined,
    toPin: undefined,
    wireDiameter: undefined,
    wireColor: undefined,
    wireGauge: undefined,
    moduleCode: undefined,
  })
  wireFormRef.value?.clearValidate()
}

/** 新增线束接线：复用编辑弹窗，清空表单（保存走 handleWireSave 的 add 分支） */
function openWireAdd() {
  wireEditMode.value = 'add'
  resetWireForm()
  wireEditOpen.value = true
}

async function handleWireSave() {
  // 必填项（线号 + 连接信息）校验不通过则不继续
  try {
    await wireFormRef.value?.validate()
  } catch {
    return
  }
  wireSubmitting.value = true
  try {
    // 仅提交线束字段，针脚定义由独立页面管理。
    const formFields = {
      wireNo: wireFormState.wireNo,
      fromNode: wireFormState.fromNode,
      fromPin: wireFormState.fromPin,
      toNode: wireFormState.toNode,
      toPin: wireFormState.toPin,
      wireDiameter: wireFormState.wireDiameter,
      wireColor: wireFormState.wireColor,
      wireGauge: wireFormState.wireGauge,
      moduleCode: wireFormState.moduleCode,
    }
    const isAdd = wireEditMode.value === 'add'
    if (isAdd) {
      // 新增线束接线：POST /circuit/wires/insert/{diagramId}，仅写入线束本体字段
      await insertCircuitWire(
        { diagramId: diagramId.value as unknown as number },
        { ...formFields },
      )
    } else {
      const record = editRecord.value
      if (record == null || record.id == null) return
      // 编辑线束接线：PUT /circuit/update/wires
      await updateCircuitWire({ id: record.id, ...formFields })
    }
    message.success(isAdd ? '新增成功' : '保存成功')
    wireEditOpen.value = false
    resetWireForm()
    // 新增后回第一页，便于看到新记录；编辑保持当前页
    if (isAdd) wirePageNum.value = 1
    await fetchWires()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    wireSubmitting.value = false
  }
}

/** 删除线束接线：确认后 DELETE /circuit/wires/delete，成功后刷新列表 */
function handleWireDelete(record: API.CircuitWiresVO) {
  if (record.id == null) {
    message.warning('该行缺少 id，无法删除')
    return
  }
  Modal.confirm({
    title: `确定删除线束接线「${record.wireNo ?? ''}」吗？`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    // 返回 Promise：删除期间确认框按钮自带 loading，完成（或失败提示后）自动关闭
    onOk: async () => {
      try {
        // DeleteRequest.id：线束接线 id（Long 精度经 toLongParam 透传）
        await deleteCircuitWire({ id: toLongParam(record.id) as number })
        message.success('删除成功')
        // 当前页仅剩这一条且不是第一页时回退一页，避免删后空页
        if (wireData.value.length === 1 && wirePageNum.value > 1) {
          wirePageNum.value -= 1
        }
        await fetchWires()
      } catch (error) {
        message.error(error instanceof Error ? error.message : '删除失败，请稍后重试')
      }
    },
  })
}

/* ============ Tab 2：对插关系列表 ============ */
const matingLoading = ref(false)
const matingData = ref<API.CircuitDockingPluginVO[]>([])
const matingTotal = ref(0)
const matingPageNum = ref(1)
const matingPageSize = ref(10)

const matingColumns = [
  { title: '电路图名称', dataIndex: 'diagramName', key: 'diagramName', ellipsis: true },
  { title: '线束名称A', dataIndex: 'harnessNameA', key: 'harnessNameA', ellipsis: true },
  { title: '插件A', dataIndex: 'connectorA', key: 'connectorA', width: 140 },
  {
    title: '连接符',
    dataIndex: 'connectorSymbol',
    key: 'connectorSymbol',
    width: 80,
    align: 'center' as const,
    customRender: ({ text }: { text?: string }) => text ?? '—',
  },
  { title: '线束名称B', dataIndex: 'harnessNameB', key: 'harnessNameB', ellipsis: true },
  { title: '插件B', dataIndex: 'connectorB', key: 'connectorB', width: 140 },
  {
    title: '创建人',
    dataIndex: 'creator',
    key: 'creator',
    width: 110,
    customRender: ({ text }: { text?: string }) => text ?? '—',
  },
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
  {
    title: '操作',
    key: 'action',
    width: 140,
    customRender: ({ record }: { record: API.CircuitDockingPluginVO }) =>
      h('span', { class: 'circuit-dev__row-actions' }, [
        h(
          Button,
          { type: 'link', size: 'small', onClick: () => openMatingEdit(record) },
          { default: () => '编辑' },
        ),
        h(
          Button,
          { type: 'link', size: 'small', danger: true, onClick: () => handleMatingDelete(record) },
          { default: () => '删除' },
        ),
      ]),
  },
]

async function fetchMatings() {
  const did = diagramId.value
  if (!did) {
    matingData.value = []
    matingTotal.value = 0
    return
  }
  matingLoading.value = true
  try {
    // 后端接口：POST /circuit/docking/plugin/list/{diagramId}，body 仅分页/排序
    const res = await getCircuitDockingPluginList(
      { diagramId: did as unknown as number },
      { pageNum: matingPageNum.value, pageSize: matingPageSize.value },
    )
    matingData.value = res.data?.records ?? []
    // 后端 total 可能为字符串，antd Pagination 要求 Number
    matingTotal.value = Number(res.data?.total ?? 0)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取对插关系列表失败')
  } finally {
    matingLoading.value = false
  }
}

function onMatingTableChange(pag: { current?: number; pageSize?: number }) {
  matingPageNum.value = pag.current ?? 1
  matingPageSize.value = pag.pageSize ?? 10
  fetchMatings()
}

/* ---- 对插关系新增/编辑弹窗（新增→save、编辑→update；删除由行内按钮直接走 handleMatingDelete） ---- */
const MATING_CONNECTOR_SYMBOL = '《'
const matingEditOpen = ref(false)
const matingSubmitting = ref(false)
const matingEditMode = ref<'add' | 'edit'>('edit')
const matingEditRecord = ref<API.CircuitDockingPluginVO | null>(null)
const matingModalTitle = computed(() =>
  matingEditMode.value === 'add' ? '新增对插关系' : '编辑对插关系',
)
const matingFormState = reactive<{
  harnessNameA?: string
  connectorA?: string
  connectorSymbol?: string
  harnessNameB?: string
  connectorB?: string
}>({
  harnessNameA: undefined,
  connectorA: undefined,
  connectorSymbol: MATING_CONNECTOR_SYMBOL,
  harnessNameB: undefined,
  connectorB: undefined,
})

/** 新增和编辑都使用固定连接符，与导入规则保持一致。 */
function openMatingAdd() {
  matingEditMode.value = 'add'
  resetMatingForm()
  matingEditOpen.value = true
}

function openMatingEdit(record: API.CircuitDockingPluginVO) {
  matingEditMode.value = 'edit'
  matingEditRecord.value = record
  Object.assign(matingFormState, {
    harnessNameA: record.harnessNameA,
    connectorA: record.connectorA,
    connectorSymbol: MATING_CONNECTOR_SYMBOL,
    harnessNameB: record.harnessNameB,
    connectorB: record.connectorB,
  })
  matingEditOpen.value = true
}

const resetMatingForm = () => {
  matingEditRecord.value = null
  Object.assign(matingFormState, {
    harnessNameA: undefined,
    connectorA: undefined,
    connectorSymbol: MATING_CONNECTOR_SYMBOL,
    harnessNameB: undefined,
    connectorB: undefined,
  })
}

async function handleMatingSave() {
  const did = diagramId.value
  if (!did) {
    message.warning('缺少电路图 id，无法保存')
    return
  }
  const isAdd = matingEditMode.value === 'add'
  const record = matingEditRecord.value
  // 编辑模式必须带记录 id（更新接口 body.id 为必填）
  if (!isAdd && record?.id == null) {
    message.warning('缺少记录 id，无法保存')
    return
  }
  // 表单公共字段（两端字段对称；项目/车型/diagramId 由后端按电路图回填）
  const formFields = {
    harnessNameA: matingFormState.harnessNameA,
    connectorA: matingFormState.connectorA,
    connectorSymbol: MATING_CONNECTOR_SYMBOL,
    harnessNameB: matingFormState.harnessNameB,
    connectorB: matingFormState.connectorB,
  }
  matingSubmitting.value = true
  try {
    if (isAdd) {
      // 新增对插关系：POST /circuit/docking/plugin/save/{diagramId}
      await saveCircuitDockingPlugin({ diagramId: did as unknown as number }, { ...formFields })
    } else {
      // 更新对插关系：PUT /circuit/docking/plugin/update/{diagramId}，id 走 toLongParam 透传
      await updateCircuitDockingPlugin(
        { diagramId: did as unknown as number },
        { id: toLongParam(record!.id) as number, ...formFields },
      )
    }
    message.success(isAdd ? '新增成功' : '保存成功')
    matingEditOpen.value = false
    resetMatingForm()
    // 新增后回第一页，便于看到新记录；编辑保持当前页
    if (isAdd) matingPageNum.value = 1
    await fetchMatings()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    matingSubmitting.value = false
  }
}

/** 删除对插关系：确认后 DELETE /circuit/docking/plugin/delete，成功后刷新列表 */
function handleMatingDelete(record: API.CircuitDockingPluginVO) {
  if (record.id == null) {
    message.warning('该行缺少 id，无法删除')
    return
  }
  Modal.confirm({
    title: `确定删除「${record.harnessNameA ?? ''}」与「${record.harnessNameB ?? ''}」的对插关系吗？`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    // 返回 Promise：删除期间确认框按钮自带 loading，完成（或失败提示后）自动关闭
    onOk: async () => {
      try {
        // DeleteRequest.id：对插关系 id（Long 精度经 toLongParam 透传）
        await deleteCircuitDockingPlugin({ id: toLongParam(record.id) as number })
        message.success('删除成功')
        // 当前页仅剩这一条且不是第一页时回退一页，避免删后空页
        if (matingData.value.length === 1 && matingPageNum.value > 1) {
          matingPageNum.value -= 1
        }
        await fetchMatings()
      } catch (error) {
        message.error(error instanceof Error ? error.message : '删除失败，请稍后重试')
      }
    },
  })
}

/* ---- 对插关系导入（Excel，支持拖拽） ---- */
const {
  open: matingImportOpen,
  uploading: matingUploading,
  file: matingImportFile,
  fileList: matingImportFileList,
  beforeUpload: beforeMatingImport,
  clear: onMatingImportRemove,
  reset: resetMatingImport,
  openModal: openMatingImport,
  submit: handleMatingImport,
} = useExcelImport(
  (file) => {
    const formData = new FormData()
    formData.append('file', file)
    // 上传端点 POST /circuit/docking/plugin/upload/{diagramId}
    return uploadCircuitDockingPlugin(
      { diagramId: diagramId.value as unknown as number },
      {},
      { headers: {}, data: formData },
    )
  },
  () => {
    matingPageNum.value = 1
    fetchMatings()
  },
)

onMounted(() => {
  fetchWires()
  fetchMatings()
})

/* ------------------------------ 列表导出 ------------------------------ */

/** 文件名里的非法字符换成「_」 */
function safeFileName(name: string): string {
  return (name || '电路图').replace(/[\\/:*?"<>|]/g, '_').trim() || '电路图'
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

/** 正在导出线束接线（驱动按钮 loading） */
const wireExporting = ref(false)

const wireTemplateDownloading = ref(false)
const matingTemplateDownloading = ref(false)

async function handleMatingTemplateDownload() {
  if (matingTemplateDownloading.value) return
  matingTemplateDownloading.value = true
  try {
    const { blob, fileName } = await downloadCircuitDockingTemplate()
    downloadBlob(blob, fileName || '对插关系导入模板.xlsx')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '下载对插关系模板失败')
  } finally {
    matingTemplateDownloading.value = false
  }
}

async function handleWireTemplateDownload() {
  if (wireTemplateDownloading.value) return
  wireTemplateDownloading.value = true
  try {
    const { blob, fileName } = await downloadCircuitWireTemplate()
    downloadBlob(blob, fileName || '线束接线导入模板.xlsx')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '下载线束接线模板失败')
  } finally {
    wireTemplateDownloading.value = false
  }
}

/** 导出线束接线列表：POST /circuit/wires/export/{diagramId}，blob 响应落盘 */
async function handleWireExport() {
  if (!diagramId.value) {
    message.warning('电路图信息缺失，无法导出')
    return
  }
  wireExporting.value = true
  try {
    const res = (await exportCircuitWire(
      { diagramId: diagramId.value as unknown as number },
      { responseType: 'blob', timeout: 60000 },
    )) as BlobDownload
    // 文件名优先用后端 Content-Disposition 提供的，缺失时按「图名-线束接线-日期」兜底
    const fileName = res.fileName || `${safeFileName(diagramName.value)}-线束接线-${dateStamp()}.xlsx`
    downloadBlob(res.blob, fileName)
    message.success('导出成功')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    wireExporting.value = false
  }
}

/** 正在导出对插关系（驱动按钮 loading） */
const matingExporting = ref(false)

/** 导出对插关系列表：POST /circuit/export/docking/plugin/{diagramId}，blob 响应落盘 */
async function handleMatingExport() {
  if (!diagramId.value) {
    message.warning('电路图信息缺失，无法导出')
    return
  }
  matingExporting.value = true
  try {
    const res = (await exportCircuitDockingPlugin(
      { diagramId: diagramId.value as unknown as number },
      { responseType: 'blob', timeout: 60000 },
    )) as BlobDownload
    // 文件名优先用后端 Content-Disposition 提供的，缺失时按「图名-对插关系-日期」兜底
    const fileName =
      res.fileName || `${safeFileName(diagramName.value)}-对插关系-${dateStamp()}.xlsx`
    downloadBlob(res.blob, fileName)
    message.success('导出成功')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '导出失败')
  } finally {
    matingExporting.value = false
  }
}
</script>

<template>
  <div class="circuit-dev">
    <!-- 头部 -->
    <div class="circuit-dev__header">
      <div class="circuit-dev__header-left">
        <Button type="text" @click="goBack">
          <template #icon><ArrowLeftOutlined /></template>
          返回
        </Button>
        <div class="circuit-dev__divider" />
        <div class="circuit-dev__title-group">
          <h3 class="circuit-dev__title">{{ diagramName }}</h3>
          <span v-if="vehicleModelName" class="circuit-dev__subtitle">
            车型：{{ vehicleModelName }}
          </span>
        </div>
      </div>
      <Tag v-if="route.query.status" :color="STATUS_META[String(route.query.status)]?.color">
        {{ STATUS_META[String(route.query.status)]?.text || route.query.status }}
      </Tag>
    </div>

    <!-- 接线和对插关系列表 -->
    <div class="circuit-dev__body">
      <Tabs default-active-key="wire" class="circuit-dev__tabs">
        <Tabs.TabPane key="wire" tab="线束接线列表">
          <div class="circuit-dev__toolbar">
            <Button :icon="h(PlusOutlined)" @click="openWireAdd">新增</Button>
            <Button :icon="h(UploadOutlined)" @click="openWireImport">导入</Button>
            <Button :icon="h(DownloadOutlined)" :loading="wireExporting" @click="handleWireExport">导出</Button>
          </div>
          <Spin :spinning="wireLoading">
            <Table
              :data-source="wireData"
              :columns="wireColumns"
              row-key="id"
              size="middle"
              :pagination="{
                current: wirePageNum,
                pageSize: wirePageSize,
                total: wireTotal,
                showSizeChanger: true,
                showTotal: (t: number) => `共 ${t} 条`,
              }"
              :scroll="{ x: 1660 }"
              @change="onWireTableChange"
            >
              <template #emptyText>
                <span>暂无线束接线数据</span>
              </template>
            </Table>
          </Spin>
        </Tabs.TabPane>

        <Tabs.TabPane key="mating" tab="对插关系列表">
          <div class="circuit-dev__toolbar">
            <Button :icon="h(PlusOutlined)" @click="openMatingAdd">新增</Button>
            <Button :icon="h(UploadOutlined)" @click="openMatingImport">导入</Button>
            <Button :icon="h(DownloadOutlined)" :loading="matingExporting" @click="handleMatingExport">导出</Button>
          </div>
          <Spin :spinning="matingLoading">
            <Table
              :data-source="matingData"
              :columns="matingColumns"
              row-key="id"
              size="middle"
              :pagination="{
                current: matingPageNum,
                pageSize: matingPageSize,
                total: matingTotal,
                showSizeChanger: true,
                showTotal: (t: number) => `共 ${t} 条`,
              }"
              :scroll="{ x: 1540 }"
              @change="onMatingTableChange"
            >
              <template #emptyText>
                <span>暂无对插关系数据</span>
              </template>
            </Table>
          </Spin>
        </Tabs.TabPane>
      </Tabs>
    </div>

    <!-- 线束接线导入弹窗（拖拽 / 点击，仅 Excel） -->
    <Modal
      v-model:open="wireImportOpen"
      title="导入线束接线（Excel）"
      ok-text="开始导入"
      cancel-text="取消"
      :confirm-loading="wireUploading || wireValidLoading"
      :ok-button-props="{ disabled: wireImportFile == null }"
      @ok="handleWireImportWithValid"
      @cancel="resetWireImport"
    >
      <div class="circuit-dev__import-actions">
        <Button
          :icon="h(DownloadOutlined)"
          :loading="wireTemplateDownloading"
          :disabled="wireUploading || wireValidLoading"
          @click="handleWireTemplateDownload"
        >
          下载导入模板
        </Button>
      </div>
      <Upload.Dragger
        :before-upload="beforeWireImport"
        :file-list="wireImportFileList"
        :max-count="1"
        accept=".xlsx,.xls"
        @remove="onWireImportRemove"
      >
        <p class="circuit-dev__upload-icon"><InboxOutlined /></p>
        <p class="circuit-dev__upload-text">点击或拖拽 Excel 文件到此区域上传</p>
        <p class="circuit-dev__upload-hint">仅支持 .xlsx / .xls 格式，单个文件不超过 50MB</p>
      </Upload.Dragger>
    </Modal>

    <!-- 导入校验问题清单：有问题的行可返回修改，或确认后仍然导入 -->
    <Modal
      v-model:open="wireValidOpen"
      title="校验未通过"
      :footer="null"
      width="640px"
      @cancel="backToModifyWireImport"
    >
      <p class="circuit-dev__valid-tip">
        共发现
        <b>{{ wireValidIssues.length }}</b>
        个问题，导入后这些问题数据仍会写入，请确认是否继续。
      </p>
      <div class="circuit-dev__valid-table">
        <div class="circuit-dev__valid-head">
          <span class="circuit-dev__valid-col circuit-dev__valid-col--type">问题类型</span>
          <span class="circuit-dev__valid-col circuit-dev__valid-col--loc">位置</span>
          <span class="circuit-dev__valid-col circuit-dev__valid-col--msg">说明</span>
        </div>
        <div class="circuit-dev__valid-body">
          <div v-for="(issue, idx) in wireValidIssues" :key="idx" class="circuit-dev__valid-row">
            <span class="circuit-dev__valid-col circuit-dev__valid-col--type">
              <Tag color="warning">{{ wireIssueLabel(issue.code) }}</Tag>
            </span>
            <span class="circuit-dev__valid-col circuit-dev__valid-col--loc">
              {{ wireIssueLocation(issue) }}
            </span>
            <span class="circuit-dev__valid-col circuit-dev__valid-col--msg">
              {{ issue.message ?? '-' }}
              <template v-if="issue.value">
                <span class="circuit-dev__valid-value">（{{ issue.value }}）</span>
              </template>
            </span>
          </div>
        </div>
      </div>
      <div class="circuit-dev__valid-footer">
        <Button type="primary" danger @click="confirmForceWireImport">仍然导入</Button>
        <Button @click="backToModifyWireImport">返回修改</Button>
      </div>
    </Modal>

    <!-- 对插关系导入弹窗（拖拽 / 点击，仅 Excel） -->
    <Modal
      v-model:open="matingImportOpen"
      title="导入对插关系（Excel）"
      ok-text="开始导入"
      cancel-text="取消"
      :confirm-loading="matingUploading"
      :ok-button-props="{ disabled: matingImportFile == null }"
      @ok="handleMatingImport"
      @cancel="resetMatingImport"
    >
      <div class="circuit-dev__import-actions">
        <Button
          :icon="h(DownloadOutlined)"
          :loading="matingTemplateDownloading"
          :disabled="matingUploading"
          @click="handleMatingTemplateDownload"
        >
          下载导入模板
        </Button>
      </div>
      <Upload.Dragger
        :before-upload="beforeMatingImport"
        :file-list="matingImportFileList"
        :max-count="1"
        accept=".xlsx,.xls"
        @remove="onMatingImportRemove"
      >
        <p class="circuit-dev__upload-icon"><InboxOutlined /></p>
        <p class="circuit-dev__upload-text">点击或拖拽 Excel 文件到此区域上传</p>
        <p class="circuit-dev__upload-hint">连接符固定为《，可留空由系统补全</p>
        <p class="circuit-dev__upload-hint">仅支持 .xlsx / .xls 格式，单个文件不超过 50MB</p>
      </Upload.Dragger>
    </Modal>

    <!-- 线束接线编辑弹窗 -->
    <Modal
      v-model:open="wireEditOpen"
      :title="wireModalTitle"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="wireSubmitting"
      width="640px"
      centered
      wrap-class-name="cd-modal"
      @ok="handleWireSave"
      @cancel="resetWireForm"
    >
      <Form ref="wireFormRef" :model="wireFormState" :rules="wireFormRules" layout="vertical" class="cd-form">
        <div class="cd-form__section">
          <div class="cd-form__section-title">基础信息</div>
          <div class="cd-form__grid">
            <Form.Item name="wireNo" label="线号"><Input v-model:value="wireFormState.wireNo" allow-clear /></Form.Item>
            <Form.Item label="模块代码"><Input v-model:value="wireFormState.moduleCode" allow-clear /></Form.Item>
          </div>
        </div>

        <div class="cd-form__section">
          <div class="cd-form__section-title">连接信息</div>
          <div class="cd-form__grid">
            <Form.Item name="fromNode" label="From 节点"><Input v-model:value="wireFormState.fromNode" allow-clear /></Form.Item>
            <Form.Item name="fromPin" label="From 孔位"><Input v-model:value="wireFormState.fromPin" allow-clear /></Form.Item>
            <Form.Item name="toNode" label="To 节点"><Input v-model:value="wireFormState.toNode" allow-clear /></Form.Item>
            <Form.Item name="toPin" label="To 孔位"><Input v-model:value="wireFormState.toPin" allow-clear /></Form.Item>
          </div>
        </div>

        <div class="cd-form__section">
          <div class="cd-form__section-title">线缆参数</div>
          <div class="cd-form__grid">
            <Form.Item label="线径">
              <InputNumber v-model:value="wireFormState.wireDiameter" :min="0" style="width: 100%" />
            </Form.Item>
            <Form.Item label="线规"><Input v-model:value="wireFormState.wireGauge" allow-clear /></Form.Item>
            <Form.Item label="线色" class="cd-form__full">
              <WireColorSelect
                v-model:value="wireFormState.wireColor"
                :vehicle-model-id="vehicleModelId || undefined"
              />
            </Form.Item>
          </div>
        </div>

      </Form>
    </Modal>

    <!-- 对插关系新增/编辑弹窗 -->
    <Modal
      v-model:open="matingEditOpen"
      :title="matingModalTitle"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="matingSubmitting"
      width="640px"
      centered
      wrap-class-name="cd-modal"
      @ok="handleMatingSave"
      @cancel="resetMatingForm"
    >
      <Form :model="matingFormState" layout="vertical" class="cd-form">
        <div class="cd-form__section">
          <div class="cd-form__section-title">对插关系</div>
          <div class="cd-form__grid">
            <Form.Item label="线束名称 A"><Input v-model:value="matingFormState.harnessNameA" allow-clear /></Form.Item>
            <Form.Item label="插件 A"><Input v-model:value="matingFormState.connectorA" allow-clear /></Form.Item>
            <Form.Item label="线束名称 B"><Input v-model:value="matingFormState.harnessNameB" allow-clear /></Form.Item>
            <Form.Item label="插件 B"><Input v-model:value="matingFormState.connectorB" allow-clear /></Form.Item>
            <Form.Item label="连接符" class="cd-form__full">
              <Input v-model:value="matingFormState.connectorSymbol" disabled />
            </Form.Item>
          </div>
        </div>
      </Form>
    </Modal>
  </div>
</template>

<style scoped>
.circuit-dev__import-actions {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 12px;
}

.circuit-dev {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--vc-bg-page);
  border-radius: 6px;
  border: 1px solid var(--vc-border);
  overflow: hidden;
}

.circuit-dev__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 12px;
  border-bottom: 1px solid var(--vc-border);
  background: var(--vc-bg-panel);
  flex-shrink: 0;
}

.circuit-dev__header-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.circuit-dev__divider {
  width: 1px;
  height: 18px;
  background: var(--vc-border);
  margin: 0 4px;
}

.circuit-dev__title-group {
  display: flex;
  align-items: baseline;
  gap: 10px;
  min-width: 0;
}

.circuit-dev__title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--vc-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.circuit-dev__subtitle {
  font-size: 12px;
  color: var(--vc-text-secondary);
}

.circuit-dev__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 4px 16px 16px;
}

.circuit-dev__tabs {
  height: 100%;
}

.circuit-dev__toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.circuit-dev__upload-icon {
  margin: 0 0 8px;
  font-size: 40px;
  color: var(--vc-wire-blue, #2f7ffb);
}

.circuit-dev__upload-icon :deep(.anticon) {
  font-size: 40px;
}

.circuit-dev__upload-text {
  margin: 0 0 4px;
  font-size: 14px;
  color: var(--vc-text);
}

.circuit-dev__upload-hint {
  margin: 0;
  font-size: 12px;
  color: var(--vc-text-muted);
}

/* 行内操作按钮（编辑/删除）紧凑排列 */
.circuit-dev__row-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

/* ============ 导入前校验：问题清单 ============ */
.circuit-dev__valid-tip {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--vc-text);
}

.circuit-dev__valid-table {
  border: 1px solid var(--vc-border);
  border-radius: 6px;
  overflow: hidden;
}

.circuit-dev__valid-head,
.circuit-dev__valid-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 7px 10px;
}

.circuit-dev__valid-head {
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-text-muted);
  background: #f4f7fc;
}

.circuit-dev__valid-body {
  max-height: 320px;
  overflow-y: auto;
}

.circuit-dev__valid-row + .circuit-dev__valid-row {
  border-top: 1px solid var(--vc-border);
}

.circuit-dev__valid-col--type {
  flex: 0 0 110px;
}

.circuit-dev__valid-col--loc {
  flex: 0 0 190px;
  font-size: 13px;
  color: var(--vc-text);
}

.circuit-dev__valid-col--msg {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 13px;
  color: var(--vc-text);
}

.circuit-dev__valid-value {
  color: var(--vc-text-muted);
}

.circuit-dev__valid-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}

/* ============ 编辑线束接线弹窗：分组 + 双列 ============ */
.cd-form__section + .cd-form__section {
  margin-top: 6px;
}

/* 分组标题：红蓝渐变小竖条与页面标题的设计语言一致 */
.cd-form__section-title {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 1px;
  color: var(--vc-text-secondary);
}

.cd-form__section-title::before {
  content: '';
  width: 3px;
  height: 12px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
}

.cd-form__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  column-gap: 16px;
}

/* 线色下拉带色板，占满整行更好选 */
.cd-form__full {
  grid-column: 1 / -1;
}

/* 双列布局下收窄表单项纵向间距 */
.cd-form :deep(.ant-form-item) {
  margin-bottom: 10px;
}
</style>

<style>
/* 表单弹窗（新增/编辑线束接线、新增/编辑对插关系）共用外观：
   Modal 挂在 body 下，scoped 样式够不到其内部结构，
   用 wrapClassName 限定作用域，按蓝图风主题覆盖头部/底部配色。 */
.cd-modal .ant-modal-content {
  padding: 0;
  border-radius: 12px;
  overflow: hidden;
  box-shadow: 0 12px 40px rgba(17, 40, 84, 0.2);
}

.cd-modal .ant-modal-header {
  padding: 14px 24px;
  background: linear-gradient(180deg, #f4f8ff, #ecf2fb);
  border-bottom: 1px solid var(--vc-border);
  border-radius: 0;
}

.cd-modal .ant-modal-title {
  position: relative;
  padding-left: 14px;
  font-size: 15px;
  font-weight: 600;
  color: var(--vc-text);
}

.cd-modal .ant-modal-title::before {
  content: '';
  position: absolute;
  top: 50%;
  left: 0;
  width: 4px;
  height: 16px;
  border-radius: 2px;
  transform: translateY(-50%);
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
}

.cd-modal .ant-modal-close {
  top: 9px;
  inset-inline-end: 16px;
}

.cd-modal .ant-modal-body {
  padding: 18px 24px 8px;
}

.cd-modal .ant-modal-footer {
  margin-top: 0;
  padding: 12px 24px 16px;
  border-top: 1px solid var(--vc-border);
  background: #f8fbff;
}
</style>
