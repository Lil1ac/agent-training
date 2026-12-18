<template>
  <main class="auth-page">
    <div class="auth-print" aria-hidden="true"></div>
    <section class="auth-layout" aria-labelledby="form-title">
      <header class="auth-header">
        <PlatformBrand />
        <ThemeMenu />
      </header>
      <div class="auth-card">
        <h1 id="form-title">{{ registering ? '注册本地账号' : '登录学习平台' }}</h1>
        <div v-if="!registering" class="auth-methods" role="group" aria-label="登录方式">
          <button type="button" :disabled="loading" :aria-pressed="mode === 'sso'" @click="mode = 'sso'">水杉账号</button>
          <button type="button" :disabled="loading" :aria-pressed="mode === 'local'" @click="mode = 'local'">本地账号</button>
        </div>
        <el-form :key="mode" :model="form" label-position="top" @submit.prevent="handleSubmit">
          <el-form-item label="用户名" :error="attempted && !form.username ? '请输入用户名' : ''">
            <el-input ref="username" v-model="form.username" name="username" autocomplete="username"
              :placeholder="mode === 'sso' ? '请输入水杉账号' : '请输入本地用户名'" />
          </el-form-item>
          <el-form-item v-if="registering" label="邮箱（选填）">
            <el-input v-model="localForm.email" name="email" autocomplete="email" type="email" placeholder="请输入邮箱" />
          </el-form-item>
          <el-form-item label="密码" :error="attempted && !form.password ? '请输入密码' : ''">
            <el-input ref="password" v-model="form.password" name="password" type="password" show-password
              :autocomplete="registering ? 'new-password' : 'current-password'"
              :placeholder="registering ? '设置登录密码' : '请输入密码'" />
          </el-form-item>
          <el-button class="auth-submit" type="primary" native-type="submit" :loading="loading">
            {{ registering ? '注册账号' : mode === 'sso' ? '水杉登录' : '本地登录' }}
          </el-button>
          <p v-if="mode === 'local'" class="auth-switch">
            {{ registering ? '已有本地账号？' : '没有本地账号？' }}
            <button type="button" :disabled="loading" @click="registering = !registering">
              {{ registering ? '返回登录' : '注册账号' }}
            </button>
          </p>
        </el-form>
      </div>
    </section>
  </main>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, type InputInstance } from 'element-plus'
import PlatformBrand from '@/components/layout/PlatformBrand.vue'
import ThemeMenu from '@/components/layout/ThemeMenu.vue'
import useAuth, { type LoginMethod } from '@/composables/useAuth'
import { register } from '@/api/userApi'

const { login } = useAuth()
document.title = '登录 · Agent 学习平台'
const loading = ref(false)
const attempted = ref(false)
const mode = ref<LoginMethod>('sso')
const registering = ref(false)
const username = ref<InputInstance>()
const password = ref<InputInstance>()

// 两种账号复用表单，但分别保留输入，避免把水杉密码带到本地注册。
const ssoForm = reactive({ username: '', password: '' })
const localForm = reactive({ username: '', password: '', email: '' })
const form = computed(() => mode.value === 'sso' ? ssoForm : localForm)
watch([mode, registering], () => { attempted.value = false })

async function handleSubmit() {
  if (loading.value) return
  const credentials = form.value
  attempted.value = true
  if (!credentials.username || !credentials.password) {
    const target = !credentials.username ? username : password
    target.value?.focus()
    return
  }
  loading.value = true
  try {
    if (registering.value) {
      await register({ ...localForm })
      ElMessage.success('注册成功，请登录')
      registering.value = false
    } else {
      await login({ username: credentials.username, password: credentials.password }, mode.value)
    }
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.auth-page {
  box-sizing: border-box;
  min-height: 100vh;
  min-height: 100dvh;
  display: grid;
  grid-template-columns: 49% minmax(0, 1fr);
  padding: clamp(16px, 1.7vw, 28px);
  background: var(--student-surface);
}
.auth-print {
  border-radius: var(--portal-radius);
  background: var(--student-shell-bg) url('@/assets/campus.webp') center 54% / cover no-repeat;
}
html.dark .auth-print { filter: brightness(.72) saturate(.85); }
.auth-layout {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding-inline: clamp(24px, 4vw, 76px) clamp(8px, 2vw, 36px);
}
.auth-header { display: flex; justify-content: space-between; align-items: center; padding-top: 12px; }
.auth-header :deep(.platform-brand) { font-size: 18px; }
.auth-card {
  width: min(100%, 380px);
  margin: auto;
  padding-block: 48px clamp(72px, 12vh, 124px);
  box-sizing: border-box;
}
h1 { margin: 0 0 30px; font: 680 clamp(26px, 2.2vw, 32px)/1.35 var(--font-display); }
.auth-methods {
  display: flex;
  gap: 28px;
  margin-bottom: 28px;
  border-bottom: 1px solid var(--student-border);
}
.auth-methods button {
  padding: 0 2px 12px;
  min-height: 40px;
  margin-bottom: -1px;
  border: 0;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--student-muted);
  cursor: pointer;
  font: 500 15px var(--font-body);
}
.auth-methods button[aria-pressed="true"] { color: var(--student-accent); font-weight: 650; border-color: currentColor; }
.auth-card :deep(.el-form-item) { margin-bottom: 24px; }
.auth-card :deep(.el-form-item__label) { color: var(--student-text); font-weight: 550; margin-bottom: 8px; }
.auth-card :deep(.el-input__wrapper) { min-height: 46px; padding: 0 14px; }
.auth-card :deep(.el-form-item__error) { padding-top: 5px; }
.auth-card .auth-submit { width: 100%; height: 46px; margin-top: 6px; font-size: 15px; font-weight: 600; }
.auth-switch { display: flex; align-items: center; justify-content: center; gap: 3px; margin: 16px 0 0; color: var(--student-muted); font-size: 14px; }
.auth-switch button { min-height: 36px; padding: 4px; border: 0; background: transparent; color: var(--student-accent); font: inherit; font-weight: 600; cursor: pointer; }
@media (hover: hover) {
  .auth-switch button:hover { text-decoration: underline; }
  .auth-methods button:hover { color: var(--student-accent); }
}
@media (max-width: 820px) {
  /* 窄屏把输入和提交放在首屏，背景图不发起请求。 */
  .auth-page { display: flex; padding: 16px clamp(22px, 6vw, 42px); }
  .auth-print { display: none; background: none; }
  .auth-layout { flex: 1; padding: 0; }
  .auth-header { padding-top: 4px; }
  .auth-card { padding-block: 40px clamp(60px, 16vh, 144px); }
  .auth-card :deep(.el-input__inner) { font-size: 16px; }
}
@media (max-height: 720px) {
  .auth-card { padding-block: 32px; }
  h1 { margin-bottom: 20px; }
}
</style>
