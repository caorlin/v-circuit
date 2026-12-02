// @ts-ignore
/* eslint-disable */
import request from '@/request'

/** 创建电路接口 POST /circuit/create/${param0} */
export async function createCircuit(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.createCircuitParams,
  body: API.DiagramCreateRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/create/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 获取电路图 GET /circuit/diagram/${param0}/${param1}/${param2} */
export async function getCircuitDiagram(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getCircuitDiagramParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, diagramId: param2, ...queryParams } = params
  return request<API.BaseResponseString>(`/circuit/diagram/${param0}/${param1}/${param2}`, {
    method: 'GET',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 删除电路图接口 POST /circuit/diagram/delete/${param0}/${param1} */
export async function deleteCircuitDiagram(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.deleteCircuitDiagramParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/diagram/delete/${param0}/${param1}`, {
    method: 'POST',
    params: {
      ...queryParams,
      request: undefined,
      ...queryParams['request'],
    },
    ...(options || {}),
  })
}

/** 获取电路图列表 GET /circuit/diagram/list/${param0} */
export async function getCircuitDiagramList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getCircuitDiagramListParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponsePageCircuitDiagramListVO>(`/circuit/diagram/list/${param0}`, {
    method: 'GET',
    params: {
      ...queryParams,
      request: undefined,
      ...queryParams['request'],
    },
    ...(options || {}),
  })
}

/** 获取电路图血缘信息 编辑/查看页据此显示「这是 xx 拆出来的第 N 张」与撤销入口；不含 diagram_json GET /circuit/diagram/meta/${param0}/${param1}/${param2} */
export async function getCircuitDiagramMeta(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getCircuitDiagramMetaParams,
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, diagramId: param2, ...queryParams } = params
  return request<API.BaseResponseCircuitDiagramMetaVO>(
    `/circuit/diagram/meta/${param0}/${param1}/${param2}`,
    {
      method: 'GET',
      params: { ...queryParams },
      ...(options || {}),
    }
  )
}

/** 更新电路图接口 POST /circuit/diagram/update/${param0} */
export async function updateCircuitDiagram(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateCircuitDiagramParams,
  body: API.DiagramUpdateRequest,
  options?: { [key: string]: any }
) {
  const { id: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/diagram/update/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 删除电路图对插关系接口 DELETE /circuit/docking/plugin/delete */
export async function deleteCircuitDockingPlugin(
  body: API.DeleteRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/circuit/docking/plugin/delete', {
    method: 'DELETE',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 获取电路图对插关系列表 POST /circuit/docking/plugin/list/${param0} */
export async function getCircuitDockingPluginList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getCircuitDockingPluginListParams,
  body: API.DockingPluginQueryRequest,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponsePageCircuitDockingPluginVO>(
    `/circuit/docking/plugin/list/${param0}`,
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

/** 保存电路图对插关系接口 POST /circuit/docking/plugin/save/${param0} */
export async function saveCircuitDockingPlugin(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.saveCircuitDockingPluginParams,
  body: API.DockingPluginSaveRequest,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/docking/plugin/save/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 更新电路图对插关系接口 PUT /circuit/docking/plugin/update/${param0} */
export async function updateCircuitDockingPlugin(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.updateCircuitDockingPluginParams,
  body: API.DockingPluginUpdateRequest,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/docking/plugin/update/${param0}`, {
    method: 'PUT',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 上传电路图对插关系接口 POST /circuit/docking/plugin/upload/${param0} */
export async function uploadCircuitDockingPlugin(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.uploadCircuitDockingPluginParams,
  body: {},
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/docking/plugin/upload/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 导出电路图对插关系接口 POST /circuit/export/docking/plugin/${param0} */
export async function exportCircuitDockingPlugin(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.exportCircuitDockingPluginParams,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<any>(`/circuit/export/docking/plugin/${param0}`, {
    method: 'POST',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 生成电路图接口 POST /circuit/generate/diagram/${param0} */
export async function generateCircuitDiagram(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.generateCircuitDiagramParams,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseString>(`/circuit/generate/diagram/${param0}`, {
    method: 'POST',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 获取电路图接线功能列表 POST /circuit/pin/function/list/${param0} */
export async function getCircuitPinFunctionList(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getCircuitPinFunctionListParams,
  body: API.PinFunctionQueryRequest,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponsePageCircuitPinFunctionVO>(`/circuit/pin/function/list/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 上传电路图针脚功能接口 POST /circuit/pin/function/upload/${param0} */
export async function uploadCircuitPinFunction(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.uploadCircuitPinFunctionParams,
  body: {},
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/pin/function/upload/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 获取文章生成进度(SSE) GET /circuit/progress/${param0} */
export async function getProgress(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getProgressParams,
  options?: { [key: string]: any }
) {
  const { taskId: param0, ...queryParams } = params
  return request<API.SseEmitter>(`/circuit/progress/${param0}`, {
    method: 'GET',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 拆分落库接口 POST /circuit/split/apply/${param0} */
export async function applySplit(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.applySplitParams,
  body: API.SplitApplyRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseListLong>(`/circuit/split/apply/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 拆分规划接口 POST /circuit/split/plan/${param0} */
export async function splitPlan(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.splitPlanParams,
  body: API.SplitPlanRequest,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseSplitPlanVO>(`/circuit/split/plan/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** AI 拆分计划接口（M3） POST /circuit/split/plan/${param0}/ai */
export async function splitPlanByAi(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.splitPlanByAiParams,
  body: API.AiSplitPlanRequest,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseAiSplitPlanVO>(`/circuit/split/plan/${param0}/ai`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 拆分回滚接口 POST /circuit/split/rollback/${param0} */
export async function rollbackSplit(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.rollbackSplitParams,
  body: API.SplitRollbackRequest,
  options?: { [key: string]: any }
) {
  const { projectId: param0, ...queryParams } = params
  return request<API.BaseResponseListLong>(`/circuit/split/rollback/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 更新连接关系接口 PUT /circuit/update/wires */
export async function updateCircuitWire(
  body: API.CircuitWiresUpdateRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponseBoolean>('/circuit/update/wires', {
    method: 'PUT',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 删除连接关系接口 DELETE /circuit/wires/delete */
export async function deleteCircuitWire(body: API.DeleteRequest, options?: { [key: string]: any }) {
  return request<API.BaseResponseBoolean>('/circuit/wires/delete', {
    method: 'DELETE',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 导出线束接线列表 POST /circuit/wires/export/${param0} */
export async function exportCircuitWire(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.exportCircuitWireParams,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<any>(`/circuit/wires/export/${param0}`, {
    method: 'POST',
    params: { ...queryParams },
    ...(options || {}),
  })
}

/** 新增连接关系接口 POST /circuit/wires/insert/${param0} */
export async function insertCircuitWire(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.insertCircuitWireParams,
  body: API.CircuitWiresInsertRequest,
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/wires/insert/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 获取线束接线列表 POST /circuit/wires/list */
export async function listCircuitWires(
  body: API.CircuitWiresQueryRequest,
  options?: { [key: string]: any }
) {
  return request<API.BaseResponsePageCircuitWiresVO>('/circuit/wires/list', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  })
}

/** 此处后端没有提供注释 POST /circuit/wires/upload/${param0} */
export async function uploadCircuitWires(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.uploadCircuitWiresParams,
  body: {},
  options?: { [key: string]: any }
) {
  const { diagramId: param0, ...queryParams } = params
  return request<API.BaseResponseBoolean>(`/circuit/wires/upload/${param0}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    params: { ...queryParams },
    data: body,
    ...(options || {}),
  })
}

/** 验证电路图连接关系接口 POST /circuit/wires/valid/${param0}/${param1} */
export async function validCircuitWires(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.validCircuitWiresParams,
  body: {},
  options?: { [key: string]: any }
) {
  const { projectId: param0, vehicleModelId: param1, ...queryParams } = params
  return request<API.BaseResponseListWireImportIssueVO>(
    `/circuit/wires/valid/${param0}/${param1}`,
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
