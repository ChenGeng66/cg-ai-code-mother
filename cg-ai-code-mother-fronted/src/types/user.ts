export interface Result<T> {
  code: number
  data: T
  message: string
}

export type UserRole = 'user' | 'admin'

export interface UserInfo {
  id: number
  userAccount: string
  userName: string | null
  userAvatar: string | null
  userProfile: string | null
  userRole: UserRole
  createTime?: string | null
  updateTime?: string | null
}

export interface LoginResult {
  token: string
  user: UserInfo
}

export interface PageResult<T> {
  total: number
  records: T[]
}
