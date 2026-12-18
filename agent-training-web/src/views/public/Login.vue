<template>
  <main class="auth-page">
    <header class="auth-header"><PlatformBrand /><ThemeMenu /></header>
    <div class="auth-layout">
      <section class="auth-story" aria-label="Agent 学习平台">
        <div class="auth-intro">
          <h1>工作流实训</h1>
          <p>搭建智能体工作流，参加公开测试，查看学习反馈。</p>
        </div>
        <WorkflowIllustration class="auth-illustration" />
      </section>
      <section class="auth-panel" aria-labelledby="form-title">
        <div class="auth-card">
          <h2 id="form-title">{{ mode === 'local' && localMode === 'register' ? '注册本地账号' : '登录学习平台' }}</h2>
          <div class="auth-methods" role="group" aria-label="登录方式">
            <button type="button" :aria-pressed="mode === 'sso'" @click="mode = 'sso'">水杉账号</button>
            <button type="button" :aria-pressed="mode === 'local'" @click="mode = 'local'">本地账号</button>
          </div>
          <el-form v-if="mode === 'sso'" :model="form" label-position="top" @submit.prevent="handleSubmit">
            <el-form-item label="用户名"><el-input v-model="form.username" :prefix-icon="User" autocomplete="username" placeholder="请输入水杉账号" /></el-form-item>
            <el-form-item label="密码"><el-input v-model="form.password" :prefix-icon="Lock" type="password" autocomplete="current-password" placeholder="请输入密码" show-password /></el-form-item>
            <el-button class="auth-submit" type="primary" native-type="submit" :loading="loading">水杉登录</el-button>
          </el-form>
          <el-form v-else :model="localForm" label-position="top" @submit.prevent="handleLocalSubmit">
            <el-form-item label="用户名"><el-input v-model="localForm.username" :prefix-icon="User" autocomplete="username" placeholder="请输入本地用户名" /></el-form-item>
            <el-form-item v-if="localMode === 'register'" label="邮箱（选填）"><el-input v-model="localForm.email" :prefix-icon="Message" autocomplete="email" type="email" placeholder="请输入邮箱" /></el-form-item>
            <el-form-item label="密码"><el-input v-model="localForm.password" :prefix-icon="Lock" type="password" :autocomplete="localMode === 'register' ? 'new-password' : 'current-password'" placeholder="请输入密码" show-password /></el-form-item>
            <el-button class="auth-submit" type="primary" native-type="submit" :loading="localLoading">{{ localMode === 'login' ? '本地登录' : '注册账号' }}</el-button>
            <p class="auth-switch">
              {{ localMode === 'login' ? '没有本地账号？' : '已有本地账号？' }}
              <button type="button" @click="localMode = localMode === 'login' ? 'register' : 'login'">{{ localMode === 'login' ? '注册账号' : '返回登录' }}</button>
            </p>
          </el-form>
        </div>
      </section>
    </div>
  </main>
</template>

<script setup lang="ts">
import { ref, reactive } from 'vue'
import { Lock, Message, User } from '@element-plus/icons-vue'
import PlatformBrand from '@/components/layout/PlatformBrand.vue'
import ThemeMenu from '@/components/layout/ThemeMenu.vue'
import WorkflowIllustration from '@/components/layout/WorkflowIllustration.vue'
import useAuth from '@/composables/useAuth'
import { register } from '@/api/userApi'
import { ElMessage } from 'element-plus'

const { login } = useAuth()
const loading = ref(false)

// SSO 登录
const form = reactive({ username: '', password: '' })

