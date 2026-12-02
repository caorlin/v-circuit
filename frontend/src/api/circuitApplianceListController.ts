// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 删除电器清单接口 DELETE /circuit/appliance/list/delete */
export async function deleteApplianceList(
  body: API.DeleteRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/circuit/appliance/list/delete', {
    method: 'DELETE',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 删除电器清单项接口 DELETE /circuit/appliance/list/delete/item */
export async function deleteApplianceListItem(
  body: API.DeleteRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/circuit/appliance/list/delete/item', {
    method: 'DELETE',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 下载电器清单模板接口 GET /circuit/appliance/list/download/template */
export async function downloadApplianceTemplate(options?: { [key: string]: any }) {
  return request<any>('/circuit/appliance/list/download/template', {
    method: 'GET',
    ...(options || {}),
  })
}

/** 导出电器清单接口 POST /circuit/appliance/list/export/${param0}/${param1} */
export async function exportApplianceList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.exportApplianceListParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, ...queryParams } = params
  return request<any>(`/circuit/appliance/list/export/${param0}/${param1}`, {
    method: 'POST',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 获取电器清单接口 GET /circuit/appliance/list/get/${param0}/${param1} */
export async function getApplianceList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getApplianceListParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, ...queryParams } = params
  return request<API.BaseResponseListApplianceListVO>(
    `/circuit/appliance/list/get/${param0}/${param1}`,
    {
      method: 'GET',
      params: { ...queryParams },
      ...(options || {}),
    }
  )
}

/** 获取电器清单详情接口 POST /circuit/appliance/list/get/list/${param0}/${param1} */
export async function getApplianceLists(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getApplianceListsParams,
  body: API.ApplianceListRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, ...queryParams } = params
  return request<API.BaseResponsePageApplianceListItemVO>(
    `/circuit/appliance/list/get/list/${param0}/${param1}`,
    {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      params: { ...queryParams },
      data: body,
      ...(options || {}),
    }
  )
}

/** 更新电器清单接口 PUT /circuit/appliance/list/update */
export async function updateApplianceList(
  body: API.ApplianceListUpdateRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/circuit/appliance/list/update', {
    method: 'PUT',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 上传电器清单接口 POST /circuit/appliance/list/upload/${param0}/${param1} */
export async function uploadApplianceList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.uploadApplianceListParams,
  body: {},
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/appliance/list/upload/${param0}/${param1}`, {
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
