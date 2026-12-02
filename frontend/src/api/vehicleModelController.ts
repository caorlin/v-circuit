// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 新增车型接口 POST /vehicle/model/add */
export async function addVehicleModel(
  body: API.VehicleModelAddRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/vehicle/model/add', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 删除车型接口 DELETE /vehicle/model/delete */
export async function deleteVehicleModel(
  body: API.DeleteRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/vehicle/model/delete', {
    method: 'DELETE',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 获取车型列表 POST /vehicle/model/list/${param0} */
export async function getVehicleModelList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getVehicleModelListParams,
  body: API.VehicleModelQueryRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponsePageVehicleModelVO>(`/vehicle/model/list/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 此处后端没有提供注释 GET /vehicle/model/option/${param0} */
export async function getVehicleModelOption(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getVehicleModelOptionParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseListVehicleModelVO>(`/vehicle/model/option/${param0}`, {
    method: 'GET',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 更新车型接口 POST /vehicle/model/update */
export async function updateVehicleModel(
  body: API.VehicleModelUpdateRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/vehicle/model/update', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}
