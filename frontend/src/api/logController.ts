// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 获取操作日志列表 POST /log/list */
export async function getLogList(body: API.LogQueryRequest, options?: { [key: string]: any }) {
  return request<API.BaseResponsePageLogVO>('/log/list', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}
