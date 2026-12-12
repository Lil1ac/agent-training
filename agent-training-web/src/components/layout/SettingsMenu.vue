<template>
  <div class="sm-panel">
    <!-- Section 1: User Info -->
    <div class="sm-section">
      <div class="sm-user">
        <span class="sm-avatar">{{ avatarText }}</span>
        <div class="sm-user-info">
          <span class="sm-name">{{ user?.username || '未命名用户' }}</span>
          <span class="sm-role">{{ roleLabel }}</span>
        </div>
      </div>
      <div class="sm-meta">
        <div class="sm-meta-row">
          <el-icon><Monitor /></el-icon>
          <span>{{ { admin: '管理端', teacher: '教师端', student: '学生端' }[props.audience] }}</span>
        </div>
        <div class="sm-meta-row">
          <el-icon><Connection /></el-icon>
          <span>{{ loginMethodLabel }}</span>
        </div>
      </div>
    </div>

    <el-divider class="sm-divider" />

    <!-- Section 2: Appearance -->
    <div class="sm-section">
      <div class="sm-section-title">界面偏好</div>

      <div class="sm-label">主题</div>
      <div class="sm-theme-cards">
        <button
          v-for="opt in themeOptions"
          :key="opt.value"
          class="sm-theme-card"
          :class="{ 'sm-theme-card--active': appStore.theme === opt.value }"
          :aria-pressed="appStore.theme === opt.value"
          type="button"
          @click="appStore.theme = opt.value"
        >
          <el-icon><component :is="opt.icon" /></el-icon>
          <span>{{ opt.label }}</span>
        </button>
      </div>

      <div class="sm-label">页面密度</div>
      <div class="sm-radio-group">
        <button
          v-for="opt in densityOptions"
          :key="opt.value"
          class="sm-radio-btn"
          :class="{ 'sm-radio-btn--active': appStore.density === opt.value }"
          :aria-pressed="appStore.density === opt.value"
          type="button"
          @click="appStore.density = opt.value"
        >
          {{ opt.label }}
        </button>
      </div>

      <div class="sm-hint">
        <kbd>Ctrl</kbd> + <kbd>K</kbd> 打开命令面板
      </div>
    </div>

    <el-divider class="sm-divider" />

    <!-- Section 3: Workspace -->
    <div class="sm-section">
      <div class="sm-section-title">工作区</div>

      <button v-if="canSwitchPortal" class="sm-action" type="button" @click="switchPortal">
        <el-icon><Switch /></el-icon>
        切换到{{ props.audience === 'student' ? '教师端' : '学生端' }}
      </button>

      <button class="sm-action" type="button" @click="refreshPage">
        <el-icon><Refresh /></el-icon>
        刷新当前页面
      </button>

      <button class="sm-action" type="button" @click="clearCache">
        <el-icon><Delete /></el-icon>
        清理本地缓存
      </button>

      <div v-if="isAdmin" class="sm-status-panel">
        <div class="sm-status-header">
          <el-icon class="sm-status-header-icon"><Connection /></el-icon>
          <span>系统接口状态</span>
          <span class="sm-status-summary" :class="overallOk ? 'sm-status-summary--ok' : 'sm-status-summary--err'">
            {{ statusCountText }}
          </span>
        </div>
        <div class="sm-status-rows">
          <div v-for="svc in serviceList" :key="svc.key" class="sm-status-row">
            <el-icon class="sm-status-row-icon"><component :is="svc.icon" /></el-icon>
            <span class="sm-status-row-name">{{ svc.label }}</span>
            <span class="sm-status-row-badge" :class="svc.badgeClass">
              <span class="sm-status-row-dot"></span>
              {{ svc.statusText }}
            </span>
          </div>
        </div>
      </div>
    </div>

    <el-divider class="sm-divider" />

    <!-- Section 4: Account -->
    <div class="sm-section">
      <div class="sm-section-title">账号</div>

      <button class="sm-action" type="button" @click="goProfile">
        <el-icon><User /></el-icon>
        个人资料
      </button>

      <button v-if="isLocalAccount" class="sm-action" type="button" @click="showPwdDialog = true">
        <el-icon><Lock /></el-icon>
        修改密码
      </button>

      <button class="sm-action sm-action--danger" type="button" @click="handleLogout">
        <el-icon><SwitchButton /></el-icon>
        退出登录
      </button>
    </div>
  </div>

  <!-- Change Password Dialog -->
  <el-dialog
    v-model="showPwdDialog"
    title="修改密码"
    width="380px"
    destroy-on-close
    :append-to-body="true"
  >
    <el-form label-position="top" @submit.prevent="changePassword">
      <el-form-item label="当前密码">
        <el-input v-model="pwdForm.oldPassword" type="password" show-password />
      </el-form-item>
      <el-form-item label="新密码">
        <el-input v-model="pwdForm.newPassword" type="password" show-password />
      </el-form-item>
      <el-form-item label="确认新密码">
        <el-input v-model="pwdForm.confirmPassword" type="password" show-password />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="showPwdDialog = false">取消</el-button>
      <el-button type="primary" @click="changePassword">确认修改</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Connection, Cpu, Delete, Link, Lock, Monitor, Moon, Refresh, Setting,
  Sunny, Switch, SwitchButton, User
} from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import { useSystemStatus } from '@/composables/useSystemStatus'
import type { SystemStatus } from '@/api/healthApi'
import { useAppStore } from '@/stores/appStore'
import userApi from '@/api/userApi'

