import { getFileList } from '@/api/fileController'
import request, { type BlobDownload } from '@/request'
import { toLongParam, type LongId } from '@/utils/json'

// 保留手写的 multipart 和 Blob 请求配置，避免 openapi2ts 重新生成时覆盖。
export interface SchematicPdfMetadata extends Omit<API.FileMetadataVO, 'id' | 'fileId'> {
  id: string
  fileId?: string
}

export interface SchematicPdf {
  id: string
  name: string
  createTime?: string
}

export interface SchematicPinRow {
  nodeCode: string
  componentName: string
  pinNumber: string
  definition: string
  pageNumber: number | null
  status: string
}

export interface SchematicPinSaveResult {
  nodeCount: number
  savedCount: number
}

interface FileMetadataResponse {
  data?: Omit<API.FileMetadataVO, 'id' | 'fileId'> & { id?: LongId; fileId?: LongId }
}

const SCHEMATIC_REQUEST_TIMEOUT = 120_000
const SCHEMATIC_LIST_PAGE_SIZE = 100

function requirePathId(value: LongId, message: string): LongId {
  const id = toLongParam(value)
  if (id === undefined) {
    throw new Error(message)
  }
  return id
}

export async function listSchematicPdfs(
  projectId: LongId,
  vehicleModelId: LongId,
  isCurrent = () => true,
): Promise<SchematicPdf[]> {
  const project = requirePathId(projectId, '请选择项目')
  const model = requirePathId(vehicleModelId, '请选择车型')
  const pdfs = new Map<string, SchematicPdf>()

  for (let pageNum = 1; isCurrent(); pageNum++) {
    const response = await getFileList(
      {
        // 生成的类型只声明 number；实际始终透传 Long ID，避免精度丢失。
        projectId: project as number,
        vehicleModelId: model as number,
        pageNum,
        pageSize: SCHEMATIC_LIST_PAGE_SIZE,
        sortField: 'id',
        sortOrder: 'descend',
      },
      { parseNestedJson: false },
    )
    if (!isCurrent()) return []

    const records = response?.data
    if (!Array.isArray(records)) {
      throw new Error('原理图文件列表返回的数据格式有误')
    }
    for (const record of records) {
      if (record.fileType?.toLowerCase() !== 'pdf') continue

      const status = record.status?.toLowerCase()
      if (status && status !== 'uploaded' && status !== 'completed') continue

      const id = String(toLongParam(record.fileMetadataId) ?? '')
      if (!/^[1-9]\d*$/.test(id) || pdfs.has(id)) continue

      pdfs.set(id, { id, name: record.filename || `原理图 ${id}`, createTime: record.createTime })
    }
    if (records.length < SCHEMATIC_LIST_PAGE_SIZE) break
  }

  return [...pdfs.values()]
}

export async function uploadSchematicPdf(
  projectId: LongId,
  vehicleModelId: LongId,
  file: File,
): Promise<SchematicPdfMetadata> {
  const project = requirePathId(projectId, '请选择项目')
  const model = requirePathId(vehicleModelId, '请选择车型')
  const form = new FormData()
  form.append('file', file)

  const response = await request<FileMetadataResponse>(`/file/upload/${project}/${model}`, {
    method: 'POST',
    data: form,
    parseNestedJson: false,
    timeout: SCHEMATIC_REQUEST_TIMEOUT,
  })

  const metadata = response?.data
  const id = toLongParam(metadata?.id)
  if (id === undefined) {
    throw new Error('上传响应缺少有效的文件元数据 ID')
  }
  const fileId = toLongParam(metadata?.fileId)
  return { ...metadata, id: String(id), fileId: fileId === undefined ? undefined : String(fileId) }
}

export async function querySchematicPins(
  fileMetadataId: LongId,
  nodeCodes: readonly string[],
): Promise<SchematicPinRow[]> {
  const id = requirePathId(fileMetadataId, '请选择已上传的原理图 PDF')
  const response = await request<{ data?: SchematicPinRow[] }>(`/file/${id}/pins/query`, {
    method: 'POST',
    data: { nodeCodes },
    parseNestedJson: false,
    timeout: SCHEMATIC_REQUEST_TIMEOUT,
  })
  if (!Array.isArray(response?.data)) {
    throw new Error('针脚查询返回的数据格式有误')
  }
  return response.data
}

export async function saveSchematicPins(
  fileMetadataId: LongId,
  nodeCodes: readonly string[],
): Promise<SchematicPinSaveResult> {
  const id = requirePathId(fileMetadataId, '请选择已上传的原理图 PDF')
  const response = await request<{ data?: SchematicPinSaveResult }>(`/file/${id}/pins/save`, {
    method: 'POST',
    data: { nodeCodes },
    parseNestedJson: false,
    timeout: SCHEMATIC_REQUEST_TIMEOUT,
  })
  const result = response?.data
  if (
    !result ||
    !Number.isInteger(result.nodeCount) ||
    result.nodeCount < 1 ||
    !Number.isInteger(result.savedCount) ||
    result.savedCount < 0
  ) {
    throw new Error('针脚保存返回的数据格式有误')
  }
  return result
}

export async function importSchematicNodeCodes(file: File): Promise<string[]> {
  const form = new FormData()
  form.append('file', file)

  const response = await request<{ data?: string[] }>('/file/pins/node-codes', {
    method: 'POST',
    data: form,
    parseNestedJson: false,
    timeout: SCHEMATIC_REQUEST_TIMEOUT,
  })
  if (!Array.isArray(response?.data) || !response.data.every((code) => typeof code === 'string')) {
    throw new Error('图纸编号 Excel 返回的数据格式有误')
  }
  if (!response.data.length) {
    throw new Error('Excel 中没有图纸编号')
  }
  return response.data
}

export function downloadSchematicNodeTemplate(): Promise<BlobDownload> {
  return request<BlobDownload>('/file/pins/node-codes/template', {
    method: 'GET',
    responseType: 'blob',
    expectedBlobContentType: 'application/octet-stream',
    timeout: SCHEMATIC_REQUEST_TIMEOUT,
  })
}

export async function exportSchematicPins(
  fileMetadataId: LongId,
  nodeCodes: readonly string[],
): Promise<BlobDownload> {
  const id = requirePathId(fileMetadataId, '请选择已上传的原理图 PDF')
  return request<BlobDownload>(`/file/${id}/pins/export`, {
    method: 'POST',
    data: { nodeCodes },
    responseType: 'blob',
    expectedBlobContentType: 'application/octet-stream',
    timeout: SCHEMATIC_REQUEST_TIMEOUT,
  })
}
