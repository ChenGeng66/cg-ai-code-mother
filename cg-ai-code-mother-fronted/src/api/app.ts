import { http, downloadBlob, saveBlob } from '@/api/request'
import { TOKEN_KEY } from '@/api/request'
import type { PageResult } from '@/types/user'
import type {
  AdminChatMessage,
  AdminChatQueryParams,
  AppAdminQueryParams,
  AppAdminUpdatePayload,
  AppDetail,
  AppFile,
  AppInfo,
  AppUpdatePayload,
  BuildLogVO,
  BuildVO,
  ChatHistoryPage,
  CreateAppPayload,
  DeployVO,
  GenerateMode,
  MyAppStats,
  PlatformApp,
  ProjectPreviewVO,
  SseCode,
  SseError,
  SseResult,
  SseStatus,
  SseText,
  SseTool,
  VisualSelection,
} from '@/types/app'

/** 普通 CRUD 接口 */
export function listAppsApi(pageNum = 1, pageSize = 10) {
  return http.get<PageResult<AppInfo>>('/app/list', { params: { pageNum, pageSize } })
}

export function getAppApi(appId: number) {
  return http.get<AppDetail>(`/app/${appId}`)
}

export function getSourceApi(appId: number) {
  return http.get<AppFile[]>(`/app/${appId}/source`)
}

export function getPreviewApi(appId: number) {
  return http.get<{ html: string }>(`/app/${appId}/preview`)
}

export function renameAppApi(appId: number, appName: string) {
  return http.post<boolean>(`/app/${appId}/rename`, { appName })
}

export function deleteAppApi(appId: number) {
  return http.post<boolean>(`/app/${appId}/delete`)
}

/** SSE 事件回调集合 */
export interface GenerateHandlers {
  onStatus?: (status: SseStatus) => void
  onCode?: (code: SseCode) => void
  /** 模型自然语言增量（工程项目） */
  onText?: (text: SseText) => void
  /** 工具调用事件（工程项目） */
  onTool?: (tool: SseTool) => void
  onResult?: (result: SseResult) => void | Promise<void>
  onError?: (error: SseError) => void
  onDone?: () => void
}

/**
 * 流式生成请求（POST + fetch + ReadableStream 解析 SSE）。
 * EventSource 只支持 GET，故手写解析 SSE 帧。
 */
