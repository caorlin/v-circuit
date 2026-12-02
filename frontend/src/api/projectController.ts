// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 添加项目接口 POST /project/add */
export async function addProject(body: API.ProjectAddRequest, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/project/add', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 删除项目接口 DELETE /project/delete */
export async function deleteProject(body: API.DeleteRequest, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/project/delete', {
    method: 'DELETE',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 获取项目列表接口 POST /project/list */
export async function getProjectList(
  body: API.ProjectQueryRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponsePageProjectVO>('/project/list', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 更新项目接口 POST /project/update */
export async function updateProject(
  body: API.ProjectUpdateRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/project/update', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}
