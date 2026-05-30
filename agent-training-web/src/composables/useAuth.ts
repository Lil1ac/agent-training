/**
 * 全局认证状态组合逻辑：封装登录、登出、当前用户信息读取。
 * 仅放跨布局/跨页面复用的认证能力，不承载具体页面跳转或业务权限判断。
 */
import { reactive, toRefs } from 'vue'
import { login as loginApi, loginLocal as loginLocalApi } from '../api/userApi'
import type { UserDTO, SsoLoginResponse } from '../api/userApi'
import { ElMessage } from 'element-plus'
import router from '../router'

const STORAGE_KEY_TOKEN = 'custom_auth_token'
const STORAGE_KEY_REFRESH_TOKEN = 'custom_refresh_token'
const STORAGE_KEY_USER = 'custom_user'

const state = reactive({
  token: localStorage.getItem(STORAGE_KEY_TOKEN) || '',
  refreshToken: localStorage.getItem(STORAGE_KEY_REFRESH_TOKEN) || '',
  user: (() => {
    try {
      const userStr = localStorage.getItem(STORAGE_KEY_USER)
      if (!userStr) return null
      const parsed = JSON.parse(userStr)
      // 规范化：确保有 id 字段（SSO 响应用 userId，本地响应用 id）
      if (parsed && !parsed.id && parsed.userId) {
        parsed.id = parsed.userId
      }
      return parsed
    } catch {
      return null
    }
  })() as (UserDTO | SsoLoginResponse) | null
})

export type LoginMethod = 'sso' | 'local'

export default function useAuth() {
  const login = async (form: { username: string; password: string }, method: LoginMethod = 'sso') => {
    try {
      let result: UserDTO | SsoLoginResponse

      result = method === 'local' ? await loginLocalApi(form) : await loginApi(form)
      const loginResult = result as SsoLoginResponse
      const userWithId = { ...loginResult, id: loginResult.userId || (loginResult as any).id }
      state.user = userWithId
      state.token = loginResult.token
      state.refreshToken = loginResult.refreshToken || ''
      localStorage.setItem(STORAGE_KEY_TOKEN, loginResult.token)
      if (loginResult.refreshToken) {
        localStorage.setItem(STORAGE_KEY_REFRESH_TOKEN, loginResult.refreshToken)
      } else {
        localStorage.removeItem(STORAGE_KEY_REFRESH_TOKEN)
      }
      localStorage.setItem('custom_user', JSON.stringify(userWithId))

      ElMessage.success('登录成功')
      router.push('/learning/dashboard')

    } catch (error: any) {
      const msg = error?.response?.data?.error?.message || error?.message || '登录失败，请检查用户名和密码'
      ElMessage.error(msg)
    }
  }

  const logout = () => {
    state.token = ''
    state.refreshToken = ''
    state.user = null
    localStorage.removeItem(STORAGE_KEY_TOKEN)
    localStorage.removeItem(STORAGE_KEY_REFRESH_TOKEN)
    localStorage.removeItem('custom_user')
    ElMessage.success('已退出登录')
    router.push('/login')
  }

  return {
    ...toRefs(state),
    login,
    logout
  }
}
