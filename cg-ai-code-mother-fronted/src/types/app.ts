export type GenerateMode = 'single' | 'multi' | 'vue'

/** 工程项目构建状态（对应后端 BuildStatusEnum） */
export type BuildStatus = 'NOT_BUILT' | 'BUILDING' | 'SUCCESS' | 'FAILED'

/** 工具调用轨迹条目（对应后端 ToolCallVO；status 流式时可能为 running） */
export interface ToolCallRecord {
  tool: string
  path?: string | null
  status: 'success' | 'failed' | 'running' | string
  summary?: string | null
  /** 文件改动类型：create 新增 / modify 修改 / delete 删除；只读工具为空（历史数据可能缺失） */
  action?: string | null
}

export interface AppInfo {
  id: number
  appName: string
  generateMode: GenerateMode
  createTime?: string | null
  updateTime?: string | null
}

export interface AppFile {
  path: string
  content: string
}

export interface AppDetail extends AppInfo {
  files: AppFile[]
}

/** SSE 事件：阶段状态（工程项目新增 BUILDING 等阶段，故放宽为 string） */
export interface SseStatus {
  stage: string
  message: string
}

/** SSE 事件：逐字代码增量 */
export interface SseCode {
  path: string
  text: string
}

/** SSE 事件：模型自然语言增量（工程项目：开头计划 / 结尾提示） */
export interface SseText {
  text: string
}

/** SSE 事件：工具调用（工程项目：start / end 基本信息） */
export interface SseTool {
  phase: 'start' | 'end' | string
  tool: string
  path?: string | null
  status?: 'success' | 'failed' | string | null
  summary?: string | null
  action?: string | null
  /** 写入/修改成功后的完整文件内容（仅用于生成中实时展示代码，不落库） */
  content?: string | null
}

/** SSE 事件：生成结果 */
export interface SseResult {
  appId: number
  mode?: GenerateMode
  summary: string
  /** 最终 assistant 正文（工程项目：最后一次工具调用后的收尾总结；中间过程仅在流式阶段展示） */
  content?: string
  /** 本轮用户消息 id（仅平台化对话生成返回） */
  userMessageId?: number
  /** 本轮 assistant 消息 id（仅平台化对话生成返回） */
  assistantMessageId?: number
  /** 代码生成类型（工程项目返回 vue） */
  codeGenType?: GenerateMode
  /** 本轮生成的工程文件数（工程项目） */
  fileCount?: number
  /** 生成完成并触发自动构建后的构建状态（工程项目） */
  buildStatus?: BuildStatus
}

/** SSE 事件：错误 */
export interface SseError {
  code: number
  message: string
  /** 已受理落库的失败才带消息 id；前置校验失败 / 网络异常为 null / 缺省 */
  userMessageId?: number | null
  assistantMessageId?: number | null
}

/* ========== 本期平台化应用（/app/manage + /app/chat） ========== */

/** 部署状态（对应后端 DeployStatusEnum） */
export type DeployStatus = 'NOT_DEPLOYED' | 'DEPLOYING' | 'DEPLOYED' | 'FAILED'

/** 部署状态与访问链接（对应后端 DeployVO） */
export interface DeployVO {
  deployStatus: DeployStatus
  /** 仅 DEPLOYED 时有值：deploy.public-base-url + / + deployKey + / */
  deployUrl?: string | null
  deployedTime?: string | null
}

/** 平台化应用信息（对应后端 AppInfoVO） */
export interface PlatformApp {
  id: number
  appName: string
  cover?: string | null
  initPrompt?: string | null
  codeGenType: GenerateMode
  /** 是否已生成过代码：0-否 / 1-是（未生成不能部署） */
  generated?: number | null
  deployKey?: string | null
  deployedTime?: string | null
  deployStatus?: DeployStatus | null
  deployUrl?: string | null
  /** 构建状态（仅工程项目使用，其他类型后端返回 NOT_BUILT） */
  buildStatus?: BuildStatus | null
  /** 最近一次构建结束时间 */
  buildTime?: string | null
  /** 构建失败原因摘要 */
  buildError?: string | null
  priority?: number
  userId?: number
  /** 创建者昵称（列表/详情由后端回填，可为空） */
  userName?: string | null
  /** 创建者头像 URL（列表/详情由后端回填，可为空） */
  userAvatar?: string | null
  editTime?: string | null
  createTime?: string | null
  updateTime?: string | null
  isDelete?: number
}