const props = defineProps<{
  audience: 'student' | 'teacher' | 'admin'
}>()

const emit = defineEmits<{
  close: []
}>()

const router = useRouter()
const { user, logout } = useAuth()
const appStore = useAppStore()

const showPwdDialog = ref(false)
const pwdForm = ref({ oldPassword: '', newPassword: '', confirmPassword: '' })

const role = computed(() => (user.value?.role || '').toString().toLowerCase())
const isAdmin = computed(() => role.value === 'admin')
const canSwitchPortal = computed(() => role.value === 'teacher' || role.value === 'admin')
const isLocalAccount = computed(() => {
  const externalType = (user.value as any)?.externalType
  return !externalType || externalType === 'local'
})

const roleLabel = computed(() => {
  if (role.value === 'admin') return '管理员'
  if (role.value === 'teacher') return '教师'
  return '学生'
})

const avatarText = computed(() => {
  const name = user.value?.username || roleLabel.value
  return name.charAt(0).toUpperCase()
})

const loginMethodLabel = computed(() => {
  const externalType = (user.value as any)?.externalType
  return externalType && externalType !== 'local' ? 'SSO 登录' : '本地登录'
})

// system status
const { status, loading, startPolling } = useSystemStatus()

interface ServiceDot {
  key: string
  label: string
  icon: any
  badgeClass: string
  statusText: string
}

const serviceIcons: Record<string, any> = { gateway: Link, nacos: Setting, dify: Cpu }

const serviceList = computed<ServiceDot[]>(() => {
  const labels: Record<string, string> = { gateway: 'Gateway', nacos: 'Nacos', dify: 'Dify' }
  const keys = ['gateway', 'nacos', 'dify']

  if (loading.value && !status.value) {
    return keys.map(k => ({
      key: k,
      label: labels[k],
      icon: serviceIcons[k],
      badgeClass: 'sm-badge--loading',
      statusText: '检测中'
    }))
  }

  return keys.map(k => {
    const s = status.value
    const svc = s ? s[k as keyof SystemStatus] : undefined
    const ok = svc?.ok
    const msg = svc?.message
    return {
      key: k,
      label: labels[k],
      icon: serviceIcons[k],
      badgeClass: ok ? 'sm-badge--ok' : 'sm-badge--err',
      statusText: ok ? '正常' : (msg || '异常')
    }
  })
})

const overallOk = computed(() => {
  if (!status.value) return true
  return Object.values(status.value).every((s: any) => s.ok)
})

const statusCountText = computed(() => {
  if (!status.value) return '检测中…'
  const entries = Object.values(status.value)
  const ok = entries.filter((s: any) => s.ok).length
  const total = entries.length
  return `${ok}/${total} 正常`
})

onMounted(() => startPolling())

// theme options
const themeOptions = [
  { value: 'system' as const, label: '跟随系统', icon: Monitor },
  { value: 'light' as const, label: '浅色', icon: Sunny },
  { value: 'dark' as const, label: '深色', icon: Moon }
]

const densityOptions = [
  { value: 'comfortable' as const, label: '舒适' },
  { value: 'compact' as const, label: '紧凑' }
]

function refreshPage() {
  router.go(0)
}

function switchPortal() {
  router.push(props.audience === 'student' ? { name: 'workspace-dashboard' } : { name: 'learning-dashboard' })
  emit('close')
}

async function clearCache() {
  try {
    await ElMessageBox.confirm('将清除本地缓存并刷新页面，登录状态会保留。确定继续？', '清理缓存', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    // Keep auth tokens, clear everything else
    const token = localStorage.getItem('custom_auth_token')
    const refreshToken = localStorage.getItem('custom_refresh_token')
    const user = localStorage.getItem('custom_user')
    localStorage.clear()
    if (token) localStorage.setItem('custom_auth_token', token)
    if (refreshToken) localStorage.setItem('custom_refresh_token', refreshToken)
    if (user) localStorage.setItem('custom_user', user)
    location.reload()
  } catch { /* cancelled */ }
}

function goProfile() {
  ElMessage.info('个人资料页面即将上线')
  emit('close')
}

async function handleLogout() {
  emit('close')
  logout()
}

async function changePassword() {
  const { oldPassword, newPassword, confirmPassword } = pwdForm.value
  if (!oldPassword || !newPassword) {
    ElMessage.warning('请填写密码')
    return
  }
  if (newPassword !== confirmPassword) {
    ElMessage.warning('两次新密码不一致')
    return
  }
  try {
    await userApi.updateUser(user.value?.id || '', { password: newPassword } as any)
    ElMessage.success('密码修改成功')
    showPwdDialog.value = false
    pwdForm.value = { oldPassword: '', newPassword: '', confirmPassword: '' }
  } catch (e: any) {
    ElMessage.error(e?.response?.data?.message || '修改失败')
  }
}
</script>

<style scoped>
.sm-panel {
  display: flex;
  flex-direction: column;
}

.sm-section {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.sm-section-title {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 2px;
}

.sm-divider {
  margin: 8px 0;
}

/* ---- user ---- */
.sm-user {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px;
  border-radius: 8px;
  background: var(--panel-bg);
}

.sm-avatar {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  background: var(--topbar-accent);
  color: #fff;
  font-weight: 700;
  font-size: 15px;
  flex-shrink: 0;
}

.sm-user-info {
  display: flex;
  flex-direction: column;
}

.sm-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--text-color);
}

