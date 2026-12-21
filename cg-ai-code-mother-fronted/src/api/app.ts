import { http } from '@/api/request'
import { TOKEN_KEY } from '@/api/request'
import type { PageResult } from '@/types/user'
import type {
  AppDetail,
  AppFile,
  AppInfo,
  GenerateMode,
  SseCode,
  SseError,
  SseResult,
  SseStatus,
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
  onResult?: (result: SseResult) => void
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

  const processFrame = (frame: string) => {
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
      else if (event === 'result') handlers.onResult?.(payload as SseResult)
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
        if (frame.trim()) processFrame(frame)
      }
    }
    if (buffer.trim()) processFrame(buffer)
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
