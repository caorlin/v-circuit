import request from '@/request'
import { toLongParam, type LongId } from '@/utils/json'

export interface PinDefinitionScope {
  projectId: LongId
  vehicleModelId: LongId
}

export interface PinDefinitionRow {
  id: string
  nodeCode: string
  pinNumber?: string | null
  componentName?: string
  definition?: string | null
  fileMetadataId?: LongId | null
  sourceFileName?: string | null
  pageNumber?: number | null
  status: string
  updateTime?: string
}

export interface PinDefinitionInput extends PinDefinitionScope {
  nodeCode: string
  pinNumber: string
  componentName: string
  definition: string
}

export interface PinDefinitionQuery extends PinDefinitionScope {
  pageNum: number
  pageSize: number
  nodeCode: string
  definition: string
}

function scopeParams(scope: PinDefinitionScope) {
  const projectId = toLongParam(scope.projectId)
  const vehicleModelId = toLongParam(scope.vehicleModelId)
  if (!projectId || !vehicleModelId) throw new Error('请选择项目和车型')
  // Long ID 原样透传，避免车型或记录的雪花 ID 转为 number 后丢失精度。
  return { projectId, vehicleModelId }
}

function recordId(id: string) {
  const value = toLongParam(id)
  if (!value) throw new Error('针脚定义 ID 无效')
  return value
}

export async function listPinDefinitions(query: PinDefinitionQuery) {
  const response = await request<{ data?: { records?: PinDefinitionRow[]; total?: number } }>(
    '/circuit/pin-definitions/list',
    {
      method: 'POST',
      data: { ...query, ...scopeParams(query) },
      parseNestedJson: false,
    },
  )
  if (!Array.isArray(response?.data?.records)) throw new Error('针脚定义列表返回格式有误')
  return {
    records: response.data.records.map((row) => ({ ...row, id: String(row.id) })),
    total: Number(response.data.total ?? 0),
  }
}

export async function savePinDefinition(input: PinDefinitionInput, id?: string) {
  const response = await request<{ data?: boolean }>(
    id ? `/circuit/pin-definitions/${recordId(id)}` : '/circuit/pin-definitions',
    {
      method: id ? 'PUT' : 'POST',
      data: { ...input, ...scopeParams(input) },
    },
  )
  if (response?.data !== true) throw new Error('保存针脚定义失败')
}

export async function deletePinDefinition(scope: PinDefinitionScope, id: string) {
  const response = await request<{ data?: boolean }>(`/circuit/pin-definitions/${recordId(id)}`, {
    method: 'DELETE',
    params: scopeParams(scope),
  })
  if (response?.data !== true) throw new Error('删除针脚定义失败')
}