.sm-role {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.sm-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 8px;
}

.sm-meta-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-color-secondary);
}

/* ---- label ---- */
.sm-label {
  font-size: 12px;
  color: var(--text-color-secondary);
  margin-top: 2px;
}

/* ---- theme cards ---- */
.sm-theme-cards {
  display: flex;
  gap: 8px;
}

.sm-theme-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 8px 4px;
  border: 1px solid var(--topbar-border);
  border-radius: 8px;
  background: var(--panel-bg);
  color: var(--text-color-secondary);
  cursor: pointer;
  font-family: inherit;
  font-size: 12px;
  text-align: center;
  line-height: 1.2;
  transition: border-color 0.15s, color 0.15s;
}

.sm-theme-card span {
  display: block;
  width: 100%;
}

.sm-theme-card:hover {
  border-color: var(--topbar-accent);
}

.sm-theme-card--active {
  border-color: var(--topbar-accent);
  color: var(--topbar-accent);
  background: var(--primary-light);
}

.sm-theme-card .el-icon {
  font-size: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* ---- radio group ---- */
.sm-radio-group {
  display: flex;
  gap: 8px;
}

.sm-radio-btn {
  flex: 1;
  padding: 6px 12px;
  border: 1px solid var(--topbar-border);
  border-radius: 8px;
  background: var(--panel-bg);
  color: var(--text-color-secondary);
  cursor: pointer;
  font-family: inherit;
  font-size: 13px;
  text-align: center;
  transition: border-color 0.15s, color 0.15s;
}

.sm-radio-btn:hover {
  border-color: var(--topbar-accent);
}

.sm-radio-btn--active {
  border-color: var(--topbar-accent);
  color: var(--topbar-accent);
  background: var(--primary-light);
  font-weight: 600;
}

/* ---- hint ---- */
.sm-hint {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--placeholder-color);
  margin-top: 4px;
}

.sm-hint kbd {
  padding: 1px 5px;
  border: 1px solid var(--topbar-border);
  border-radius: 3px;
  font-size: 10px;
  font-family: inherit;
}

/* ---- actions ---- */
.sm-action {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--text-color);
  padding: 8px 10px;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  text-align: left;
}

.sm-action:hover {
  background: var(--panel-hover);
}

.sm-action--danger {
  color: var(--status-fail-color);
}

.sm-action--static {
  cursor: default;
}

.sm-action--static:hover {
  background: transparent;
}

/* ---- status panel ---- */
.sm-status-panel {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 4px;
  padding: 10px;
  border-radius: 10px;
  background: var(--panel-bg);
  border: 1px solid var(--topbar-border);
}

.sm-status-header {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color);
}

.sm-status-header-icon {
  font-size: 15px;
  color: var(--topbar-accent);
}

.sm-status-summary {
  margin-left: auto;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 10px;
  letter-spacing: 0.02em;
}

.sm-status-summary--ok {
  color: var(--status-success-color);
  background: var(--status-success-bg);
}

.sm-status-summary--err {
  color: var(--status-fail-color);
  background: var(--status-fail-bg);
}

.sm-status-rows {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.sm-status-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border-radius: 6px;
  font-size: 12px;
  color: var(--text-color);
  transition: background 0.15s ease;
}

.sm-status-row:hover {
  background: var(--panel-hover);
}

.sm-status-row-icon {
  font-size: 14px;
  color: var(--text-color-secondary);
  flex-shrink: 0;
}

.sm-status-row-name {
  font-weight: 500;
  min-width: 56px;
}

.sm-status-row-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-left: auto;
  padding: 2px 8px;
  border-radius: 10px;
  font-size: 11px;
  font-weight: 600;
}

.sm-status-row-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex-shrink: 0;
}

.sm-badge--ok {
  color: var(--status-success-color);
  background: var(--status-success-bg);
}

.sm-badge--ok .sm-status-row-dot {
  background: var(--status-success-color);
}

.sm-badge--err {
  color: var(--status-fail-color);
  background: var(--status-fail-bg);
}

.sm-badge--err .sm-status-row-dot {
  background: var(--status-fail-color);
}

.sm-badge--loading {
  color: var(--text-color-disabled);
  background: var(--fill-color);
}

.sm-badge--loading .sm-status-row-dot {
  background: var(--text-color-disabled);
  animation: sm-pulse 1.2s ease-in-out infinite;
}

@keyframes sm-pulse {
  0%, 100% { opacity: 0.35; }
  50% { opacity: 1; }
}
</style>
