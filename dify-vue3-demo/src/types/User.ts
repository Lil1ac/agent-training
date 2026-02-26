export interface User {
  id: string
  username: string
  email?: string
  avatar?: string
  role?: string
  createdAt?: string
  updatedAt?: string
}

export interface LoginRequest {
  username: string
  password?: string
  email?: string
}

export interface RegisterRequest {
  username: string
  password?: string
  email?: string
  avatar?: string
}
