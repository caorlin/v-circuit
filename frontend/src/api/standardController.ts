// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 根据项目ID获取标准详情 GET /standard/detail/${param0} */
export async function getStandardDetail(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getStandardDetailParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseStandardVO>(`/standard/detail/${param0}`, {
    method: 'GET',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 生成标准符号 POST /standard/generate/${param0} */
export async function generateStandard(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.generateStandardParams,
  body: {
    request: API.StandardSymbolGenerateRequest
  },
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseString>(`/standard/generate/${param0}`, {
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

/** 重置标准符号 POST /standard/reset/${param0}/${param1} */
export async function resetStandard(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.resetStandardParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, symbolKey: param1, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/standard/reset/${param0}/${param1}`, {
    method: 'POST',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 重置标准符号 POST /standard/reset/all/${param0} */
export async function resetAllStandard(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.resetAllStandardParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/standard/reset/all/${param0}`, {
    method: 'POST',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 重置标准符号保险丝样式 POST /standard/reset/fuse/style/${param0}/${param1} */
export async function resetFuseStyle(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.resetFuseStyleParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, fuseKey: param1, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/standard/reset/fuse/style/${param0}/${param1}`, {
    method: 'POST',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 保存标准符号融合颜色 POST /standard/save/fuse/color/${param0} */
export async function saveFuseColor(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.saveFuseColorParams,
  body: API.StandardFuseColorSaveRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/standard/save/fuse/color/${param0}`, {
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

/** 保存标准符号样式 POST /standard/save/shape/style/${param0} */
export async function saveShapeStyle(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.saveShapeStyleParams,
  body: API.StandardShapeStyleSaveRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/standard/save/shape/style/${param0}`, {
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

/** 保存符号几何接口 POST /standard/save/symbol/${param0} */
export async function saveSymbolGeometry(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.saveSymbolGeometryParams,
  body: API.StandardSymbolGeometrySaveRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/standard/save/symbol/${param0}`, {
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
