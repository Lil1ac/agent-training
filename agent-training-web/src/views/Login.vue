<template>
  <div class="auth-page">
    <div class="auth-panel auth-panel-brand">
      <div class="auth-brand-inner">
        <div class="auth-logo" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 2L2 7l10 5 10-5L12 2Z"/>
            <path d="M2 17l10 5 10-5"/>
            <path d="M2 12l10 5 10-5"/>
          </svg>
        </div>
        <h1 class="auth-brand-title">Agent 实训平台</h1>
        <p class="auth-brand-desc">登录或注册，继续您的智能工作流与实验管理。</p>
        <div class="auth-brand-line" aria-hidden="true"></div>
      </div>
      <div class="auth-bg-pattern" aria-hidden="true"></div>
    </div>

    <div class="auth-panel auth-panel-form">
      <div class="auth-card" :class="{ 'is-register': !isLogin }">
        <header class="auth-header">
          <h2 class="auth-title">{{ isLogin ? '欢迎回来' : '创建账户' }}</h2>
          <p class="auth-desc">{{ isLogin ? '登录以继续' : '注册新账号' }}</p>
        </header>

        <el-form :model="form" class="auth-form" label-position="top" @submit.prevent>
          <div class="auth-fields">
            <el-form-item label="用户名" class="auth-field">
              <el-input
                v-model="form.username"
                placeholder="请输入用户名"
                class="auth-input"
                autocomplete="username"
              >
                <template #prefix>
                  <span class="input-icon" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/></svg>
                  </span>
                </template>
              </el-input>
            </el-form-item>

            <el-form-item label="密码" class="auth-field">
              <el-input
                v-model="form.password"
                type="password"
                placeholder="请输入密码"
                show-password
                class="auth-input"
                autocomplete="current-password"
              >
                <template #prefix>
                  <span class="input-icon" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="11" width="18" height="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>
                  </span>
                </template>
              </el-input>
            </el-form-item>

            <el-form-item v-if="!isLogin" label="邮箱（选填）" class="auth-field">
              <el-input
                v-model="form.email"
                type="email"
                placeholder="用于找回或通知"
                class="auth-input"
                autocomplete="email"
              >
                <template #prefix>
                  <span class="input-icon" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z"/><path d="m22 6-10 7L2 6"/></svg>
                  </span>
                </template>
              </el-input>
            </el-form-item>
          </div>

          <div class="auth-actions">
            <el-button
              type="primary"
              class="auth-submit"
              :loading="loading"
              @click="handleSubmit"
            >
              {{ isLogin ? '登 录' : '注 册' }}
            </el-button>
            <p class="auth-switch">
              <button type="button" class="auth-switch-btn" @click="toggleMode">
                {{ isLogin ? '还没有账号？立即注册' : '已有账号？去登录' }}
              </button>
            </p>
          </div>
        </el-form>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive } from 'vue'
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
      if (success) toggleMode()
    }
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.auth-page {
  --auth-bg: #f5f2ed;
  --auth-surface: #fdfcfa;
  --auth-border: #e8e4dd;
  --auth-text: #1c1917;
  --auth-muted: #57534e;
  --auth-accent: #0d5c54;
  --auth-accent-hover: #0a4942;
  --auth-radius: 12px;
  --auth-font-title: 'Instrument Serif', Georgia, serif;
  --auth-font-body: 'Fira Sans', system-ui, sans-serif;

  min-height: 100vh;
  display: grid;
  grid-template-columns: 1fr 1fr;
  font-family: var(--auth-font-body);
  background: var(--auth-bg);
}

.auth-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px;
}

