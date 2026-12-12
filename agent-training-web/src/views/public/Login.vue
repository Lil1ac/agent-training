<template>
  <main class="auth-page">
    <section class="auth-story" aria-label="Agent 学习平台">
      <div class="auth-wordmark"><el-icon><Collection /></el-icon><strong>Agent 学习平台</strong></div>
      <div class="auth-intro">
        <h1>工作流实训</h1>
        <p>练习搭建工作流，参加公开测试，查看学习反馈。</p>
      </div>
      <figure class="auth-flow" aria-label="示例工作流：用户输入经大模型处理后生成回答">
        <div class="flow-step"><el-icon><ChatDotRound /></el-icon>用户输入</div>
        <div class="flow-link" aria-hidden="true"></div>
        <div class="flow-step flow-step--model"><el-icon><Cpu /></el-icon>大模型</div>
        <div class="flow-link" aria-hidden="true"></div>
        <div class="flow-step"><el-icon><Promotion /></el-icon>生成回答</div>
      </figure>
    </section>
    <section class="auth-panel" aria-labelledby="form-title">
      <div class="auth-card">
        <h2 id="form-title">{{ mode === 'local' && localMode === 'register' ? '注册本地账号' : '登录学习平台' }}</h2>
        <div class="auth-methods" role="group" aria-label="登录方式">
          <button type="button" :aria-pressed="mode === 'sso'" @click="mode = 'sso'">水杉账号</button>
          <button type="button" :aria-pressed="mode === 'local'" @click="mode = 'local'">本地账号</button>
        </div>
        <el-form v-if="mode === 'sso'" :model="form" label-position="top" @submit.prevent="handleSubmit">
          <el-form-item label="用户名"><el-input v-model="form.username" autocomplete="username" placeholder="请输入水杉账号" /></el-form-item>
          <el-form-item label="密码"><el-input v-model="form.password" type="password" autocomplete="current-password" placeholder="请输入密码" show-password /></el-form-item>
          <el-button class="auth-submit" type="primary" native-type="submit" :loading="loading">水杉登录</el-button>
        </el-form>
        <el-form v-else :model="localForm" label-position="top" @submit.prevent="handleLocalSubmit">
          <el-form-item label="用户名"><el-input v-model="localForm.username" autocomplete="username" placeholder="请输入本地用户名" /></el-form-item>
          <el-form-item v-if="localMode === 'register'" label="邮箱（选填）"><el-input v-model="localForm.email" type="email" autocomplete="email" placeholder="请输入邮箱" /></el-form-item>
          <el-form-item label="密码"><el-input v-model="localForm.password" type="password" :autocomplete="localMode === 'register' ? 'new-password' : 'current-password'" placeholder="请输入密码" show-password /></el-form-item>
          <el-button class="auth-submit" type="primary" native-type="submit" :loading="localLoading">{{ localMode === 'login' ? '本地登录' : '注册账号' }}</el-button>
          <p class="auth-switch">
            {{ localMode === 'login' ? '没有本地账号？' : '已有本地账号？' }}
            <button type="button" @click="localMode = localMode === 'login' ? 'register' : 'login'">{{ localMode === 'login' ? '注册账号' : '返回登录' }}</button>
          </p>
        </el-form>
      </div>
    </section>
  </main>
</template>

<script setup lang="ts">
import { ref, reactive } from 'vue'
import { ChatDotRound, Collection, Cpu, Promotion } from '@element-plus/icons-vue'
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
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 1fr);
  min-height: 100vh;
  min-height: 100dvh;
  padding: clamp(14px, 2.2vw, 34px);
  box-sizing: border-box;
  background: var(--student-shell-bg);
  font-family: var(--font-body);
}
.auth-story {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: clamp(36px, 8vh, 78px);
  overflow: hidden;
  border-radius: 20px;
  padding: clamp(26px, 4vw, 72px);
  color: var(--brand-on-solid);
  background-color: var(--portal-ink);
  background-image: radial-gradient(color-mix(in srgb, var(--portal-circuit) 18%, transparent) 1px, transparent 1.5px), linear-gradient(145deg, var(--portal-ink), var(--portal-ink-deep));
  background-size: 18px 18px, auto;
}
.auth-wordmark { display: flex; align-items: center; gap: 10px; position: absolute; top: 32px; font-size: 17px; }
.auth-wordmark .el-icon { font-size: 26px; }
.auth-intro { margin-top: 36px; }
.auth-intro h1 { margin: 0; font-size: clamp(38px, 4.6vw, 74px); line-height: 1.15; font-weight: 650; }
.auth-intro p { max-width: 26em; margin: 18px 0 0; font-size: clamp(15px, 1.2vw, 18px); line-height: 1.8; color: var(--portal-ink-muted); }
.auth-flow { display: grid; grid-template-columns: auto minmax(14px, 1fr) auto minmax(14px, 1fr) auto; align-items: center; width: 100%; max-width: 530px; margin: 0; }
.flow-step {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: 14px;
  min-width: 58px;
  border: 1px solid color-mix(in srgb, var(--portal-circuit) 48%, transparent);
  border-radius: 11px;
  background: var(--portal-ink-deep);
  font-size: 14px;
  font-weight: 600;
}
.flow-step .el-icon { color: var(--portal-circuit); font-size: 23px; }
.flow-step--model { background: var(--portal-circuit); color: var(--portal-ink-deep); }
.flow-step--model .el-icon { color: var(--portal-ink-deep); }
.flow-link { position: relative; height: 2px; background: var(--portal-circuit); }
.flow-link::before, .flow-link::after { content: ''; position: absolute; top: 50%; height: 6px; width: 6px; transform: translateY(-50%); border-radius: 50%; background: var(--portal-circuit); }
.flow-link::before { left: -3px; }
.flow-link::after { right: -3px; }
.auth-panel { display: grid; place-items: center; padding: 32px; }
.auth-card { width: min(100%, 380px); color: var(--student-text); }
.auth-card h2 { margin: 0 0 24px; font-size: clamp(26px, 2.3vw, 38px); line-height: 1.3; }
.auth-methods { display: flex; padding: 4px; margin-bottom: 24px; background: var(--student-hover); border-radius: 10px; }
.auth-methods button {
  flex: 1;
  min-height: 38px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--student-muted);
  cursor: pointer;
  font: 600 14px var(--font-body);
}
.auth-methods button[aria-pressed="true"] { background: var(--student-surface); color: var(--student-accent); box-shadow: var(--workbench-control-shadow); }
.auth-card :deep(.el-form-item) { margin-bottom: 17px; }
.auth-card :deep(.el-form-item__label) { color: var(--student-text); font-weight: 600; }
.auth-card :deep(.el-input__wrapper) { min-height: 46px; padding: 0 13px; background: var(--student-surface); }
.auth-submit { width: 100%; height: 46px; margin-top: 6px; font-weight: 650; }
.auth-switch { display: flex; align-items: center; justify-content: center; gap: 4px; color: var(--student-muted); font-size: 13px; }
.auth-switch button { padding: 5px; border: 0; background: transparent; color: var(--student-accent); font: inherit; font-weight: 650; cursor: pointer; }
@media (max-width: 760px) {
  .auth-page { display: block; padding: 0; }
  .auth-story { border-radius: 0; padding: 20px max(22px, calc((100vw - 380px) / 2)); }
  .auth-intro, .auth-flow { display: none; }
  .auth-wordmark { position: static; }
  .auth-panel { padding: clamp(36px, 8vh, 80px) 22px; }
  .auth-card :deep(.el-input__inner) { font-size: 16px; }
}
</style>