const handleSubmit = async () => {
  if (loading.value) return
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
  if (localLoading.value) return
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
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  background:
    radial-gradient(ellipse at 24% 62%, var(--auth-orbit), transparent 48%),
    linear-gradient(120deg, var(--auth-sky) 36%, var(--student-shell-bg));
}
.auth-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: clamp(22px, 4.2vh, 44px) clamp(26px, 5vw, 92px) 0;
}
.auth-header :deep(.brand-text strong) { font-size: 20px; }
.auth-layout {
  width: min(88%, 1160px);
  margin: auto;
  padding-block: 42px clamp(48px, 10vh, 126px);
  display: grid;
  align-items: center;
  grid-template-columns: minmax(0, 1fr) clamp(388px, 34vw, 464px);
  gap: clamp(40px, 6vw, 96px);
}
.auth-story { position: relative; isolation: isolate; text-align: center; }
.auth-story::before {
  content: '';
  position: absolute;
  inset: 5% 0 -8%;
  background: radial-gradient(var(--portal-focus) 1px, transparent 1.2px) 50% 50% / 22px 22px;
  mask-image: radial-gradient(ellipse, currentColor 35%, transparent 72%);
  z-index: -1;
}
.auth-intro h1 { font: 730 clamp(40px, 4.2vw, 64px)/1.28 var(--font-display); margin: 0; letter-spacing: .015em; }
.auth-intro p { margin: 15px 0 0; font-size: clamp(14px, 1.16vw, 18px); line-height: 1.75; color: var(--portal-secondary); text-wrap: balance; }
.auth-illustration { margin: 18px auto -10px; max-width: 650px; }
.auth-panel {
  background: var(--student-surface);
  border-radius: 26px;
  padding: clamp(34px, 3.5vw, 52px) clamp(32px, 3.1vw, 46px);
  border: 1px solid var(--student-border);
  box-shadow: var(--portal-float-shadow);
  min-width: 0;
}
.auth-card h2 { margin: 0 0 28px; font: 680 clamp(25px, 2vw, 30px)/1.3 var(--font-display); }
.auth-methods { display: flex; padding: 4px; margin-bottom: 26px; background: var(--student-hover); border-radius: 13px; }
.auth-methods button {
  flex: 1;
  min-height: 39px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: var(--student-muted);
  cursor: pointer;
  font: 600 14px var(--font-body);
}
.auth-methods button[aria-pressed="true"] { background: var(--student-surface); color: var(--student-accent); box-shadow: var(--workbench-control-shadow); }
.auth-card :deep(.el-form-item) { margin-bottom: 20px; }
.auth-card :deep(.el-form-item__label) { color: var(--student-text); font-weight: 600; margin-bottom: 9px; }
.auth-card :deep(.el-input__wrapper) { min-height: 48px; padding: 0 14px; border-radius: 11px; }
.auth-card :deep(.el-input__prefix) { font-size: 17px; color: var(--portal-subtle); }
.auth-card .auth-submit { width: 100%; height: 48px; margin-top: 8px; font-size: 16px; font-weight: 630; border-radius: 11px; }
.auth-switch { display: flex; align-items: center; justify-content: center; gap: 4px; margin: 18px 0 0; color: var(--student-muted); font-size: 13px; }
.auth-switch button { padding: 5px; border: 0; background: transparent; color: var(--student-accent); font: inherit; font-weight: 650; cursor: pointer; }
@media (hover: hover) {
  .auth-switch button:hover { text-decoration: underline; }
  .auth-methods button:hover { color: var(--student-accent); }
}
@media (max-width: 820px) {
  .auth-header { padding: 22px 22px 0; }
  .auth-header :deep(.brand-text strong) { font-size: 18px; }
  .auth-layout { width: min(440px, calc(100% - 36px)); grid-template-columns: minmax(0, 1fr); gap: 0; padding-block: 16px 36px; }
  .auth-story { display: flex; justify-content: center; }
  .auth-intro { display: none; }
  .auth-illustration { width: auto; max-width: 100%; height: clamp(112px, 19vh, 174px); margin: 0 0 8px; }
  .auth-panel { border-radius: 20px; padding: 30px clamp(19px, 6vw, 32px); }
  .auth-card h2 { font-size: 24px; margin-bottom: 22px; }
  .auth-card :deep(.el-input__inner) { font-size: 16px; }
}
@media (max-width: 820px) and (max-height: 725px) {
  .auth-layout { padding-top: 26px; }
  .auth-story { display: none; }
}
</style>
