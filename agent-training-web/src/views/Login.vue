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
        <p class="auth-brand-desc">登录以继续您的智能工作流与实验管理。</p>
        <div class="auth-brand-line" aria-hidden="true"></div>
      </div>
      <div class="auth-bg-pattern" aria-hidden="true"></div>
    </div>

    <div class="auth-panel auth-panel-form">
      <div class="auth-card">
        <header class="auth-header">
          <h2 class="auth-title">欢迎回来</h2>
          <p class="auth-desc">登录以继续</p>
        </header>

        <!-- 模式切换 Tab -->
        <div class="auth-mode-tabs">
          <button
            type="button"
            class="auth-mode-tab"
            :class="{ active: mode === 'sso' }"
            @click="mode = 'sso'"
          >
            水杉登录
          </button>
          <button
            type="button"
            class="auth-mode-tab"
            :class="{ active: mode === 'local' }"
            @click="mode = 'local'"
          >
            本地登录
          </button>
        </div>

        <!-- 水杉 SSO 登录 -->
        <el-form v-if="mode === 'sso'" :model="form" class="auth-form" label-position="top" @submit.prevent>
          <div class="auth-fields">
            <el-form-item label="用户名" class="auth-field">
              <el-input
                v-model="form.username"
                placeholder="请输入账号"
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
          </div>

          <div class="auth-actions">
            <el-button
              type="primary"
              class="auth-submit"
              :loading="loading"
              @click="handleSubmit"
            >
              水杉登录
            </el-button>
          </div>
        </el-form>

        <!-- 本地登录/注册 -->
        <el-form v-if="mode === 'local'" :model="localForm" class="auth-form" label-position="top" @submit.prevent>
          <div class="auth-fields">
            <el-form-item label="用户名" class="auth-field">
              <el-input v-model="localForm.username" placeholder="请输入用户名" class="auth-input" />
            </el-form-item>
            <el-form-item v-if="localMode === 'register'" label="邮箱" class="auth-field">
              <el-input v-model="localForm.email" placeholder="请输入邮箱（可选）" class="auth-input" />
            </el-form-item>
            <el-form-item label="密码" class="auth-field">
              <el-input
                v-model="localForm.password"
                type="password"
                placeholder="请输入密码"
                show-password
                class="auth-input"
              />
            </el-form-item>
          </div>
          <div class="auth-actions">
            <el-button
              type="primary"
              class="auth-submit auth-submit--local"
              :loading="localLoading"
              @click="handleLocalSubmit"
            >
              {{ localMode === 'login' ? '本地登录' : '本地注册' }}
            </el-button>
            <p class="auth-switch">
              <template v-if="localMode === 'login'">没有账号？<button type="button" class="auth-switch-btn" @click="localMode = 'register'">去注册</button></template>
              <template v-else>已有账号？<button type="button" class="auth-switch-btn" @click="localMode = 'login'">去登录</button></template>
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
import { register } from '../api/userApi'
import { ElMessage } from 'element-plus'

const { login } = useAuth()
const loading = ref(false)

// SSO 登录
const form = reactive({ username: '', password: '' })

const handleSubmit = async () => {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  loading.value = true
  try {
    await login({ username: form.username, password: form.password }, 'sso')
  } finally {
    loading.value = false
  }
}

// 本地调试登录/注册
const mode = ref<'sso' | 'local'>('sso')
const localMode = ref<'login' | 'register'>('login')
const localLoading = ref(false)
const localForm = reactive({ username: '', password: '', email: '' })

const handleLocalSubmit = async () => {
  if (!localForm.username || !localForm.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  localLoading.value = true
  try {
    if (localMode.value === 'login') {
      await login({ username: localForm.username, password: localForm.password }, 'local')
    } else {
      await register({ username: localForm.username, password: localForm.password, email: localForm.email })
      ElMessage.success('注册成功，请登录')
      localMode.value = 'login'
    }
  } finally {
    localLoading.value = false
  }
}
</script>

<style scoped>
.auth-page {
  --auth-bg: var(--student-shell-bg);
  --auth-surface: var(--student-surface);
  --auth-border: var(--student-border);
  --auth-text: var(--student-text);
  --auth-muted: var(--student-muted);
  --auth-accent: var(--student-accent);
  --auth-accent-hover: var(--student-accent-hover);
  --auth-accent-local: var(--student-warning);
  --auth-accent-local-hover: #92400e;
  --auth-radius: 12px;
  --auth-font-title: var(--font-display);
  --auth-font-body: var(--font-body);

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
  background: linear-gradient(165deg, var(--student-accent) 0%, var(--student-accent-hover) 52%, #083830 100%);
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
  background: var(--auth-accent);
  border: none;
  color: #fff;
  transition: background-color 0.2s ease, box-shadow 0.2s ease;
}

.auth-submit:hover {
  background: var(--auth-accent-hover);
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

.auth-mode-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 24px;
  background: var(--auth-bg);
  border-radius: 10px;
  padding: 4px;
}

.auth-mode-tab {
  flex: 1;
  height: 38px;
  border: none;
  border-radius: 8px;
  font-family: var(--auth-font-body);
  font-size: 0.875rem;
  font-weight: 500;
  cursor: pointer;
  background: transparent;
  color: var(--auth-muted);
  transition: background-color 0.2s ease, color 0.2s ease;
}

.auth-mode-tab.active {
  background: var(--auth-surface);
  color: var(--auth-accent);
  box-shadow: 0 1px 4px rgba(28, 25, 23, 0.08);
}

.auth-mode-tab:last-child.active {
  color: var(--auth-accent-local);
}

.auth-card .auth-submit--local {
  background: var(--auth-accent-local);
}

.auth-card .auth-submit--local:hover {
  background: var(--auth-accent-local-hover);
  box-shadow: 0 6px 20px rgba(180, 83, 9, 0.25);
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
