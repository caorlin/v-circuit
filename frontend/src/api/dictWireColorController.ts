// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 新增别名 POST /dict/wire-color/alias/add */
export async function addAlias(body: API.DictWireColorAlias, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/dict/wire-color/alias/add', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 删除别名（逻辑删除） POST /dict/wire-color/alias/delete */
export async function deleteAlias(body: API.DeleteRequest, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/dict/wire-color/alias/delete', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 别名列表（车型生效视图，可按基色过滤） GET /dict/wire-color/alias/list */
export async function listAlias(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listAliasParams,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseListDictWireColorAlias>('/dict/wire-color/alias/list', {
    method: 'GET',
    params: {
      ...params,
    },
    ...(options || {}),
  })
}

/** 新增基色 POST /dict/wire-color/base/add */
export async function addBase(body: API.DictWireColor, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/dict/wire-color/base/add', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 停用基色 POST /dict/wire-color/base/disable */
export async function disableBase(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.disableBaseParams,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/dict/wire-color/base/disable', {
    method: 'POST',
    params: {
      ...params,
    },
    ...(options || {}),
  })
}

/** 基色列表（车型生效视图） GET /dict/wire-color/base/list */
export async function listBase(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.listBaseParams,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseListDictWireColor>('/dict/wire-color/base/list', {
    method: 'GET',
    params: {
      ...params,
    },
    ...(options || {}),
  })
}

/** 修改基色（含停用：enabled=0） POST /dict/wire-color/base/update */
export async function updateBase(body: API.DictWireColor, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/dict/wire-color/base/update', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 手动刷新解析器内存缓存 POST /dict/wire-color/refresh */
export async function refresh(options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/dict/wire-color/refresh', {
    method: 'POST',
    ...(options || {}),
  })
}

/** 重解析记录（幂等） POST /dict/wire-color/reparse */
export async function reparse(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.reparseParams,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseLong>('/dict/wire-color/reparse', {
    method: 'POST',
    params: {
      ...params,
    },
    ...(options || {}),
  })
}

/** 查询未识别线色的去重原值及出现次数（不限车型时返回全量） GET /dict/wire-color/unmapped */
export async function unmapped(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.unmappedParams,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseMapStringLong>('/dict/wire-color/unmapped', {
    method: 'GET',
    params: {
      ...params,
    },
    ...(options || {}),
  })
}
