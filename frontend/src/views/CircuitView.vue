<script setup lang="ts">
import { computed, h, reactive, ref, watch } from 'vue'
import {
  Button,
  Dropdown,
  Form,
  Input,
  Menu,
  message,
  Modal,
  Select,
  Table,
  Tag,
} from 'ant-design-vue'
import {
  DeleteOutlined,
  DownOutlined,
  EditOutlined,
  EyeOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  SettingOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons-vue'
import type { FormInstance } from 'ant-design-vue/es/form'
import {
  createCircuit,
  deleteCircuitDiagram,
  getCircuitDiagramList,
  getCircuitDockingPluginList,
  listCircuitWires,
  updateCircuitDiagram,
} from '@/api/circuitController'
import { getVehicleModelOption } from '@/api/vehicleModelController'
import { toLongParam } from '@/utils/json'
import { formatDateTime } from '@/utils/datetime'
import { useProjectStore } from '@/stores/project'
import { computeTaskProgress, useCircuitGenerateStore } from '@/stores/circuitGenerate'
import CircuitGenerateProgressModal from '@/components/CircuitGenerateProgressModal.vue'
import NoProjectResult from '@/components/NoProjectResult.vue'
import { useRouter } from 'vue-router'

const projectStore = useProjectStore()
const router = useRouter()

/** 树形行：拆分产物挂在源图下面（`sourceDiagramId`/`splitCount`/`splitGroup` 已在 API 类型里） */
type DiagramRow = API.CircuitDiagramListVO & { children?: DiagramRow[] }

/** 电路图列表：接口返回的平铺 records（分页） */
const diagramList = ref<API.CircuitDiagramListVO[]>([])
const loading = ref(false)
/** 分页状态 */
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

/** 查询条件：电路图名称（模糊）+ 车型 id */
const filterName = ref('')
const filterVehicleModelId = ref<number | undefined>(undefined)

/** 是否存在有效查询条件（用于区分空列表文案） */
const hasFilter = computed(
  () => !!filterName.value.trim() || filterVehicleModelId.value != null,
)

const emptyText = computed(() =>
  hasFilter.value
    ? '没有符合条件的电路图，试试调整查询条件'
    : '暂无电路图，点击右上角“创建电路图任务”新建',
)

/**
 * 「源图 → 拆分产物」两层树：产物挂到源图行下，同一批次按创建时间先后排列。
 * 后端还没回传 sourceDiagramId 时全部是根节点（等价于原来的平铺列表）；
 * 父子被分页切开时，落单的那一侧当根节点显示，不丢行。
 */
const diagramTree = computed<DiagramRow[]>(() => {
  const rows: DiagramRow[] = diagramList.value.map((row) => ({ ...row }))
  const byId = new Map(rows.map((row) => [String(row.id ?? ''), row]))
  const roots: DiagramRow[] = []
  for (const row of rows) {
    const selfId = String(row.id ?? '')
    const parentId = row.sourceDiagramId == null ? '' : String(row.sourceDiagramId)
    const parent = parentId && parentId !== selfId ? byId.get(parentId) : undefined
    if (parent) (parent.children ??= []).push(row)
    else roots.push(row)
  }
  for (const row of rows) {
    row.children?.sort((a, b) =>
      String(a.createTime ?? '').localeCompare(String(b.createTime ?? '')) ||
      String(a.id ?? '').localeCompare(String(b.id ?? '')),
    )
  }
  return roots
})

/** 换页/换条件后重挂表格，让「默认展开全部拆分」对新数据重新生效 */
const tableRenderKey = computed(() => `${pageNum.value}-${pageSize.value}-${total.value}`)

/** 电路图状态枚举：后端返回 status 为枚举 code，statusDesc 为中文描述 */
const STATUS_META: Record<string, { color: string; text: string }> = {
  NOT_STARTED: { color: 'default', text: '未开始' },
  IN_PROGRESS: { color: 'processing', text: '进行中' },
  COMPLETED: { color: 'success', text: '已完成' },
  FAILED: { color: 'error', text: '失败' },
}

function resolveStatusMeta(record: API.CircuitDiagramListVO): { color: string; text: string } {
  const meta = record.status ? STATUS_META[record.status] : undefined
  if (meta) {
    return { color: meta.color, text: record.statusDesc || meta.text }
  }
  return { color: 'default', text: record.statusDesc || record.status || '未知' }
}

/** 列表列定义（以表格形式展示，替代卡片） */
const columns = [
  {
    title: '名称',
    dataIndex: 'name',
    key: 'name',
    ellipsis: true,
    customRender: ({ text, record }: { text?: string; record: DiagramRow }) => {
      const splitCount = record.children?.length ?? 0
      if (!splitCount) return text || '未命名'
      return h('span', { class: 'circuit-page__name' }, [
        h('span', {}, text || '未命名'),
        h(Tag, { color: 'blue', class: 'circuit-page__name-tag' }, () => `已拆成 ${splitCount} 张`),
      ])
    },
  },
  {
    title: '车型',
    dataIndex: 'vehicleModelName',
    key: 'vehicleModelName',
    customRender: ({ text }: { text?: string }) => text || '—',
  },
  {
    title: '状态',
    dataIndex: 'status',
    key: 'status',
    width: 120,
    customRender: ({ record }: { record: API.CircuitDiagramListVO }) => {
      // 本地生成任务优先展示（真实接口接入后由后端回写 status，可移除该覆盖）
      const task = generateStore.getTask(record.id)
      if (task) {
        if (task.status === 'running') {
          return h(Tag, { color: 'processing' }, () => `生成中 ${computeTaskProgress(task)}%`)
        }
        if (task.status === 'success') return h(Tag, { color: 'success' }, () => '已生成')
        return h(Tag, { color: 'error' }, () => '生成失败')
      }
      const meta = resolveStatusMeta(record)
      return h(Tag, { color: meta.color }, () => meta.text)
    },
  },
  {
    title: '创建人',
    dataIndex: 'creatorName',
    key: 'creatorName',
    customRender: ({ text }: { text?: string }) => text || '—',
  },
  {
    title: '创建时间',
    dataIndex: 'createTime',
    key: 'createTime',
    customRender: ({ text }: { text?: string }) => formatDateTime(text),
  },
  {
    title: '更新时间',
    dataIndex: 'updateTime',
    key: 'updateTime',
    customRender: ({ text }: { text?: string }) => formatDateTime(text),
  },
  {
    title: '操作',
    key: 'action',
    fixed: 'right' as const,
    // 已完成的图一行有 4 个操作（查看/重新生成/设置/更多），列宽要够单行放下
    width: 340,
  },
]

/** 车型下拉选项：来自 getVehicleModelOption 接口（创建弹窗使用） */
const vehicleModelList = ref<API.VehicleModelVO[]>([])
const vehicleModelLoading = ref(false)

const projectId = computed(() => projectStore.currentProjectId)

/** 车型下拉选项（value=id，label=车型名称） */
const vehicleModelOptions = computed(() =>
  vehicleModelList.value
    .filter((model) => model.id !== undefined && model.id !== null)
    .map((model) => ({ value: model.id as number, label: model.modelName ?? `车型${model.id}` })),
)

async function fetchList() {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    diagramList.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const res = await getCircuitDiagramList({
      projectId: toLongParam(pid) as number,
      // 分页查询：按接口 DiagramQueryRequest 传入（含名称与车型筛选）
      request: {
        pageNum: pageNum.value,
        pageSize: pageSize.value,
        name: filterName.value.trim() || undefined,
        vehicleModelId: filterVehicleModelId.value,
      },
    })
    diagramList.value = res.data?.records ?? []
    // 后端 total 可能为字符串，antd Pagination 要求 Number
    total.value = Number(res.data?.total ?? 0)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取电路图列表失败')
  } finally {
    loading.value = false
  }
}

