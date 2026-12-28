import axios, { type AxiosRequestConfig } from 'axios'
import { message } from 'ant-design-vue'
import type { Result } from '@/types/user'

export const TOKEN_KEY = 'cg_ai_code_mother_token'

/** 业务错误（由统一响应 Result.code !== 0 转换而来） */
export class ApiError extends Error {
  code: number

  constructor(code: number, msg: string) {
    super(msg)
    this.name = 'ApiError'
    this.code = code
  }
}

const service = axios.create({
  baseURL: '/api',
  timeout: 15000,
})

// 请求拦截：注入 Bearer Token
service.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// 响应拦截：解包 Result；code !== 0 统一提示并 reject；40100 清登录态并跳登录页
service.interceptors.response.use(
  (response) => {
    const res = response.data as Result<unknown> | undefined
    if (res && typeof res === 'object' && typeof res.code === 'number') {
      if (res.code === 0) {
        return res.data as unknown as typeof response
      }
      const msg = res.message || '请求失败'
      if (res.code === 40100) {
        localStorage.removeItem(TOKEN_KEY)
        const path = window.location.pathname
        if (path !== '/login' && path !== '/register') {
          message.error(msg === '未登录' ? '登录已失效，请重新登录' : msg)
          window.location.href = '/login'
        }
      } else {
        message.error(msg)
      }
      return Promise.reject(new ApiError(res.code, msg))
    }
    return response.data
  },
  (error: unknown) => {
    const err = error as {
      code?: string
      message?: string
      response?: { status?: number; data?: { message?: string } }
    }
    let msg = '网络异常，请稍后重试'
    const dataMsg = err.response?.data?.message
    const status = err.response?.status
    if (dataMsg) {
      msg = dataMsg
    } else if (status === 401) {
      msg = '未登录'
    } else if (status === 403) {
      msg = '无权限'
    } else if (status === 404) {
      msg = '请求地址不存在'
    } else if (err.code === 'ECONNABORTED') {
      msg = '请求超时，请稍后重试'
    }
    message.error(msg)
    return Promise.reject(error)
  },
)

function get<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
  return service.get(url, config) as unknown as Promise<T>
}

function post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  return service.post(url, data, config) as unknown as Promise<T>
}

function del<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
  return service.delete(url, config) as unknown as Promise<T>
}

export const http = { get, post, delete: del }

/**
 * 带登录态的二进制下载（fetch 实现，绕过 Result 解包拦截器）。
 * 成功返回 Blob + 解析自 Content-Disposition 的文件名；失败（JSON Result）统一提示并抛出 ApiError。
 */
export async function downloadBlob(
  url: string,
  fallbackName: string,
): Promise<{ blob: Blob; filename: string }> {
  const token = localStorage.getItem(TOKEN_KEY)
  let response: Response
  try {
    response = await fetch(`/api${url}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    })
  } catch {
    message.error('网络异常，请稍后重试')
    throw new ApiError(50000, '网络异常，请稍后重试')
  }
  const contentType = response.headers.get('Content-Type') || ''
  if (!response.ok || contentType.includes('application/json')) {
    let code = response.status || 50000
    let msg = '下载失败，请稍后重试'
    try {
      const data = (await response.json()) as { code?: number; message?: string }
      if (typeof data.code === 'number') code = data.code
      if (data.message) msg = data.message
    } catch {
      // 非 JSON 错误响应，保留默认文案
    }
    if (code === 40100) {
      localStorage.removeItem(TOKEN_KEY)
      message.error('登录已失效，请重新登录')
      window.location.href = '/login'
    } else {
      message.error(msg)
    }
    throw new ApiError(code, msg)
  }
  const blob = await response.blob()
  const filename = parseDispositionFilename(response.headers.get('Content-Disposition')) || fallbackName
  return { blob, filename }
}

/** 触发浏览器保存 Blob 为文件 */
export function saveBlob(blob: Blob, filename: string) {
  const objectUrl = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = objectUrl
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1500)
}

function parseDispositionFilename(disposition: string | null): string {
  if (!disposition) return ''
  const encoded = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (encoded?.[1]) {
    try {
      return decodeURIComponent(encoded[1])
    } catch {
      return encoded[1]
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(disposition)
  return plain?.[1] || ''
}
