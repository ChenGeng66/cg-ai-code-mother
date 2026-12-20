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