function onTableChange(pag: { current?: number; pageSize?: number }) {
  pageNum.value = pag.current ?? 1
  pageSize.value = pag.pageSize ?? 10
  fetchList()
}

/** 查询：回到第 1 页后按当前条件重新拉取 */
function onSearch() {
  pageNum.value = 1
  fetchList()
}

/** 重置查询条件并刷新 */
function onResetFilter() {
  filterName.value = ''
  filterVehicleModelId.value = undefined
  pageNum.value = 1
  fetchList()
}

watch(
  projectId,
  () => {
    pageNum.value = 1
    // 车型选项随项目变化，切换项目时清空查询条件，避免沿用上一项目失效的车型 id
    filterName.value = ''
    filterVehicleModelId.value = undefined
    fetchList()
    fetchVehicleModels()
  },
  { immediate: true },
)

async function fetchVehicleModels() {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    vehicleModelList.value = []
    return
  }
  vehicleModelLoading.value = true
  try {
    // getVehicleModelOption 返回 data 直接为 VehicleModelVO[]（无 records 包装）
    const res = await getVehicleModelOption({ projectId: toLongParam(pid) as number })
    vehicleModelList.value = res.data ?? []
  } catch (error) {
    vehicleModelList.value = []
    message.error(error instanceof Error ? error.message : '获取车型列表失败')
  } finally {
    vehicleModelLoading.value = false
  }
}

