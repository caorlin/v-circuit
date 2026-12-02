// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 获取压缩包解压文件详情接口 GET /file/arhive/get/${param0}/${param1} */
export async function getArchiveFileById(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getArchiveFileByIdParams,
  options?: { [key: string]: any }
) {
  const { id: param0, fileType: param1, ...queryParams } = params
  return request<API.BaseResponseListFileMetadataVO>(`/file/arhive/get/${param0}/${param1}`, {
    method: 'GET',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 删除文件接口 DELETE /file/delete */
export async function deleteFile(body: API.DeleteRequest, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/file/delete', {
    method: 'DELETE',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 文件下载接口 目前只支持下载解析后的 EXCEL 文件 GET /file/download/${param0} */
export async function download(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.downloadParams,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params
  return request<any>(`/file/download/${param0}`, {
    method: 'GET',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 获取指定文件的指定 Sheet 名称的数据 GET /file/excel/get/data/${param0}/${param1} */
export async function getExcelSheetData(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getExcelSheetDataParams,
  options?: { [key: string]: any }
) {
  const { fileMetadataId: param0, sheetName: param1, ...queryParams } = params
  return request<API.BaseResponseExcelSheetDataVO>(`/file/excel/get/data/${param0}/${param1}`, {
    method: 'GET',
    params: {
      ...queryParams,
    },
    ...(options || {}),
  })
}

/** 获取 Excel 文件 sheet 列表 GET /file/excel/sheet/list/${param0} */
export async function getExcelSheetList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getExcelSheetListParams,
  options?: { [key: string]: any }
) {
  const { fileMetadataId: param0, ...queryParams } = params
  return request<API.BaseResponseListExcelSheetVO>(`/file/excel/sheet/list/${param0}`, {
    method: 'GET',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 修改 Excel 文件内容 PUT /file/excel/update/cells/${param0}/${param1} */
export async function updateExcelCells(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateExcelCellsParams,
  body: API.ExcelCellsUpdateRequest[],
  options?: { [key: string]: any }
) {
  const { fileMetadataId: param0, sheetName: param1, ...queryParams } = params
  return request<API.BaseResponseResponseEntityVoid>(
    `/file/excel/update/cells/${param0}/${param1}`,
    {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
      },
      params: { ...queryParams },
      data: body,
      ...(options || {}),
    }
  )
}

/** 获取文件列表 POST /file/list */
export async function getFileList(
  body: API.CircuitFileQueryRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseListCircuitFileVO>('/file/list', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 文件上传接口 支持单文件或压缩包上传 POST /file/upload/${param0}/${param1} */
export async function upload(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.uploadParams,
  body: {},
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, ...queryParams } = params
  return request<API.BaseResponseFileMetadataVO>(`/file/upload/${param0}/${param1}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: {
      ...queryParams,
    },
    data: body,
    ...(options || {}),
  })
}
