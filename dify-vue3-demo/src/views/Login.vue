<template>
  <div class="login-container">
    <!-- 装饰背景元素 -->
    <div class="bg-orb orb-1"></div>
    <div class="bg-orb orb-2"></div>
    <div class="bg-orb orb-3"></div>
    
    <div class="login-card-wrapper">
      <div class="glass-card">
        <div class="card-header">
          <div class="logo-area">
            <div class="logo-icon">
              <svg viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M12 2L2 7L12 12L22 7L12 2Z" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
                <path d="M2 17L12 22L22 17" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
                <path d="M2 12L12 17L22 12" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
              </svg>
            </div>
            <h1 class="title">{{ isLogin ? '欢迎回来' : '创建账户' }}</h1>
          </div>
          <p class="subtitle">{{ isLogin ? '登录以继续您的 AI 实训之旅' : '加入我们，开启智能 Agent 开发' }}</p>
        </div>
        
        <el-form :model="form" class="login-form" @submit.prevent>
          <div class="input-group">
            <el-form-item>
              <el-input 
                v-model="form.username" 
                placeholder="用户名" 
                class="custom-input"
              >
                <template #prefix>
                  <el-icon><User /></el-icon>
                </template>
              </el-input>
            </el-form-item>
            
            <el-form-item>
              <el-input 
                v-model="form.password" 
                type="password" 
                placeholder="密码" 
                show-password 
                class="custom-input"
              >
                <template #prefix>
                  <el-icon><Lock /></el-icon>
                </template>
              </el-input>
            </el-form-item>
            
            <el-form-item v-if="!isLogin">
              <el-input 
                v-model="form.email" 
                placeholder="邮箱 (可选)" 
                class="custom-input"
              >
                <template #prefix>
                  <el-icon><Message /></el-icon>
                </template>
              </el-input>
            </el-form-item>
          </div>
          
          <div class="action-group">
            <el-button 
              type="primary" 
              class="submit-btn" 
              @click="handleSubmit" 
              :loading="loading"
            >
              {{ isLogin ? '登 录' : '注 册' }}
            </el-button>
            
            <div class="toggle-mode">
              <span @click="toggleMode" class="link-text">
                {{ isLogin ? '还没有账号？立即注册' : '已有账号？去登录' }}
              </span>
            </div>
          </div>
        </el-form>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive } from 'vue'
import { User, Lock, Message } from '@element-plus/icons-vue'
import useAuth from '../composables/useAuth'
import { ElMessage } from 'element-plus'

const { login, register } = useAuth()
const isLogin = ref(true)
const loading = ref(false)

const form = reactive({
  username: '',
  password: '',
  email: ''
})

const toggleMode = () => {
  isLogin.value = !isLogin.value
  form.username = ''
  form.password = ''
  form.email = ''
}

const handleSubmit = async () => {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  
  loading.value = true
  try {
    if (isLogin.value) {
      await login({
        username: form.username,
        password: form.password
      })
    } else {
      const success = await register({
        username: form.username,
        password: form.password,
        email: form.email
      })
      if (success) {
        toggleMode()
      }
    }
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-container {
  height: 100vh;
  width: 100vw;
  display: flex;
  justify-content: center;
  align-items: center;
  background: linear-gradient(135deg, #f0fdf4 0%, #dcfce7 100%);
  position: relative;
  overflow: hidden;
}

/* 背景光球 */
.bg-orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(80px);
  z-index: 1;
  opacity: 0.6;
}

.orb-1 {
  width: 400px;
  height: 400px;
  background: #00b578;
  top: -100px;
  left: -100px;
  animation: float 10s ease-in-out infinite;
}

.orb-2 {
  width: 300px;
  height: 300px;
  background: #34d399;
  bottom: -50px;
  right: -50px;
  animation: float 12s ease-in-out infinite reverse;
}

.orb-3 {
  width: 200px;
  height: 200px;
  background: #6ee7b7;
  top: 40%;
  left: 60%;
  animation: float 15s ease-in-out infinite 2s;
}

@keyframes float {
  0% { transform: translate(0, 0); }
  50% { transform: translate(30px, 30px); }
  100% { transform: translate(0, 0); }
}

.login-card-wrapper {
  z-index: 10;
  width: 100%;
  max-width: 440px;
  padding: 20px;
}

.glass-card {
  background: rgba(255, 255, 255, 0.65);
  backdrop-filter: blur(20px);
  border-radius: 24px;
  border: 1px solid rgba(255, 255, 255, 0.4);
  box-shadow: 0 20px 50px rgba(0, 0, 0, 0.05);
  padding: 40px;
  display: flex;
  flex-direction: column;
  gap: 30px;
}

.card-header {
  text-align: center;
}

.logo-area {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  margin-bottom: 8px;
}

.logo-icon {
  width: 48px;
  height: 48px;
  color: #00b578;
  background: rgba(0, 181, 120, 0.1);
  padding: 10px;
  border-radius: 12px;
}

.title {
  margin: 0;
  font-size: 28px;
  font-weight: 700;
  color: #1f2937;
  letter-spacing: -0.5px;
}

.subtitle {
  margin: 0;
  color: #6b7280;
  font-size: 15px;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.input-group {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

:deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.8);
  border: 1px solid transparent;
  box-shadow: none !important;
  border-radius: 12px;
  padding: 8px 16px;
  transition: all 0.3s ease;
}

:deep(.el-input__wrapper:hover),
:deep(.el-input__wrapper.is-focus) {
  background: #ffffff;
  border-color: #00b578;
  box-shadow: 0 4px 12px rgba(0, 181, 120, 0.1) !important;
}

:deep(.el-input__inner) {
  height: 40px;
  font-size: 15px;
  color: #374151;
}

.submit-btn {
  width: 100%;
  height: 48px;
  font-size: 16px;
  font-weight: 600;
  border-radius: 12px;
  background: linear-gradient(135deg, #00b578 0%, #059669 100%);
  border: none;
  transition: all 0.3s ease;
}

.submit-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 20px rgba(0, 181, 120, 0.25);
}

.submit-btn:active {
  transform: translateY(0);
}

.toggle-mode {
  text-align: center;
  margin-top: 16px;
}

.link-text {
  color: #00b578;
  cursor: pointer;
  font-size: 14px;
  font-weight: 500;
  transition: color 0.2s;
}

.link-text:hover {
  color: #047857;
  text-decoration: underline;
}

/* Element Plus overrides */
:deep(.el-form-item) {
  margin-bottom: 0;
}
</style>