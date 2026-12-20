import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getCurrentUserApi, loginApi, logoutApi, registerApi } from '@/api/user'
import type { LoginPayload, RegisterPayload } from '@/api/user'
import { ApiError, TOKEN_KEY } from '@/api/request'
import type { UserInfo } from '@/types/user'

export const useUserStore = defineStore('user', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) ?? '')
  const user = ref<UserInfo | null>(null)

  const isLogin = computed(() => Boolean(token.value))
  const isAdmin = computed(() => user.value?.userRole === 'admin')

  function setToken(newToken: string) {
    token.value = newToken
    localStorage.setItem(TOKEN_KEY, newToken)
  }

  function setUser(newUser: UserInfo | null) {
    user.value = newUser
  }

  function clearAuth() {
    token.value = ''
    user.value = null
    localStorage.removeItem(TOKEN_KEY)
  }

  async function login(payload: LoginPayload) {
    const res = await loginApi(payload)
    setToken(res.token)
    user.value = res.user
    return res.user
  }

  async function register(payload: RegisterPayload) {
    return registerApi(payload)
  }

  /** 刷新页面后凭本地 Token 拉取当前用户（角色以服务端数据库为准） */
  async function fetchCurrent() {
    if (!token.value) {
      user.value = null
      return null
    }
    try {
      const current = await getCurrentUserApi()
      user.value = current
      return current
    } catch (error) {
      if (error instanceof ApiError && error.code === 40100) {
        clearAuth()
      }
      throw error
    }
  }

  async function logout() {
    try {
      if (token.value) {
        await logoutApi()
      }
    } catch {
      // 注销接口为占位，即使失败也清理本地登录态
    }
    clearAuth()
  }

  return {
    token,
    user,
    isLogin,
    isAdmin,
    setToken,
    setUser,
    clearAuth,
    login,
    register,
    fetchCurrent,
    logout,
  }
})
