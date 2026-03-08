import request from '@/utils/request'

export interface UserDTO {
  id: string
  username: string
  email?: string
  avatar?: string
  role?: string
  createdAt?: string
  updatedAt?: string
}

export interface UserListResponse {
  list: UserDTO[]
  total: number
}

/** 登录：POST /users/login，返回 UserDTO */
export async function login(data: { username: string; password: string }) {
  return request.post<any, UserDTO>('/users/login', data)
}

/** 注册：POST /users/register，返回 UserDTO */
export async function register(data: { username: string; password: string; email?: string }) {
  return request.post<any, UserDTO>('/users/register', data)
}

const userApi = {
  login,
  register,
  /** 教师端：分页查询用户列表，支持按角色、关键词筛选 */
  listUsers: (params: { role?: string; keyword?: string; page?: number; size?: number }) => {
    return request.get<any, UserListResponse>('/users', { params })
  },

  /** 教师端：更新用户信息（如角色） */
  updateUser: (id: string, dto: Partial<UserDTO>) => {
    return request.patch<any, UserDTO>(`/users/${id}`, dto)
  }
}

export default userApi
