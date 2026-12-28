export type GenerateMode = 'single' | 'multi'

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

/** SSE 事件：阶段状态 */
export interface SseStatus {
  stage: 'GENERATING' | 'VALIDATING' | 'SAVING' | 'RETRY'
  message: string
}

/** SSE 事件：逐字代码增量 */
export interface SseCode {
  path: string
  text: string
}

/** SSE 事件：生成结果 */
export interface SseResult {
  appId: number
  mode: GenerateMode
  summary: string
}

/** SSE 事件：错误 */
export interface SseError {
  code: number
  message: string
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

/** 对话消息（对应后端 ChatMessageVO） */
export interface ChatMessage {
  id: number
  appId: number
  role: 'user' | 'assistant'
  content: string
  createTime?: string | null
}
