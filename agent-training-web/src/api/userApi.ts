import request from '@/utils/request'

export interface UserDTO {
  id: string
  username: string
  password?: string
  email?: string
  avatar?: string
  role?: string
  createdAt?: string
  updatedAt?: string
  externalId?: string
  externalType?: string
}

export interface SsoLoginResponse {
  token: string
  /** Refresh Token，7天有效期 */
  refreshToken?: string
  userId: string
  username: string
  role: string
  externalId?: string
  externalType?: string
  /** 动态添加的别名，与 UserDTO.id 统一 */
  id?: string
}

export interface UserListResponse {
  items: UserDTO[]
  total: number
  page: number
  pageSize: number
}

/** 水杉SSO登录（默认） */
export async function login(data: { username: string; password: string }) {
  return request.post<any, SsoLoginResponse>('/sso/pwd-login', data)
}

/** 本地账号登录（仅调试用） */
export async function loginLocal(data: { username: string; password: string }) {
  return request.post<any, SsoLoginResponse>('/users/login', data)
}

/** 注册：POST /users/register，返回 UserDTO */
export async function register(data: { username: string; password: string; email?: string }) {
  return request.post<any, UserDTO>('/users/register', data)
}

const userApi = {
  login,
  loginLocal,
  register,
  /** 管理端：分页查询用户列表，支持按角色、关键词筛选 */
  listUsers: (params: { role?: string; keyword?: string; page?: number; size?: number }) => {
    return request.get<any, UserListResponse>('/admin/users', { params })
  },

  /** 教师端/普通业务：分页查询可见用户列表，不需要管理员权限 */
  listVisibleUsers: (params: { role?: string; keyword?: string; page?: number; size?: number }) => {
    return request.get<any, UserListResponse>('/users', { params })
  },

  /** 管理端：创建用户 */
  createUser: (dto: Partial<UserDTO>) => {
    return request.post<any, UserDTO>('/admin/users', dto)
  },

  /** 管理端：更新用户信息 */
  updateUser: (id: string, dto: Partial<UserDTO>) => {
    return request.patch<any, UserDTO>(`/admin/users/${id}`, dto)
  },

  /** 管理端：删除用户 */
  deleteUser: (id: string) => {
    return request.delete<void>(`/admin/users/${id}`)
  },

  batchDeleteUsers: (ids: string[]) => {
    return request.post<any, void>('/admin/users/batch-delete', ids)
  }
}

export default userApi
