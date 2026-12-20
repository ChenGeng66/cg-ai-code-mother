import { http } from './request'
import type { LoginResult, PageResult, UserInfo } from '@/types/user'

export interface RegisterPayload {
  userAccount: string
  userPassword: string
  checkPassword: string
}

export interface LoginPayload {
  userAccount: string
  userPassword: string
}

export interface UpdateProfilePayload {
  userName?: string
  userProfile?: string
  userAvatar?: string
}

export interface UserListParams {
  keyword?: string
  userRole?: string
  pageNum?: number
  pageSize?: number
}

export function registerApi(data: RegisterPayload) {
  return http.post<UserInfo>('/user/register', data)
}

export function loginApi(data: LoginPayload) {
  return http.post<LoginResult>('/user/login', data)
}

export function getCurrentUserApi() {
  return http.get<UserInfo>('/user/current')
}

export function logoutApi() {
  return http.post<boolean>('/user/logout')
}

export function updateUserApi(data: UpdateProfilePayload) {
  return http.post<UserInfo>('/user/update', data)
}

export function uploadAvatarApi(file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return http.post<string>('/user/avatar', formData)
}

export function listUsersApi(params: UserListParams) {
  return http.get<PageResult<UserInfo>>('/admin/user/list', { params })
}

export function deleteUserApi(id: number) {
  return http.delete<boolean>(`/admin/user/${id}`)
}
