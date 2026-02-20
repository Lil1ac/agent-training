import request from '../utils/request'
import type { User, LoginRequest, RegisterRequest } from './types'

export const login = (data: LoginRequest) => {
  console.log('[userApi] login 被调用', data)
  return request.post<any, User>('/users/login', data)
}

export const register = (data: RegisterRequest) => {
  console.log('[userApi] register 被调用', data)
  return request.post<any, User>('/users/register', data)
}

export const getUserInfo = (id: string) => {
  console.log(`[userApi] getUserInfo 被调用 id=${id}`)
  return request.get<any, User>(`/users/${id}`)
}