/** 创建应用请求 */
export interface CreateAppPayload {
  initPrompt: string
  appName?: string
  /** 生成形态：用户端不传，由服务端按 initPrompt 自动判定；仅调试/兼容时显式指定 */
  codeGenType?: GenerateMode
}

/** 用户修改自己的应用：仅应用名称 */
export interface AppUpdatePayload {
  appName: string
}

/** 管理员修改应用：字段为 null 表示不修改 */
export interface AppAdminUpdatePayload {
  appName?: string
  cover?: string
  priority?: number
}

/** 管理员精确查询条件（不支持时间字段） */
export interface AppAdminQueryParams {
  id?: number
  appName?: string
  cover?: string
  initPrompt?: string
  codeGenType?: GenerateMode
  deployKey?: string
  deployStatus?: DeployStatus
  priority?: number
  userId?: number
  isDelete?: number
  pageNum?: number
  pageSize?: number
}

/** 我的作品统计（对应后端 MyAppStatsVO） */
export interface MyAppStats {
  total: number
  deployed: number
  notDeployed: number
}

/** 可视化修改：选中的页面元素摘要（对应后端 VisualSelectionVO） */
export interface VisualSelection {
  tag: string
  text?: string
  id?: string
  classes?: string[]
  attrs?: Record<string, string>
  path?: string
  route?: string
  pageTitle?: string
}

/** 对话消息状态：user 固定 SUCCESS；assistant：GENERATING / SUCCESS / FAILED */
export type ChatMessageStatus = 'GENERATING' | 'SUCCESS' | 'FAILED'

/** 对话消息（对应后端 ChatMessageVO） */
export interface ChatMessage {
  id: number
  appId: number
  role: 'user' | 'assistant'
  content: string
  status?: ChatMessageStatus
  /** 工具调用轨迹（仅工程项目 assistant 消息有值） */
  toolCalls?: ToolCallRecord[] | null
  /** 选中元素摘要（仅 user 消息可能非空） */
  visualSelection?: VisualSelection | null
  createTime?: string | null
}

/** 对话历史游标分页响应（list 时间正序） */
export interface ChatHistoryPage {
  list: ChatMessage[]
  hasMore: boolean
  nextCursor: number | null
}

/** 管理端对话消息（对应后端 AdminChatMessageVO） */
export interface AdminChatMessage {
  id: number
  appId: number
  appName?: string | null
  ownerUserId?: number | null
  ownerAccount?: string | null
  ownerName?: string | null
  role: 'user' | 'assistant'
  content: string
  status?: ChatMessageStatus
  toolCalls?: ToolCallRecord[] | null
  /** 选中元素摘要（仅 user 消息可能非空；管理端只读展示） */
  visualSelection?: VisualSelection | null
  createTime?: string | null
}

/** 管理端对话消息查询参数 */
export interface AdminChatQueryParams {
  pageNum?: number
  pageSize?: number
  appId?: number
  appName?: string
}

/* ========== 工程项目构建与预览（/app/build） ========== */

/** 构建状态（对应后端 BuildVO） */
export interface BuildVO {
  buildStatus: BuildStatus
  buildTime?: string | null
  buildError?: string | null
}

/** 构建日志增量（对应后端 BuildLogVO） */
export interface BuildLogVO {
  content: string
  nextOffset: number
  finished: boolean
}

/** 工程构建产物预览地址（对应后端 ProjectPreviewVO） */
export interface ProjectPreviewVO {
  previewUrl: string
  expiresAt?: number | null
}
