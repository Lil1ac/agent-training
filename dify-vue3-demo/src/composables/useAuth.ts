import { reactive, toRefs } from 'vue'
import { login as loginApi, register as registerApi } from '../api/userApi'
import type { User, LoginRequest, RegisterRequest } from '../api/types'
import { ElMessage } from 'element-plus'
import router from '../router'

const STORAGE_KEY_USER = 'custom_user'
const STORAGE_KEY_TOKEN = 'custom_auth_token'

const state = reactive({
  user: JSON.parse(localStorage.getItem(STORAGE_KEY_USER) || 'null') as User | null,
  token: localStorage.getItem(STORAGE_KEY_TOKEN) || ''
})

export default function useAuth() {
  const login = async (form: LoginRequest) => {
    try {
      // request 拦截器已经处理了解包：
      // 成功：返回 response.data.data
      // 失败：ElNotification 并 Promise.reject
      const user = await loginApi(form)
      
      // 如果走到这里说明成功
      state.user = user
      // 假设后端没有返回 token，暂时用 username 模拟 (后续应由后端返回 JWT)
      state.token = 'mock-token-' + Date.now()
      
      localStorage.setItem(STORAGE_KEY_USER, JSON.stringify(state.user))
      localStorage.setItem(STORAGE_KEY_TOKEN, state.token)
      
      ElMessage.success('登录成功')
      const role = (user?.role ?? '').toString().toLowerCase()
      if (role === 'teacher' || role === 'admin') {
        router.push('/workspace')
      } else {
        router.push('/learning/dashboard')
      }
      
    } catch (error) {
      // 拦截器已经处理了错误提示，这里不需要重复弹窗
      console.error('Login failed:', error)
    }
  }

  const register = async (form: RegisterRequest) => {
    try {
      // request 拦截器已解包，返回 User 对象
      await registerApi(form)
      ElMessage.success('注册成功，请登录')
      return true
    } catch (error) {
      console.error('Register failed:', error)
      return false
    }
  }

  const logout = () => {
    state.user = null
    state.token = ''
    localStorage.removeItem(STORAGE_KEY_USER)
    localStorage.removeItem(STORAGE_KEY_TOKEN)
    ElMessage.success('已退出登录')
    router.push('/login')
  }

  return {
    ...toRefs(state),
    login,
    register,
    logout
  }
}