async function streamGenerate(url: string, body: unknown, handlers: GenerateHandlers) {
  const token = localStorage.getItem(TOKEN_KEY)
  const response = await fetch(`/api${url}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
  })

  if (!response.ok || !response.body) {
    handlers.onError?.({ code: response.status, message: `请求失败（HTTP ${response.status}）` })
    handlers.onDone?.()
    return
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  const processFrame = async (frame: string) => {
    const lines = frame.split('\n')
    let event = 'message'
    let data = ''
    for (const line of lines) {
      if (line.startsWith('event:')) {
        event = line.slice(6).trim()
      } else if (line.startsWith('data:')) {
        data += line.slice(5).trim()
      }
    }
    if (!data) return
    try {
      const payload = JSON.parse(data)
      if (event === 'status') handlers.onStatus?.(payload as SseStatus)
      else if (event === 'code') handlers.onCode?.(payload as SseCode)
      else if (event === 'text') handlers.onText?.(payload as SseText)
      else if (event === 'tool') handlers.onTool?.(payload as SseTool)
      else if (event === 'result') await handlers.onResult?.(payload as SseResult)
      else if (event === 'error') handlers.onError?.(payload as SseError)
    } catch {
      // 忽略无法解析的帧
    }
  }

  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      // SSE 帧以空行分隔（兼容 \n\n 与 \r\n\r\n）
      buffer = buffer.replace(/\r\n/g, '\n')
      let idx: number
      while ((idx = buffer.indexOf('\n\n')) !== -1) {
        const frame = buffer.slice(0, idx)
        buffer = buffer.slice(idx + 2)
        if (frame.trim()) await processFrame(frame)
      }
    }
    if (buffer.trim()) await processFrame(buffer)
  } catch (e) {
    handlers.onError?.({ code: -1, message: e instanceof Error ? e.message : '流式读取失败' })
  } finally {
    handlers.onDone?.()
  }
}

/** 创建应用（流式）：mode 决定使用的系统提示词（single 单文件 / multi 三文件） */
export function generateAppApi(requirement: string, mode: GenerateMode, handlers: GenerateHandlers) {
  return streamGenerate('/app/generate', { requirement, mode }, handlers)
}

/** 修改应用（流式） */
export function modifyAppApi(appId: number, requirement: string, handlers: GenerateHandlers) {
  return streamGenerate(`/app/${appId}/modify`, { requirement, confirmOverwrite: true }, handlers)
}

/* ========== 本期平台化应用（/app/manage + /app/chat） ========== */

/** 创建平台化应用（输入 initPrompt 即入库，返回 appId 后跳对话页） */
export function createPlatformAppApi(payload: CreateAppPayload) {
  return http.post<PlatformApp>('/app/manage/create', payload)
}

/** 我的应用列表（平台化；deployed=true 仅已上线 / false 仅未上线 / 不传全部） */
export function listMineApi(
  appName: string | undefined,
  pageNum = 1,
  pageSize = 10,
  deployed?: boolean,
) {
  return http.get<PageResult<PlatformApp>>('/app/manage/list', {
    params: { appName, pageNum, pageSize, deployed },
  })
}

/** 我的作品统计（总数 / 已上线 / 未上线） */
export function getMyAppStatsApi() {
  return http.get<MyAppStats>('/app/manage/stats')
}

/** 精选应用列表 */
export function listFeaturedApi(appName: string | undefined, pageNum = 1, pageSize = 10) {
  return http.get<PageResult<PlatformApp>>('/app/manage/featured', {
    params: { appName, pageNum, pageSize },
  })
}

/** 平台化应用详情 */
export function getPlatformAppApi(appId: number) {
  return http.get<PlatformApp>(`/app/manage/detail/${appId}`)
}

/** 修改自己的应用（目前仅支持修改应用名称） */
export function updatePlatformAppApi(appId: number, payload: AppUpdatePayload) {
  return http.post<boolean>(`/app/manage/update/${appId}`, payload)
}

/** 上传应用封面（所有者或管理员；jpg/jpeg/png/webp/gif，≤2MB），返回封面 URL */
export function uploadAppCoverApi(appId: number, file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return http.post<string>(`/app/manage/${appId}/cover`, formData)
}

/** 移除应用封面，恢复统一的小站插画封面（所有者或管理员） */
export function removeAppCoverApi(appId: number) {
  return http.post<boolean>(`/app/manage/${appId}/cover/remove`)
}

/** 删除自己的应用 */
export function deletePlatformAppApi(appId: number) {
  return http.post<boolean>(`/app/manage/delete/${appId}`)
}

/** 平台化应用预览（内联 HTML）；visualEdit=true 时后端注入选择脚本（仅工作台使用） */
export function getPlatformPreviewApi(appId: number, visualEdit = false) {
  return http.get<{ html: string }>(`/app/manage/${appId}/preview`, {
    params: visualEdit ? { visualEdit: 1 } : undefined,
  })
}

/** 平台化应用源码 */
export function getPlatformSourceApi(appId: number) {
  return http.get<AppFile[]>(`/app/manage/${appId}/source`)
}

/** 下载应用源码（ZIP）：仅创建者可用，后端打包原始工程目录并过滤 node_modules/dist/build/隐藏文件 */
export async function downloadPlatformAppApi(appId: number, fallbackName: string) {
  const { blob, filename } = await downloadBlob(`/app/manage/${appId}/download`, fallbackName)
  saveBlob(blob, filename)
}

/** 对话历史（游标分页，时间正序）：不传 lastId = 最新一页，否则加载更早一页 */
export function getMessagesApi(appId: number, lastId?: number, size = 10) {
  return http.get<ChatHistoryPage>(`/app/chat/${appId}/messages`, {
    params: { lastId, size },
  })
}

/**
 * 统一对话生成（SSE 流式，首次/继续合一）。
 * 前端只传 appId + message，不判断首次/继续；可视化修改时附带选中元素摘要。
 */
export function chatToGenCodeApi(
  appId: number,
  message: string,
  handlers: GenerateHandlers,
  visualSelection?: VisualSelection | null,
) {
  const body: Record<string, unknown> = { appId, message }
  if (visualSelection) body.visualSelection = visualSelection
  return streamGenerate('/app/chat/gen-code', body, handlers)
}

/* ========== 应用部署（/app/deploy） ========== */

/** 部署 / 重新部署（异步，返回 DEPLOYING，需轮询 getDeployStatusApi 直到完成） */
export function deployAppApi(appId: number) {
  return http.post<DeployVO>(`/app/deploy/${appId}/deploy`)
}

/** 取消部署（下线）：链接失效、状态回未部署 */
export function offlineAppApi(appId: number) {
  return http.post<DeployVO>(`/app/deploy/${appId}/offline`)
}

/** 查询部署状态 + 访问链接 */
export function getDeployStatusApi(appId: number) {
  return http.get<DeployVO>(`/app/deploy/${appId}/status`)
}

/* ========== 工程项目构建与预览（/app/build，仅所有者） ========== */

/** 查询构建状态 */
export function getBuildStatusApi(appId: number) {
  return http.get<BuildVO>(`/app/build/${appId}/status`)
}

/** 手动触发重新构建（异步，返回 BUILDING，需轮询状态与日志） */
export function triggerBuildApi(appId: number) {
  return http.post<BuildVO>(`/app/build/${appId}/build`)
}

/** 增量读取构建日志（按字符偏移，单次最多 64K 字符） */
export function getBuildLogApi(appId: number, offset = 0) {
  return http.get<BuildLogVO>(`/app/build/${appId}/log`, { params: { offset } })
}

/** 获取构建产物预览地址（短时签名 URL，仅 BUILD 成功后可取） */
export function getProjectPreviewApi(appId: number) {
  return http.get<ProjectPreviewVO>(`/app/build/${appId}/preview`)
}

/* ========== 管理员应用管理（/admin/app） ========== */

/** 管理员分页查询：除时间外任意字段精确匹配 */
export function listAdminAppsApi(params: AppAdminQueryParams) {
  return http.get<PageResult<PlatformApp>>('/admin/app/list', { params })
}

/** 管理员查看任意应用详情 */
export function getAdminAppApi(appId: number) {
  return http.get<PlatformApp>(`/admin/app/detail/${appId}`)
}

/** 管理员修改任意应用名称 / 封面 / 优先级 */
export function updateAdminAppApi(appId: number, payload: AppAdminUpdatePayload) {
  return http.post<boolean>(`/admin/app/update/${appId}`, payload)
}

/** 管理员删除任意应用 */
export function deleteAdminAppApi(appId: number) {
  return http.post<boolean>(`/admin/app/delete/${appId}`)
}

/** 管理员设置精选：优先级 99，由后端校验必须先部署 */
export function featureAdminAppApi(appId: number) {
  return updateAdminAppApi(appId, { priority: 99 })
}

/** 管理员强制下线任意应用（后端约定：管理员只强制下线，不代为部署） */
export function offlineAdminAppApi(appId: number) {
  return http.post<boolean>(`/admin/app/${appId}/offline`)
}

/* ========== 管理员对话监管（/admin/chat，只读） ========== */

/** 管理员全局消息列表（时间降序分页，支持按应用 id 精确 / 应用名称模糊筛选） */
export function listAdminChatMessagesApi(params: AdminChatQueryParams) {
  return http.get<PageResult<AdminChatMessage>>('/admin/chat/messages', { params })
}

/** 管理员查看指定应用对话历史（只读游标分页，时间正序） */
export function getAdminAppMessagesApi(appId: number, lastId?: number, size = 10) {
  return http.get<ChatHistoryPage>(`/admin/chat/${appId}/messages`, {
    params: { lastId, size },
  })
}