/** 创建电路图弹窗 */
const modalOpen = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const formState = reactive<{ vehicleModelId?: number; name?: string }>({
  vehicleModelId: undefined,
  name: undefined,
})

const formRules = {
  vehicleModelId: [{ required: true, message: '请选择车型', trigger: 'change' as const }],
  name: [{ required: true, message: '请输入电路图名称', trigger: 'blur' as const }],
}

const openCreateModal = () => {
  if (projectStore.currentProjectId == null) {
    message.warning('请先在右上角选择项目')
    return
  }
  modalOpen.value = true
}

const resetForm = () => {
  formState.vehicleModelId = undefined
  formState.name = undefined
  formRef.value?.clearValidate()
}

const handleCreate = async () => {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    return
  }
  try {
    await formRef.value?.validate()
  } catch {
    return
  }

  submitting.value = true
  try {
    const vehicleModelId = formState.vehicleModelId as number
    const name = (formState.name ?? '').trim()
    // 参考 createCircuit 接口：POST /circuit/create/{projectId}，body 为 {vehicleModelId, name}
    await createCircuit(
      { projectId: toLongParam(pid) as number },
      { vehicleModelId: toLongParam(vehicleModelId) as number, name },
    )
    message.success('创建成功')
    modalOpen.value = false
    resetForm()
    // 回到第一页刷新，便于看到新创建的电路图
    pageNum.value = 1
    await fetchList()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '创建失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

/** 列表项仅含 vehicleModelName，而删除接口路径仍需 vehicleModelId。
 *  用已加载的车型选项（getVehicleModelOption）按车型名称反查对应 id。
 *  （updateCircuitDiagram 已升级为按电路图 id 修改，车型放请求体，无需反查路径。） */
function resolveVehicleModelId(record: API.CircuitDiagramListVO): number | undefined {
  if (record.vehicleModelName == null) return undefined
  const matched = vehicleModelList.value.find(
    (m) => m.modelName === record.vehicleModelName && m.id != null,
  )
  return matched?.id
}

/** 跳转到「电路图开发界面」（线束接线 / 对插关系两个数据列表；各状态都可用，
 *  已完成的图也能进来查看）：按电路图 id 打开开发页，通过 query 带上车型 id/名称与
 *  电路图名称/状态，供开发页查询线束等列表并展示状态标签。 */
function goDev(record: API.CircuitDiagramListVO) {
  if (record.id == null) {
    message.warning('该电路图缺少 id，无法进入开发界面')
    return
  }
  const vmId = resolveVehicleModelId(record)
  const query: Record<string, string> = {}
  if (vmId != null) query.vehicleModelId = String(vmId)
  if (record.vehicleModelName) query.vehicleModelName = record.vehicleModelName
  if (record.name) query.name = record.name
  if (record.status) query.status = record.status
  router.push({ path: `/circuit/dev/${record.id}`, query })
}

/** 跳转到「查看电路图」（状态为已完成时）：打开 X6 电路图详情查看器。
 *  详情页需要 projectId + vehicleModelId + diagramId，vehicleModelId 由车型名称反查。 */
function goView(record: API.CircuitDiagramListVO) {
  if (record.id == null) return
  const vmId = resolveVehicleModelId(record)
  if (vmId == null) {
    message.warning('缺少车型信息，无法查看电路图，请先刷新车型列表')
    return
  }
  const query: Record<string, string> = {
    projectId: String(projectStore.currentProjectId),
    vehicleModelId: String(vmId),
  }
  if (record.name) query.diagramName = record.name
  router.push({ name: 'circuit-detail', params: { diagramId: record.id }, query })
}

/** 是否可生成：未开始 / 失败 / 已完成都可发起（已完成为「重新生成」，会覆盖当前图）；
 *  「进行中」不提供入口（后端会拒绝；进行中的行若已有本地任务则走「查看进度」） */
function canGenerate(status?: string) {
  return status === 'NOT_STARTED' || status === 'FAILED' || status === 'COMPLETED'
}

/* ============ 生成电路图（AI，约 3-4 分钟） ============ */
const generateStore = useCircuitGenerateStore()
const genPanelOpen = ref(false)
const genActiveId = ref('')

const genActiveTask = computed(() => generateStore.getTask(genActiveId.value) ?? null)

/** 该行是否存在生成任务（进行中或已完成未关闭） */
function isGenerating(record: API.CircuitDiagramListVO) {
  return !!generateStore.getTask(record.id)
}

/**
 * 任务 settle 后同步列表：
 * 1) 先乐观修正当前行的 status，让「查看」按钮等立刻可用；
 * 2) 再拉一次列表——后端现已回写 COMPLETED/FAILED，可拿到真实状态。
 *    生成结束即刷新，用户不必手动关面板才知道结果。
 */
const settledRefreshed = new Set<string>()
watch(
  () => generateStore.tasks,
  (map) => {
    let needRefresh = false
    for (const [id, task] of Object.entries(map)) {
      if (task.status !== 'success' && task.status !== 'error') continue
      const item = diagramList.value.find((it) => String(it.id) === id)
      if (item) item.status = task.status === 'success' ? 'COMPLETED' : 'FAILED'
      if (!settledRefreshed.has(id)) {
        settledRefreshed.add(id)
        needRefresh = true
      }
    }
    if (needRefresh) fetchList()
  },
  { deep: true },
)

/**
 * 拉取接线和对插关系条数，用于生成前确认文案。
 * 只取第一页读 total，避免为了校验拉全量数据。
 */
async function fetchDataCounts(diagramId: string) {
  const id = toLongParam(diagramId)
  if (id == null) return null
  const [wires, docking] = await Promise.all([
    // listCircuitWires 的 diagramId 在 body 中：必须 toLongParam 透传字符串（Long 精度）
    listCircuitWires({ pageNum: 1, pageSize: 1, diagramId: id as number }),
    // 对插关系的 diagramId 走 URL 路径，直接透传字符串即可
    getCircuitDockingPluginList(
      { diagramId: id as unknown as number },
      { pageNum: 1, pageSize: 1 },
    ),
  ])
  return {
    wires: Number(wires.data?.total ?? 0),
    docking: Number(docking.data?.total ?? 0),
  }
}

/**
 * 启动生成：调用后端 generateCircuitDiagram（返回 taskId）并弹出进度面板。
 * 返回 Promise 供 Modal.confirm 的 onOk 等待——触发阶段失败（如后端直接拒绝
 * 「电路图正在创建中」）时，弹窗保持打开并提示错误，不会静默关闭。
 */
async function startGeneration(record: API.CircuitDiagramListVO) {
  const id = String(record.id)
  genActiveId.value = id
  // 重新生成同一张图：清掉上一轮的 settle 标记，结束后才会再次刷新列表
  settledRefreshed.delete(id)
  generateStore.openPanel(id)
  genPanelOpen.value = true
  const result = await generateStore.start({ diagramId: id, diagramName: record.name ?? '' })
  if (!result.ok) {
    genPanelOpen.value = false
    genActiveId.value = ''
    message.error(result.error || '触发生成失败，请稍后重试')
    // 后端拒绝常见于状态为「进行中」（卡死）或数据/权限问题：刷新列表拿到真实状态
    fetchList()
    throw new Error(result.error || '触发生成失败')
  }
}

/**
 * 点击「生成」：弹出确认框（展示已有数据条数作为参考），
 * 确认后【直接】调用后端生成接口。
 *
 * 关键修复：之前会先用 fetchDataCounts 校验数据齐全，只要任一计数接口异常
 * 或 wires===0 就 message + return，导致 generateCircuitDiagram 从未被调用
 * （表现即“点击生成没有调用”）。现改为：计数仅用于提示，失败/为空都不再阻断，
 * 真正的数据与参数校验交给后端（其 generateCircuitDiagram 已校验 diagramId，
 * 数据缺失会由生成逻辑返回明确错误，进度面板会展示失败原因）。
 */
async function handleGenerate(record: API.CircuitDiagramListVO) {
  if (record.id == null) return
  const id = String(record.id)

  // 已有任务：直接重新打开进度面板
  if (generateStore.getTask(id)) {
    genActiveId.value = id
    generateStore.openPanel(id)
    genPanelOpen.value = true
    return
  }

  // 只统计接线和对插关系，生成时按节点及针脚匹配独立维护的定义。
  let counts: Awaited<ReturnType<typeof fetchDataCounts>> = null
  try {
    counts = await fetchDataCounts(id)
  } catch {
    counts = null
  }
  const wires = counts?.wires ?? 0
  const docking = counts?.docking ?? 0

  const missing: string[] = []
  if (docking === 0) missing.push('对插关系')

  // 已完成的图 = 重新生成：先明确「会覆盖当前图」，避免误操作
  const isRegenerate = record.status === 'COMPLETED'
  const contentChildren: ReturnType<typeof h>[] = [
    h('p', { style: 'margin:0 0 8px' }, `将基于以下数据 AI 生成「${record.name ?? '该电路图'}」：`),
    h('ul', { style: 'margin:0 0 8px;padding-left:18px' }, [
      h('li', `线束接线 ${wires} 条`),
      h('li', `对插关系 ${docking} 条`),
    ]),
  ]
  if (isRegenerate) {
    contentChildren.push(
      h(
        'p',
        { style: 'margin:0 0 8px;color:var(--vc-error)' },
        '重新生成会覆盖当前电路图，原图内容将被替换。',
      ),
    )
  }
  // 仅作提示，不再 return 阻断
  if (wires === 0) {
    contentChildren.push(
      h(
        'p',
        { style: 'margin:0 0 8px;color:var(--vc-error)' },
        '尚未导入线束接线数据，可能无法生成（可继续，由后端校验）。',
      ),
    )
  } else if (missing.length) {
    contentChildren.push(
      h(
        'p',
        { style: 'margin:0 0 8px;color:var(--vc-error)' },
        `注意：${missing.join('、')}数据为空，可能影响生成结果的完整性。`,
      ),
    )
  }
  contentChildren.push(
    h(
      'p',
      { style: 'margin:0;color:var(--vc-text-muted)' },
      '预计需要 3-4 分钟，期间可以离开页面，生成完成后状态会自动更新。',
    ),
  )

  Modal.confirm({
    title: isRegenerate ? '确认重新生成电路图' : '确认生成电路图',
    width: 460,
    okText: isRegenerate ? '开始重新生成' : '开始生成',
    cancelText: '取消',
    content: h('div', { style: 'font-size:13px;line-height:1.8' }, contentChildren),
    // 返回 Promise：成功时关闭弹窗；失败（reject）时弹窗保持打开，用户可看到错误提示
    onOk: () => startGeneration(record).catch((e) => Promise.reject(e)),
  })
}

/** 转为后台运行：关闭面板，任务继续 */
function onGenBackground() {
  genPanelOpen.value = false
  if (genActiveId.value) generateStore.toBackground(genActiveId.value)
  message.info('已转为后台运行，可点击「查看进度」重新打开')
}

/** 取消生成：停止并丢弃任务 */
function onGenCancel() {
  if (genActiveId.value) generateStore.cancel(genActiveId.value)
  genPanelOpen.value = false
  genActiveId.value = ''
  message.info('已取消生成')
}

function onGenRetry() {
  if (!genActiveId.value) return
  generateStore.retry(genActiveId.value)
}

/** 关闭面板：清理任务并刷新列表状态 */
function onGenClose() {
  const id = genActiveId.value
  genPanelOpen.value = false
  if (id) {
    generateStore.clear(id)
    genActiveId.value = ''
    // 真实接口接入后，后端会回写 status，这里刷新即可拿到最新状态
    fetchList()
  }
}

/** 生成完成后直接查看电路图 */
function onGenView() {
  const record = diagramList.value.find((item) => String(item.id) === genActiveId.value)
  onGenClose()
  if (record) goView(record)
}

/** 删除电路图（按电路图 id 删除；vehicleModelId 由车型名称反查得到） */
async function handleDelete(record: API.CircuitDiagramListVO) {
  const pid = projectStore.currentProjectId
  if (pid == null || record.id == null) return
  const vehicleModelId = resolveVehicleModelId(record)
  if (vehicleModelId == null) {
    message.error('缺少车型信息，无法删除，请刷新车型列表后重试')
    return
  }
  try {
    // deleteCircuitDiagram 路径含 vehicleModelId；实际删除键为 DeleteRequest.id（电路图 id）
    await deleteCircuitDiagram({
      projectId: toLongParam(pid) as number,
      vehicleModelId: toLongParam(vehicleModelId) as number,
      request: { id: toLongParam(record.id) as number },
    })
    message.success('删除成功')
    // 若当前页仅剩这一条且不是第一页，删后回到上一页
    if (diagramList.value.length === 1 && pageNum.value > 1) {
      pageNum.value = pageNum.value - 1
    }
    await fetchList()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败，请稍后重试')
  }
}

/** 操作列「更多」菜单：修改 / 删除（低频操作收进下拉，操作列保持清爽） */
function onRowActionMenu(key: string, record: DiagramRow) {
  if (key === 'edit') {
    openEditModal(record)
    return
  }
  if (key === 'delete') {
    const childCount = record.children?.length ?? 0
    Modal.confirm({
      title: childCount
        ? `确定删除该电路图吗？它下面还挂着 ${childCount} 张拆分出来的图`
        : '确定删除该电路图吗？',
      okText: '删除',
      okType: 'danger',
      cancelText: '取消',
      // 返回 Promise：删除期间确认框按钮自带 loading，完成（或失败提示后）自动关闭
      onOk: () => handleDelete(record),
    })
  }
}

/** 修改电路图弹窗（可修改名称与车型）。
 *  后端已更新 updateCircuitDiagram：POST /circuit/diagram/update/{id}，
 *  车型与名称放入请求体 DiagramUpdateRequest，按电路图 id 修改。 */
const editModalOpen = ref(false)
const editSubmitting = ref(false)
const editFormRef = ref<FormInstance>()
const editRecord = ref<API.CircuitDiagramListVO | null>(null)
const editFormState = reactive<{ name?: string; vehicleModelId?: number }>({
  name: undefined,
  vehicleModelId: undefined,
})

const editFormRules = {
  vehicleModelId: [{ required: true, message: '请选择车型', trigger: 'change' as const }],
  name: [{ required: true, message: '请输入电路图名称', trigger: 'blur' as const }],
}

function openEditModal(record: API.CircuitDiagramListVO) {
  editRecord.value = record
  editFormState.name = record.name ?? ''
  // 列表项无 vehicleModelId，按名称反查初值；用户可在弹窗中改选其它车型
  editFormState.vehicleModelId = resolveVehicleModelId(record)
  editModalOpen.value = true
}

const resetEditForm = () => {
  editFormState.name = undefined
  editFormState.vehicleModelId = undefined
  editRecord.value = null
  editFormRef.value?.clearValidate()
}

const handleEdit = async () => {
  const pid = projectStore.currentProjectId
  const record = editRecord.value
  if (pid == null || record == null || record.id == null) return
  try {
    await editFormRef.value?.validate()
  } catch {
    return
  }
  const name = (editFormState.name ?? '').trim()
  const vehicleModelId = editFormState.vehicleModelId as number
  editSubmitting.value = true
  try {
    // updateCircuitDiagram：路径仅传电路图 id，车型 + 名称放入请求体
    await updateCircuitDiagram(
      { id: toLongParam(record.id) as number },
      { name, vehicleModelId: toLongParam(vehicleModelId) as number },
    )
    message.success('修改成功')
    editModalOpen.value = false
    resetEditForm()
    await fetchList()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '修改失败，请稍后重试')
  } finally {
    editSubmitting.value = false
  }
}
</script>

