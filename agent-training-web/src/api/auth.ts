import { getCookie } from '@/utils/request'

export interface AuthInfo {
  csrfToken: string | null
  cookie: string
  customToken: string | null
  customUser: any
  isLoggedIn: boolean
}

// 认证相关API
const authApi = {
  // 获取当前认证信息
  getAuthInfo: (): AuthInfo => {
    const customToken = localStorage.getItem('custom_auth_token')
    const customUser = JSON.parse(localStorage.getItem('custom_user') || 'null')
    
    // 2. 如果没有自定义用户，检查DIFY的CSRF Token（测试阶段使用）
    let csrfToken: string | null = null
    const csrfCookieNames = ['csrf_token', '__Host-csrf_token']
    for (const cookieName of csrfCookieNames) {
      csrfToken = getCookie(cookieName)
      if (csrfToken) break
    }
    
    // 3. 优先使用自定义用户，没有则使用DIFY用户
    const isLoggedIn = !!customToken || !!csrfToken
    
    return {
      csrfToken,
      cookie: document.cookie,
      customToken,
      customUser,
      isLoggedIn
    }
  },
  
  // 自定义用户登录（保存认证信息到localStorage）
  loginCustomUser: (token: string, user: any) => {
    console.log('[authApi] loginCustomUser 被调用', { token, user })
    localStorage.setItem('custom_auth_token', token)
    localStorage.setItem('custom_user', JSON.stringify(user))
  },
  
  // 登出（同时清除自定义用户和Dify用户的认证信息）
  logout: () => {
    console.log('[authApi] logout 被调用')
    // 1. 清除自定义用户的认证信息
    localStorage.removeItem('custom_auth_token')
    localStorage.removeItem('custom_user')
    
    // 2. 清除Dify相关的Cookie（测试阶段使用）
    const cookieNamesToClear = ['csrf_token', '__Host-csrf_token', 'dify_session']
    
    cookieNamesToClear.forEach(cookieName => {
      // 清除所有匹配的cookies，考虑不同的路径
      document.cookie = `${cookieName}=;expires=Thu, 01 Jan 1970 00:00:00 UTC;path=/;`
      document.cookie = `${cookieName}=;expires=Thu, 01 Jan 1970 00:00:00 UTC;path=/console;`
      document.cookie = `${cookieName}=;expires=Thu, 01 Jan 1970 00:00:00 UTC;path=/api;`
    })
  }
}

export default authApi