.auth-panel-brand {
  position: relative;
  background: linear-gradient(165deg, #0d5c54 0%, #0a4942 50%, #083830 100%);
  color: #faf8f5;
}

.auth-brand-inner {
  position: relative;
  z-index: 1;
  max-width: 360px;
}

.auth-panel-brand .auth-logo {
  width: 48px;
  height: 48px;
  color: rgba(255, 255, 255, 0.9);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 28px;
}

.auth-panel-brand .auth-logo svg {
  width: 28px;
  height: 28px;
}

.auth-brand-title {
  font-family: var(--auth-font-title);
  font-size: 1.75rem;
  font-weight: 400;
  letter-spacing: 0.02em;
  margin: 0 0 12px;
  line-height: 1.25;
}

.auth-brand-desc {
  font-size: 0.9375rem;
  color: rgba(255, 255, 255, 0.78);
  margin: 0;
  line-height: 1.55;
}

.auth-brand-line {
  margin-top: 32px;
  width: 48px;
  height: 2px;
  background: rgba(255, 255, 255, 0.35);
}

.auth-bg-pattern {
  position: absolute;
  inset: 0;
  opacity: 0.06;
  background-image: linear-gradient(to right, #fff 1px, transparent 1px),
    linear-gradient(to bottom, #fff 1px, transparent 1px);
  background-size: 32px 32px;
  pointer-events: none;
}

.auth-panel-form {
  background: var(--auth-bg);
}

.auth-card {
  width: 100%;
  max-width: 380px;
  background: var(--auth-surface);
  border: 1px solid var(--auth-border);
  border-radius: var(--auth-radius);
  box-shadow: 0 4px 24px rgba(28, 25, 23, 0.06);
  padding: 40px 36px;
  animation: authCardIn 0.35s ease-out;
}

@keyframes authCardIn {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.auth-header {
  margin-bottom: 28px;
}

.auth-title {
  font-family: var(--auth-font-title);
  font-size: 1.5rem;
  font-weight: 400;
  color: var(--auth-text);
  letter-spacing: 0.01em;
  margin: 0 0 6px;
}

.auth-desc {
  font-size: 0.9375rem;
  color: var(--auth-muted);
  margin: 0;
  font-weight: 500;
}

.auth-form {
  display: flex;
  flex-direction: column;
  gap: 0;
}

.auth-fields {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.auth-field :deep(.el-form-item__label) {
  font-family: var(--auth-font-body);
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--auth-text);
  margin-bottom: 6px;
}

.auth-field :deep(.el-form-item__content) {
  margin-top: 0;
}

.auth-input :deep(.el-input__wrapper) {
  background: var(--auth-surface);
  border: 1px solid var(--auth-border);
  border-radius: 10px;
  box-shadow: none;
  padding: 10px 14px 10px 40px;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.auth-input :deep(.el-input__wrapper:hover) {
  border-color: #c9c4bb;
}

.auth-input :deep(.el-input__wrapper.is-focus) {
  border-color: var(--auth-accent);
  box-shadow: 0 0 0 3px rgba(13, 92, 84, 0.12);
}

.auth-input :deep(.el-input__inner) {
  font-family: var(--auth-font-body);
  font-size: 0.9375rem;
  color: var(--auth-text);
}

.auth-input :deep(.el-input__inner::placeholder) {
  color: #a8a29e;
}

.input-icon {
  display: flex;
  align-items: center;
  color: var(--auth-muted);
}

.input-icon svg {
  width: 18px;
  height: 18px;
}

.auth-actions {
  margin-top: 28px;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 20px;
}

.auth-submit {
  width: 100%;
  height: 48px;
  font-family: var(--auth-font-body);
  font-size: 0.9375rem;
  font-weight: 600;
  border-radius: 10px;
  background: var(--auth-accent) !important;
  border: none !important;
  color: #fff !important;
  transition: background-color 0.2s ease, box-shadow 0.2s ease;
}

.auth-submit:hover {
  background: var(--auth-accent-hover) !important;
  box-shadow: 0 6px 20px rgba(13, 92, 84, 0.25);
}

.auth-submit:active {
  box-shadow: 0 2px 10px rgba(13, 92, 84, 0.2);
}

.auth-switch {
  text-align: center;
  margin: 0;
}

.auth-switch-btn {
  font-family: var(--auth-font-body);
  font-size: 0.875rem;
  font-weight: 500;
  color: var(--auth-accent);
  background: none;
  border: none;
  cursor: pointer;
  padding: 0;
  text-decoration: none;
  transition: color 0.2s ease, text-decoration 0.2s ease;
}

.auth-switch-btn:hover {
  color: var(--auth-accent-hover);
  text-decoration: underline;
}

.auth-switch-btn:focus-visible {
  outline: 2px solid var(--auth-accent);
  outline-offset: 2px;
}

.auth-form :deep(.el-form-item) {
  margin-bottom: 0;
}

@media (max-width: 768px) {
  .auth-page {
    grid-template-columns: 1fr;
  }

  .auth-panel-brand {
    padding: 40px 24px;
    min-height: 200px;
  }

  .auth-brand-inner {
    max-width: 100%;
    text-align: center;
  }

  .auth-panel-brand .auth-logo {
    margin-left: auto;
    margin-right: auto;
  }

  .auth-brand-line {
    margin-left: auto;
    margin-right: auto;
  }

  .auth-panel-form {
    padding: 24px 20px;
  }

  .auth-card {
    padding: 32px 24px;
  }
}
</style>