<template>
  <div class="circuit-page">
    <div class="circuit-page__toolbar">
      <h2 class="circuit-page__title">电路图</h2>
      <Button type="primary" @click="openCreateModal">
        <template #icon>
          <PlusOutlined />
        </template>
        创建电路图任务
      </Button>
    </div>

    <div v-if="projectId != null" class="circuit-page__filter">
      <Input
        v-model:value="filterName"
        placeholder="按电路图名称查询"
        allow-clear
        style="width: 220px"
        @press-enter="onSearch"
      />
      <Select
        v-model:value="filterVehicleModelId"
        :options="vehicleModelOptions"
        placeholder="按车型查询"
        allow-clear
        show-search
        option-filter-prop="label"
        style="width: 200px"
      />
      <Button type="primary" @click="onSearch">
        <template #icon><SearchOutlined /></template>
        查询
      </Button>
      <Button @click="onResetFilter">
        <template #icon><ReloadOutlined /></template>
        重置
      </Button>
    </div>

    <NoProjectResult v-if="projectId == null" />

    <Table
      v-else
      :key="tableRenderKey"
      :data-source="diagramTree"
      :columns="columns"
      :loading="loading"
      row-key="id"
      size="middle"
      :expandable="{
        childrenColumnName: 'children',
        defaultExpandAllRows: true,
        // 没拆出子图的行不显示展开箭头
        rowExpandable: (record: DiagramRow) => !!record.children?.length,
      }"
      :pagination="{
        current: pageNum,
        pageSize: pageSize,
        total: total,
        showSizeChanger: true,
        showQuickJumper: true,
        showTotal: (t: number) => `共 ${t} 条`,
      }"
      :locale="{ emptyText }"
      :scroll="{ x: 800 }"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'action'">
          <!-- 主操作按状态给：已完成 = 查看；未开始 / 失败 = 生成；进行中 = 查看进度 -->
          <Button
            v-if="record.status === 'COMPLETED'"
            type="link"
            size="small"
            @click="goView(record)"
          >
            <template #icon><EyeOutlined /></template>
            查看
          </Button>
          <Button
            v-if="canGenerate(record.status) || isGenerating(record)"
            type="link"
            size="small"
            @click="handleGenerate(record)"
          >
            <template #icon><ThunderboltOutlined /></template>
            {{ isGenerating(record) ? '查看进度' : record.status === 'COMPLETED' ? '重新生成' : '生成' }}
          </Button>
          <!-- 线束接线 / 对插关系数据页：各状态都可进入（含已完成后的查看） -->
          <Button v-if="record.status" type="link" size="small" @click="goDev(record)">
            <template #icon><SettingOutlined /></template>
            设置
          </Button>
          <!-- 低频操作收进「更多」：修改 / 删除 -->
          <Dropdown :trigger="['click']" placement="bottomRight">
            <Button type="link" size="small">
              更多
              <DownOutlined />
            </Button>
            <template #overlay>
              <Menu @click="({ key }) => onRowActionMenu(String(key), record)">
                <Menu.Item key="edit">
                  <template #icon><EditOutlined /></template>
                  修改
                </Menu.Item>
                <Menu.Item key="delete" danger>
                  <template #icon><DeleteOutlined /></template>
                  删除
                </Menu.Item>
              </Menu>
            </template>
          </Dropdown>
        </template>
      </template>
    </Table>

    <Modal
      v-model:open="modalOpen"
      title="创建电路图任务"
      ok-text="创建"
      cancel-text="取消"
      :confirm-loading="submitting"
      @ok="handleCreate"
      @cancel="resetForm"
    >
      <Form ref="formRef" :model="formState" :rules="formRules" layout="vertical">
        <Form.Item name="vehicleModelId" label="选择车型">
          <Select
            v-model:value="formState.vehicleModelId"
            :options="vehicleModelOptions"
            :loading="vehicleModelLoading"
            placeholder="请选择车型"
            not-found-content="暂无可选车型"
          />
        </Form.Item>

        <Form.Item name="name" label="电路图名称">
          <Input
            v-model:value="formState.name"
            placeholder="请输入电路图名称"
            allow-clear
            @press-enter="handleCreate"
          />
        </Form.Item>
      </Form>
    </Modal>

    <Modal
      v-model:open="editModalOpen"
      title="修改电路图"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="editSubmitting"
      @ok="handleEdit"
      @cancel="resetEditForm"
    >
      <Form ref="editFormRef" :model="editFormState" :rules="editFormRules" layout="vertical">
        <Form.Item name="vehicleModelId" label="选择车型">
          <Select
            v-model:value="editFormState.vehicleModelId"
            :options="vehicleModelOptions"
            :loading="vehicleModelLoading"
            placeholder="请选择车型"
            not-found-content="暂无可选车型"
          />
        </Form.Item>

        <Form.Item name="name" label="电路图名称">
          <Input
            v-model:value="editFormState.name"
            placeholder="请输入电路图名称"
            allow-clear
            @press-enter="handleEdit"
          />
        </Form.Item>
      </Form>
    </Modal>

    <!-- 电路图 AI 生成进度面板（阶段推进目前为 mock，接入 SSE 后由后端事件驱动） -->
    <CircuitGenerateProgressModal
      v-model:open="genPanelOpen"
      :task="genActiveTask"
      @background="onGenBackground"
      @cancel="onGenCancel"
      @retry="onGenRetry"
      @view="onGenView"
      @close="onGenClose"
    />
  </div>
</template>

<style scoped>
.circuit-page__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.circuit-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 10px;
}

.circuit-page__title::before {
  content: '';
  width: 4px;
  height: 20px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
}

.circuit-page__filter {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

/* 名称列的「已拆成 N 张」标记由 customRender 生成，拿不到 scoped 属性，只能 :deep 命中 */
.circuit-page :deep(.circuit-page__name) {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.circuit-page :deep(.circuit-page__name-tag) {
  margin: 0;
  font-size: 12px;
}

</style>
