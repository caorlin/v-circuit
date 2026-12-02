declare namespace API {
  type AiSplitPlanRequest = {
    /** 自然语言诉求（空则不注入） */
    intent?: string
    /** 确定性基线/回退策略，默认 SEMANTIC */
    strategy?: string
    /** 属性聚类策略（仅 SEMANTIC 生效），默认 auto */
    semanticStrategy?: string
  }

  type AiSplitPlanVO = {
    /** 实际生效的分区 */
    groups?: SplitGroupVO[]
    /** 跨规则冲突 */
    conflicts?: SplitConflictVO[]
    /** 被拆散到多个分区的保险丝盒 */
    containerConflicts?: SplitContainerConflictVO[]
    /** 未匹配关键词 */
    unmatchedKeywords?: string[]
    /** 参与分组的元件总数 */
    totalNodes?: number
    /** 未被任何分区接走的导线 id */
    droppedEdges?: string[]
    /** 未归属导线数量 */
    droppedEdgeCount?: number
    /** AI 计划降级标记 */
    degraded?: boolean
    /** 降级原因（未降级为 null） */
    degradeReason?: string
    /** AI 空分区种子（kw:/no:/unit: 前缀） */
    unmatchedSeeds?: string[]
    shadowPlan?: SplitPlanVO
    /** AI 解释（组级理由 + 全局说明） */
    explanation?: string[]
    provenance?: ProvenanceVO
  }

  type ApplianceListItemVO = {
    /** 电器清单清单id */
    id?: number
    /** 所属项目 */
    projectName?: string
    /** 所属车型 */
    vehicleModelName?: number
    /** 清单名称（如电源模块、控制模块 */
    applianceListName?: string
    /** 图纸编号 */
    drawingNo?: string
    /** 编号 */
    number?: string
    /** 元件/部件名称 */
    partName?: string
    /** 针脚数量 */
    pinCount?: string
    /** 元件类型 */
    type?: string
    /** 说明 */
    explanation?: string
    /** 备注 */
    remarks?: string
    /** 描述 */
    description?: string
    /** 创建者 */
    creator?: string
    /** 创建时间 */
    createTime?: string
    /** 更新日期 */
    updateTime?: string
  }

  type ApplianceListRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 电器清单id */
    applianceListId?: number
  }

  type ApplianceListUpdateRequest = {
    /** 电器清单id */
    id?: number
    /** 电器清单名称 */
    applianceListName?: string
  }

  type ApplianceListVO = {
    /** 电器清单id */
    id?: number
    /** 电器清单模块名称 */
    moduleName?: string
  }

  type applySplitParams = {
    /** 项目id */
    projectId: number
  }

  type BaseResponseAiSplitPlanVO = {
    code?: number
    data?: AiSplitPlanVO
    message?: string
  }

  type BaseResponseBoolean = {
    code?: number
    data?: boolean
    message?: string
  }

  type BaseResponseCircuitDiagramMetaVO = {
    code?: number
    data?: CircuitDiagramMetaVO
    message?: string
  }

  type BaseResponseExcelSheetDataVO = {
    code?: number
    data?: ExcelSheetDataVO
    message?: string
  }

  type BaseResponseFileMetadataVO = {
    code?: number
    data?: FileMetadataVO
    message?: string
  }

  type BaseResponseListApplianceListVO = {
    code?: number
    data?: ApplianceListVO[]
    message?: string
  }

  type BaseResponseListCircuitFileVO = {
    code?: number
    data?: CircuitFileVO[]
    message?: string
  }

  type BaseResponseListDictWireColor = {
    code?: number
    data?: DictWireColor[]
    message?: string
  }

  type BaseResponseListDictWireColorAlias = {
    code?: number
    data?: DictWireColorAlias[]
    message?: string
  }

  type BaseResponseListExcelSheetVO = {
    code?: number
    data?: ExcelSheetVO[]
    message?: string
  }

  type BaseResponseListFileMetadataVO = {
    code?: number
    data?: FileMetadataVO[]
    message?: string
  }

  type BaseResponseListLong = {
    code?: number
    data?: number[]
    message?: string
  }

  type BaseResponseListVehicleModelVO = {
    code?: number
    data?: VehicleModelVO[]
    message?: string
  }

  type BaseResponseListWireImportIssueVO = {
    code?: number
    data?: WireImportIssueVO[]
    message?: string
  }

  type BaseResponseLoginUserVO = {
    code?: number
    data?: LoginUserVO
    message?: string
  }

  type BaseResponseLong = {
    code?: number
    data?: number
    message?: string
  }

  type BaseResponseMapStringLong = {
    code?: number
    data?: Record<string, any>
    message?: string
  }

  type BaseResponsePageApplianceListItemVO = {
    code?: number
    data?: PageApplianceListItemVO
    message?: string
  }

  type BaseResponsePageCircuitDiagramListVO = {
    code?: number
    data?: PageCircuitDiagramListVO
    message?: string
  }

  type BaseResponsePageCircuitDockingPluginVO = {
    code?: number
    data?: PageCircuitDockingPluginVO
    message?: string
  }

  type BaseResponsePageCircuitPinFunctionVO = {
    code?: number
    data?: PageCircuitPinFunctionVO
    message?: string
  }

  type BaseResponsePageCircuitWiresVO = {
    code?: number
    data?: PageCircuitWiresVO
    message?: string
  }

  type BaseResponsePageLogVO = {
    code?: number
    data?: PageLogVO
    message?: string
  }

  type BaseResponsePageProjectVO = {
    code?: number
    data?: PageProjectVO
    message?: string
  }

  type BaseResponsePageUserVO = {
    code?: number
    data?: PageUserVO
    message?: string
  }

  type BaseResponsePageVehicleModelVO = {
    code?: number
    data?: PageVehicleModelVO
    message?: string
  }

  type BaseResponseResponseEntityVoid = {
    code?: number
    data?: Record<string, any>
    message?: string
  }

  type BaseResponseSplitPlanVO = {
    code?: number
    data?: SplitPlanVO
    message?: string
  }

  type BaseResponseStandardVO = {
    code?: number
    data?: StandardVO
    message?: string
  }

  type BaseResponseString = {
    code?: number
    data?: string
    message?: string
  }

  type CircuitDiagramListVO = {
    /** 电路图ID */
    id?: number
    /** 电路图名称 */
    name?: string
    /** 关联的车型名称 */
    vehicleModelName?: string
    /** 电路图结果JSON数据 */
    diagramJson?: string
    /** 电路图状态：NOT_STARTED/IN_PROGRESS/COMPLETED/FAILED */
    status?: string
    /** 电路图状态描述：未开始/进行中/已完成/失败 */
    statusDesc?: string
    /** 创建人用户名称 */
    creatorName?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
    /** 源电路图ID：非空即代表这张图是拆分产物；普通图为 null */
    sourceDiagramId?: number
    /** 拆分批次标识：同一次拆出来的多张图共享同一个值；普通图为 null */
    splitGroup?: string
    /** 该源图已拆出的子图数量：仅 treeMode 的根行有值，0/ null 表示没有产物 */
    splitCount?: number
  }

  type CircuitDiagramMetaVO = {
    /** 电路图ID */
    id?: number
    /** 电路图名称 */
    name?: string
    /** 电路图状态：NOT_STARTED/IN_PROGRESS/COMPLETED/FAILED */
    status?: string
    /** 电路图状态描述 */
    statusDesc?: string
    /** 所属项目ID */
    projectId?: number
    /** 关联车型ID */
    vehicleModelId?: number
    /** 源电路图ID：非空即代表这张图是拆分产物；普通图为 null */
    sourceDiagramId?: number
    /** 源电路图名称：源图已删除时为空串 */
    sourceDiagramName?: string
    /** 拆分批次标识：同一次拆出来的多张图共享；普通图为 null */
    splitGroup?: string
    /** 该图在同族里的序号（1 起）：仅拆分产物有值，根图为 null */
    splitIndex?: number
    /** 同族图数量：根行=已拆出的子图张数；子图行=整族张数（含源图） */
    splitCount?: number
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type CircuitDockingPluginVO = {
    /** 主键ID */
    id?: number
    /** 电路图ID */
    diagramName?: string
    /** 线束名称A */
    harnessNameA?: string
    /** 插件A */
    connectorA?: string
    /** 连接符,固定为《 */
    connectorSymbol?: string
    /** 线束名称B */
    harnessNameB?: string
    /** 插件B */
    connectorB?: string
    /** 创建人用户ID */
    creator?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type CircuitFileQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 文件名称 */
    fileName?: string
    /** 用户名称 */
    userName?: string
    /** 文件状态 */
    fileStatus?: string
    /** 解析状态：none/parsing/completed/failed，上传的是PDF文件时才有该字段 */
    parseStatus?: string
    /** 项目id */
    projectId?: number
    /** 车型id */
    vehicleModelId?: number
  }

  type CircuitFileVO = {
    /** 主键id */
    id?: number
    /** 文件元数据id */
    fileMetadataId?: number
    /** 上传用户id */
    username?: string
    /** 文件名称 */
    filename?: string
    /** 绑定的车型id */
    vehicleModelId?: number
    /** 文件类型: PDF/压缩包 */
    fileType?: string
    /** 文件状态：pending/uploading/extracting/completed/failed */
    status?: string
    /** 解析状态：none/parsing/completed/failed，上传的是PDF文件时才有该字段 */
    parseStatus?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type CircuitPinFunctionVO = {
    /** 主键ID */
    id?: number
    /** 电路图名称 */
    diagramName?: string
    /** 线束名称 */
    harnessName?: string
    /** 线号 */
    wireNumber?: string
    /** 定义/说明 */
    definition?: string
    /** 创建人用户 */
    creatorName?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type CircuitWiresInsertRequest = {
    /** 线号 */
    wireNo?: string
    /** From节点名 */
    fromNode?: string
    /** From孔位 */
    fromPin?: string
    /** To节点名 */
    toNode?: string
    /** To孔位 */
    toPin?: string
    /** 线径 */
    wireDiameter?: number
    /** 线色 */
    wireColor?: string
    /** 线规 */
    wireGauge?: string
    /** 线长 */
    wireLength?: number
    /** 模块代码 */
    moduleCode?: string
    /** 线束名称 */
    harnessName?: string
    /** 针脚定义 */
    definition?: string
  }

  type CircuitWiresQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 电路图id */
    diagramId?: number
  }

  type CircuitWiresUpdateRequest = {
    /** 主键 */
    id?: number
    /** 线号 */
    wireNo?: string
    /** From节点名 */
    fromNode?: string
    /** From孔位 */
    fromPin?: string
    /** To节点名 */
    toNode?: string
    /** To孔位 */
    toPin?: string
    /** 线径 */
    wireDiameter?: number
    /** 线色 */
    wireColor?: string
    /** 线规 */
    wireGauge?: string
    /** 线长 */
    wireLength?: number
    /** 模块代码 */
    moduleCode?: string
  }

  type CircuitWiresVO = {
    /** 主键 */
    id?: number
    /** 项目名称 */
    projectName?: string
    /** 车型名称 */
    vehicleModelName?: string
    /** 线号 */
    wireNo?: string
    /** From节点名 */
    fromNode?: string
    /** From孔位 */
    fromPin?: string
    /** To节点名 */
    toNode?: string
    /** To孔位 */
    toPin?: string
    /** 线径 */
    wireDiameter?: number
    /** 线色 */
    wireColor?: string
    /** 线规 */
    wireGauge?: string
    /** 线长 */
    wireLength?: number
    /** 模块代码 */
    moduleCode?: string
    /** 创建人 */
    creator?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type createCircuitParams = {
    /** 项目id */
    projectId: number
  }

  type deleteCircuitDiagramParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
    request: DeleteRequest
  }

  type DeleteRequest = {
    /** id */
    id?: number
  }

  type DiagramCreateRequest = {
    /** 车辆模型ID */
    vehicleModelId?: number
    /** 电路图名称 */
    name?: string
  }

  type DiagramQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 电路名称 */
    name?: string
    /** 车辆模型ID */
    vehicleModelId?: number
    /** 折叠模式：只返回根图，默认 false（全部平铺，同族连续） */
    treeMode?: boolean
    /** 按源图ID拉它的拆分产物（展开子树时用） */
    sourceDiagramId?: number
  }

  type DiagramUpdateRequest = {
    /** 电路图名称 */
    name?: string
    /** 车辆模型ID */
    vehicleModelId?: number
    /** 电路图JSON数据 */
    circuitDiagramJson?: string
  }

  type DictWireColor = {
    id?: number
    /** 所属车型ID，0 表示通用模板（后端 Long 转字符串，勿转 number） */
    vehicleModelId?: number | string
    colorCode?: string
    nameZh?: string
    cssHex?: string
    sortNo?: number
    enabled?: number
    remark?: string
    createTime?: string
    updateTime?: string
    isDelete?: number
  }

  type DictWireColorAlias = {
    id?: number
    /** 所属车型ID，0 表示通用模板（后端 Long 转字符串，勿转 number） */
    vehicleModelId?: number | string
    alias?: string
    colorCode?: string
    source?: string
    remark?: string
    createTime?: string
    updateTime?: string
    isDelete?: number
  }

  type disableBaseParams = {
    id: number
  }

  type DockingPluginQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
  }

  type DockingPluginSaveRequest = {
    /** 线束名称A */
    harnessNameA?: string
    /** 插件A */
    connectorA?: string
    /** 连接符 通常为《 */
    connectorSymbol?: string
    /** 线束名称B */
    harnessNameB?: string
    /** 插件B */
    connectorB?: string
  }

  type DockingPluginUpdateRequest = {
    /** 主键 */
    id?: number
    /** 线束名称A */
    harnessNameA?: string
    /** 插件A */
    connectorA?: string
    /** 连接符 通常为《 */
    connectorSymbol?: string
    /** 线束名称B */
    harnessNameB?: string
    /** 插件B */
    connectorB?: string
  }

  type downloadParams = {
    /** 文件id */
    id: number
  }

  type ExcelCellsUpdateRequest = {
    /** 第几列 */
    row?: number
    /** 第几行 */
    col?: number
    /** 修改的内容 */
    value?: Record<string, any>
  }

  type ExcelSheetDataVO = {
    /** 总行数 */
    totalRows?: number
    /** 当前页码（从1开始） */
    pageNumber?: number
    /** 每页显示行数 */
    pageSize?: number
    /** 当前Sheet名称 */
    sheetName?: string
    /** 列头文本列表 */
    headers?: string[]
    /** 当前页的行数据 */
    rows?: string[][]
  }

  type ExcelSheetVO = {
    /** sheetName */
    sheetName?: string
    /** 总行数 */
    rowCount?: number
    /** 总列数 */
    colCount?: number
  }

  type exportApplianceListParams = {
    projectId: number
    vehicleModelId: number
  }

  type exportCircuitDockingPluginParams = {
    /** 电路图id */
    diagramId: number
  }

  type exportCircuitWireParams = {
    diagramId: number
  }

  type FileMetadataVO = {
    /** 文件元数据id */
    id?: number
    /** 文件id */
    fileId?: number
    /** 文件来源 */
    sourceFile?: string
    /** 原始文件名称 */
    originalName?: string
    /** 解析状态：none/parsing/completed/failed */
    parseStatus?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type FuseColor = {
    id?: number
    projectId?: number
    fuseKey?: string
    color?: string
    createTime?: string
    updateTime?: string
    isDelete?: number
  }

  type GateReportVO = {
    /** 是否通过 */
    valid?: boolean
    /** 违规项数 */
    violationCount?: number
    /** 违规清单 */
    violations?: ViolationVO[]
  }

  type generateCircuitDiagramParams = {
    /** 电路图id */
    diagramId: number
  }

  type generateStandardParams = {
    /** 项目ID */
    projectId: number
    /** 生成标准符号请求参数 */
    request: any
    /** 上传文件 */
    file: any
  }

  type getApplianceListParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
  }

  type getApplianceListsParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
  }

  type getArchiveFileByIdParams = {
    /** 文件id */
    id: number
    /** 文件类型 */
    fileType: string
  }

  type getCircuitDiagramListParams = {
    /** 项目id */
    projectId: number
    request: DiagramQueryRequest
  }

  type getCircuitDiagramMetaParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
    /** 电路图id */
    diagramId: number
  }

  type getCircuitDiagramParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
    /** 电路图id */
    diagramId: number
  }

  type getCircuitDockingPluginListParams = {
    /** 电路图id */
    diagramId: number
  }

  type getCircuitPinFunctionListParams = {
    /** 电路图id */
    diagramId: number
  }

  type getExcelSheetDataParams = {
    /** 文件元数据id */
    fileMetadataId: number
    /** sheetName */
    sheetName: string
    /** 页号 */
    pageNum: number
    /** 每页数据量 */
    pageSize: number
  }

  type getExcelSheetListParams = {
    fileMetadataId: number
  }

  type getProgressParams = {
    taskId: string
  }

  type getStandardDetailParams = {
    /** 项目ID */
    projectId: number
  }

  type getVehicleModelListParams = {
    /** 项目ID */
    projectId: number
  }

  type getVehicleModelOptionParams = {
    projectId: number
  }

  type Hit = {
    /** 命中的关键词 */
    keyword?: string
    /** 规则下标 */
    ruleIndex?: number
    /** 规则名 */
    ruleName?: string
  }

  type insertCircuitWireParams = {
    /** 电路图id */
    diagramId: number
  }

  type listAliasParams = {
    colorCode?: string
    /** 车型 id：雪花 id 用字符串传，转 number 会丢精度 */
    vehicleModelId?: number | string
  }

  type listBaseParams = {
    enabledOnly?: boolean
    /** 车型 id：雪花 id 用字符串传，转 number 会丢精度 */
    vehicleModelId?: number | string
  }

  type reparseParams = {
    /** 车型 id：雪花 id 用字符串传，转 number 会丢精度 */
    vehicleModelId?: number | string
    full?: boolean
  }

  type unmappedParams = {
    /** 车型 id：雪花 id 用字符串传，转 number 会丢精度 */
    vehicleModelId?: number | string
  }

  type LoginUserVO = {
    /** 主键id */
    id?: number
    /** 用户名 */
    username?: string
    /** 角色代码 */
    roleCode?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
    /** 用户项目信息 */
    userProjectVO?: UserProjectVO[]
    saTokenInfo?: SaTokenInfo
  }

  type LogQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 用户名 */
    username?: string
  }

  type LogVO = {
    /** 主键日志id */
    id?: number
    /** 调用用户ID（若已登录） */
    username?: string
    /** 请求方法：GET/POST/PUT/DELETE */
    requestMethod?: string
    /** 请求URI（不含域名） */
    requestUri?: string
    /** 请求参数（JSON格式，QueryString或RequestBody摘要） */
    requestParams?: string
    /** HTTP响应状态码 */
    responseStatus?: number
    /** 接口执行耗时（毫秒） */
    timeCost?: number
    /** 执行类名 */
    className?: string
    /** 执行方法名 */
    methodName?: string
    /** 客户端IP */
    ipAddress?: string
    /** User-Agent */
    userAgent?: string
    /** 异常信息（若发生） */
    exception?: string
    /** 记录时间 */
    createTime?: string
  }

  type OrderItem = {
    column?: string
    asc?: boolean
  }

  type PageApplianceListItemVO = {
    records?: ApplianceListItemVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageApplianceListItemVO
    searchCount?: PageApplianceListItemVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageCircuitDiagramListVO = {
    records?: CircuitDiagramListVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageCircuitDiagramListVO
    searchCount?: PageCircuitDiagramListVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageCircuitDockingPluginVO = {
    records?: CircuitDockingPluginVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageCircuitDockingPluginVO
    searchCount?: PageCircuitDockingPluginVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageCircuitPinFunctionVO = {
    records?: CircuitPinFunctionVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageCircuitPinFunctionVO
    searchCount?: PageCircuitPinFunctionVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageCircuitWiresVO = {
    records?: CircuitWiresVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageCircuitWiresVO
    searchCount?: PageCircuitWiresVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageLogVO = {
    records?: LogVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageLogVO
    searchCount?: PageLogVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageProjectVO = {
    records?: ProjectVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageProjectVO
    searchCount?: PageProjectVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageUserVO = {
    records?: UserVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageUserVO
    searchCount?: PageUserVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PageVehicleModelVO = {
    records?: VehicleModelVO[]
    total?: number
    size?: number
    current?: number
    orders?: OrderItem[]
    optimizeCountSql?: PageVehicleModelVO
    searchCount?: PageVehicleModelVO
    optimizeJoinOfCountSql?: boolean
    maxLimit?: number
    countId?: string
    pages?: number
  }

  type PinFunctionQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
  }

  type ProjectAddRequest = {
    /** 项目名称 */
    name?: string
    /** 描述 */
    description?: string
    /** 状态：active-启用，inactive-停用 */
    status?: string
  }

  type ProjectQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 项目名称 */
    name?: string
    /** 状态：active-启用，inactive-停用 */
    status?: string
  }

  type ProjectUpdateRequest = {
    /** 项目id */
    id?: number
    /** 项目名称 */
    name?: string
    /** 描述 */
    description?: string
    /** 状态：active-启用，inactive-停用 */
    status?: string
  }

  type ProjectVO = {
    /** 主键id */
    id?: number
    /** 项目名称 */
    name?: string
    /** 描述 */
    description?: string
    /** 创建者 */
    creator?: string
    /** 状态：active-启用，inactive-停用 */
    status?: string
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type ProvenanceVO = {
    /** 计划器标识（ai） */
    planner?: string
    /** 模型标识（不含密钥） */
    model?: string
    /** 语义摘要 SHA-256（复现用） */
    digestHash?: string
    /** 工程预算快照（可审计） */
    params?: Record<string, any>
    lastGateReport?: GateReportVO
  }

  type resetAllStandardParams = {
    /** 项目ID */
    projectId: number
  }

  type resetFuseStyleParams = {
    /** 项目ID */
    projectId: number
    /** 融合键 */
    fuseKey: string
  }

  type resetStandardParams = {
    /** 项目ID */
    projectId: number
    /** 符号键 */
    symbolKey: string
  }

  type RoleVO = {
    /** 角色代码(role_admin,role_user) */
    roleCode?: string
    /** 角色名称 */
    roleName?: string
  }

  type rollbackSplitParams = {
    /** 项目id */
    projectId: number
  }

  type SaTokenInfo = {
    tokenName?: string
    tokenValue?: string
    isLogin?: boolean
    loginId?: Record<string, any>
    loginType?: string
    tokenTimeout?: number
    sessionTimeout?: number
    tokenSessionTimeout?: number
    tokenActiveTimeout?: number
    loginDeviceType?: string
    tag?: string
  }

  type saveCircuitDockingPluginParams = {
    /** 电路图id */
    diagramId: number
  }

  type saveFuseColorParams = {
    /** 项目ID */
    projectId: number
    /** 保存标准符号融合颜色请求参数 */
    request: any
  }

  type saveShapeStyleParams = {
    /** 项目ID */
    projectId: number
    /** 保存标准符号样式请求参数 */
    request: any
  }

  type saveSymbolGeometryParams = {
    /** 项目ID */
    projectId: number
    /** 保存符号几何请求参数 */
    request: any
  }

  type ShapeStyle = {
    id?: number
    projectId?: number
    shapeKey?: string
    tokens?: string
    createTime?: string
    updateTime?: string
    isDelete?: number
  }

  type ShapeTokens = {
    /** 填充/背景色 #rrggbb */
    fill?: string
    /** 线条/边框色 #rrggbb */
    stroke?: string
    /** 描边宽度（0–10） */
    strokeWidth?: number
    /** 圆角（0–24） */
    rx?: number
    /** 文字颜色 #rrggbb */
    fontColor?: string
    /** 文字字号（6–24） */
    fontSize?: number
    /** 文字字重（300/400/500/600/700） */
    fontWeight?: number
    /** 文字字体（完整 CSS 字体栈，如 'Microsoft YaHei', 'PingFang SC', sans-serif） */
    fontFamily?: string
    /** 连线外径（pt，0.2–10）：单色线线宽，也是双色线外层线宽 */
    outerWidth?: number
    /** 连线内径（pt，0.2–10）：双色线芯线线宽，须小于外径 */
    innerWidth?: number
  }

  type SplitApplyRequest = {
    /** 源电路图ID */
    sourceDiagramId?: number
    /** 拆分批次标识，为空时后端生成 UUID */
    splitGroup?: string
    /** 分区列表，顺序 = 返回 id 顺序 */
    parts?: SplitPart[]
  }

  type SplitConflictVO = {
    /** 冲突元件 id */
    nodeId?: string
    /** 冲突元件展示名 */
    label?: string
    /** 命中明细 */
    hits?: Hit[]
    /** 裁决后归属分组 key */
    ownerKey?: string
    /** 裁决后归属分组名 */
    ownerName?: string
  }

  type SplitContainerConflictVO = {
    /** 盒子节点 id */
    containerId?: string
    /** 盒子展示名 */
    containerLabel?: string
    /** 盒内元件总数 */
    nodeCount?: number
    /** 盒内元件落到的分区 key */
    groupKeys?: string[]
    /** 对应分区名 */
    groupNames?: string[]
    /** 盒内元件展示名（≤5） */
    sampleLabels?: string[]
  }

  type SplitGroupVO = {
    /** 分组标识 */
    key?: string
    /** 默认名 */
    name?: string
    /** 分组依据 */
    basis?: string
    /** 成员元件 id */
    nodeIds?: string[]
    /** 成员导线 id */
    edgeIds?: string[]
    /** 元件数 */
    nodeCount?: number
    /** 导线数 */
    edgeCount?: number
    /** 跨区线数 */
    crossEdgeCount?: number
    /** 关键词直接命中的元件（≤3） */
    seedLabels?: string[]
    /** 沿途带出的元件（≤2） */
    throughLabels?: string[]
    /** 追到的边界（≤3） */
    stopAtLabels?: string[]
    /** 回路是否开放 */
    openEnded?: boolean
    /** 命中的关键词 */
    matchedKeywords?: string[]
    /** 示例元件编号（≤5） */
    sampleComponents?: string[]
    /** 示例线号（≤3） */
    sampleWires?: string[]
    /** 本组的供电轨标签清单（只读） */
    supplyLabels?: string[]
  }

  type SplitPart = {
    /** 分区名（不能为空；落库截断到 200） */
    name?: string
    /** 该分区的元件 id 列表 */
    nodeIds?: string[]
    /** 该分区的导线 id 列表 */
    edgeIds?: string[]
  }

  type splitPlanByAiParams = {
    /** 源电路图id */
    diagramId: number
  }

  type splitPlanParams = {
    /** 源电路图id */
    diagramId: number
  }

  type SplitPlanRequest = {
    /** KEYWORD=关键词+回路追踪；SEMANTIC=属性聚类 */
    strategy?: string
    /** 关键词规则，strategy=KEYWORD 时必填 */
    rules?: SplitRule[]
    /** 是否沿线追到电源/搭铁，默认 true */
    trace?: boolean
    /** 属性聚类策略：auto/harness/module/prefix/connected */
    semanticStrategy?: string
  }

  type SplitPlanVO = {
    /** 分区列表 */
    groups?: SplitGroupVO[]
    /** 跨规则冲突（SEMANTIC 恒空） */
    conflicts?: SplitConflictVO[]
    /** 被拆散到多个分区的保险丝盒 */
    containerConflicts?: SplitContainerConflictVO[]
    /** 一个元件都没匹配到的关键词（SEMANTIC 恒空） */
    unmatchedKeywords?: string[]
    /** 参与分组的元件总数（不计容器盒） */
    totalNodes?: number
    /** 未被任何分区接走的导线 id（拆分产物里会看不到它们） */
    droppedEdges?: string[]
    /** 未归属导线数量 */
    droppedEdgeCount?: number
    /** 是否降级（POWER_RAIL 无可用供电轨 / CONTAINER 无容器盒时置 true） */
    degraded?: boolean
    /** 降级原因（未降级为 null） */
    degradeReason?: string
    /** AI 空分区种子（确定性策略恒空） */
    unmatchedSeeds?: string[]
    provenance?: ProvenanceVO
  }

  type SplitRollbackRequest = {
    /** 拆分批次标识 */
    splitGroup?: string
  }

  type SplitRule = {
    /** 分区名，为空时后端给默认名 */
    name?: string
    /** 关键词列表 */
    keywords?: string[]
  }

  type SseEmitter = {
    timeout?: number
  }

  type StandardFuseColorSaveRequest = {
    /** 熔丝形状键：fuse_5a/fuse_7_5a/fuse_10a/fuse_15a/fuse_20a/fuse_25a/fuse_30a/fuse_40a/fuse_large */
    fuseKey: string
    /** 熔丝带颜色 #rrggbb */
    color: string
  }

  type StandardShapeStyleSaveRequest = {
    /** 形状类型键：circuit-component/circuit-power-box/circuit-component-incomplete/fuse_box/circuit-ground/circuit-terminal/circuit-twisted/circuit-power */
    shapeKey: string
    tokens: ShapeTokens
  }

  type StandardSymbolGenerateRequest = {
    /** 符号登记键，决定取色规范 */
    symbolKey: string
    /** 符号中文名 */
    symbolLabel: string
    /** 目标画框宽度，必须原样用作输出的 viewBox 宽度（支持小数） */
    viewBoxWidth: number
    /** 目标画框高度，必须原样用作输出的 viewBox 高度（支持小数） */
    viewBoxHeight: number
    /** 该符号当前生效的内置几何，仅用于比对结构、线宽与端点位置；其中形如 {{stroke}} 的文本是渲染层占位符，不要照抄、也不要据此取色 */
    referenceElements?: SymbolGeometryElement[]
  }

  type StandardSymbolGeometrySaveRequest = {
    /** 符号登记键：circuit-component/circuit-power-box/circuit-component-incomplete/circuit-ground/circuit-terminal/circuit-twisted/circuit-relay/fuse */
    symbolKey: string
    /** 几何：viewBox + 图元清单（也接受同构 JSON 串） */
    geometry: Record<string, any>
    /** 来源：svg-import / ai / manual，仅审计用 */
    source?: string
  }

  type StandardVO = {
    /** 项目ID */
    projectId?: number
    /** 保险丝颜色配置列表 */
    fuseColors?: FuseColor[]
    /** 形状样式配置列表 */
    shapeStyles?: ShapeStyle[]
    /** 符号几何配置列表 */
    symbols?: SymbolGeometry[]
  }

  type SymbolGeometry = {
    id?: number
    projectId?: number
    symbolKey?: string
    geometry?: string
    source?: string
    createTime?: string
    updateTime?: string
    isDelete?: number
  }

  type SymbolGeometryElement = {
    /** SVG 标签名 */
    tag?: string
    /** 标签属性表 */
    attrs?: Record<string, any>
    /** 文本内容（仅 text 标签） */
    text?: string
  }

  type updateCircuitDiagramParams = {
    /** 电路图id */
    id: number
  }

  type updateCircuitDockingPluginParams = {
    /** 电路图id */
    diagramId: number
  }

  type updateExcelCellsParams = {
    /** 文件元数据id */
    fileMetadataId: number
    /** sheetName */
    sheetName: string
  }

  type uploadApplianceListParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
    /** 上传的文件 */
    file: any
  }

  type uploadCircuitDockingPluginParams = {
    /** 电路图id */
    diagramId: number
  }

  type uploadCircuitPinFunctionParams = {
    /** 电路图id */
    diagramId: number
  }

  type uploadCircuitWiresParams = {
    diagramId: number
  }

  type uploadParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
    /** 上传的文件 */
    file: any
  }

  type UserAddRequest = {
    /** 用户名 */
    username?: string
    /** 密码 */
    password?: string
    /** 角色代码 */
    roleCode?: string
    /** 项目ID列表 */
    projectIds?: number[]
  }

  type UserLoginRequest = {
    /** 用户名 */
    username?: string
    /** 密码 */
    password?: string
  }

  type UserProjectVO = {
    /** 主键id */
    id?: number
    /** 项目名称 */
    projectName?: string
  }

  type UserQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 用户名称 */
    username?: string
    /** 角色代码 */
    roleCode?: string
  }

  type UserUpdateRequest = {
    /** 用户id */
    id?: number
    /** 用户名 */
    username?: string
    /** 密码 */
    password?: string
    /** 角色代码 */
    roleCode?: string
    /** 项目id列表 */
    projectIds?: number[]
  }

  type UserVO = {
    /** 主键id */
    id?: number
    /** 用户名 */
    username?: string
    /** 用户角色列表 */
    roleVOList?: RoleVO[]
    /** 创建时间 */
    createTime?: string
    /** 更新时间 */
    updateTime?: string
  }

  type validCircuitWiresParams = {
    /** 项目id */
    projectId: number
    /** 车型id */
    vehicleModelId: number
  }

  type VehicleModelAddRequest = {
    /** 所属项目ID */
    projectId?: number
    /** 品牌名称 */
    brandName?: string
    /** 车系名称 */
    seriesName?: string
    /** 车型名称 */
    modelName?: string
    /** 车型代码 */
    modelCode?: string
    /** 年款 */
    year?: number
  }

  type VehicleModelQueryRequest = {
    /** 页号 */
    pageNum?: number
    /** 页面大小 */
    pageSize?: number
    /** 排序字段 */
    sortField?: string
    /** 排序顺序 */
    sortOrder?: string
    /** 品牌名称 */
    brandName?: string
    /** 车系名称 */
    seriesName?: string
    /** 车型名称 */
    modelName?: string
    /** vin */
    vin?: string
  }

  type VehicleModelUpdateRequest = {
    /** 车型ID */
    id?: number
    /** 品牌名称 */
    brandName?: string
    /** 车系名称 */
    seriesName?: string
    /** 车型名称 */
    modelName?: string
    /** 车型代码 */
    modelCode?: string
    /** 年款 */
    year?: number
  }

  type VehicleModelVO = {
    /** 车型ID */
    id?: number
    /** vin */
    vin?: string
    /** 品牌名称 */
    brandName?: string
    /** 系列名称 */
    seriesName?: string
    /** 车型名称 */
    modelName?: string
    /** 年款 */
    year?: number
    /** 创建人 */
    creator?: string
    /** 创建时间 */
    createTime?: string
  }

  type ViolationVO = {
    /** 规则号（G1=1 … G6=6） */
    rule?: number
    /** 定位路径 */
    path?: string
    /** 中文说明 */
    msg?: string
    /** 期望值 */
    expected?: string
  }

  type WireImportIssueVO = {
    /** Excel 行号（1=表头，数据从 2 开始） */
    rowNo?: number
    /** 该行「序号」列的值，便于用户在 Excel 里定位 */
    number?: number
    /** 问题列：线号 / From / 孔位1(From) / To / 孔位2(To) */
    column?: string
    /** 线导入问题枚举 */
    code?:
      | 'WIRE_NO_DUPLICATED'
      | 'APPLIANCE_NOT_FOUND'
      | 'WIRE_COLOR_NOT_FOUND'
      | 'WIRE_CONNECTION_NOT_FOUND'
      | 'WIRE_PIN_COUNT_NOT_FOUND'
      | 'WIRE_PIN_COUNT_EXCEEDED'
      | 'WIRE_PIN_DEFINITION_NOT_FOUND'
    /** 可直接展示的中文描述 */
    message?: string
    /** 触发问题的原值 */
    value?: string
    /** 同一问题涉及的行号（重复/翻转类带同组全部行） */
    relatedRows?: number[]
  }
}
