<template>
  <div class="sso-callback-page">
    <div class="sso-callback-content">
      <PlatformBrand />
      <div v-if="!error" class="sso-loading" role="status">
        <span class="sso-spinner"></span>
        <p>正在登录…</p>
      </div>
      <div v-else class="sso-error" role="alert">
        <el-icon :size="34"><Warning /></el-icon>
        <h1>登录未完成</h1>
        <p>{{ error }}</p>
        <el-button type="primary" @click="$router.push('/login')">返回登录</el-button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { Warning } from '@element-plus/icons-vue'
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import authApi from '@/api/auth'
import PlatformBrand from '@/components/layout/PlatformBrand.vue'

const router = useRouter()
document.title = '水杉登录 · Agent 学习平台'
const error = ref('')

onMounted(() => {
  const params = new URLSearchParams(window.location.search)
  const token = params.get('token')

  if (!token) {
    error.value = '缺少登录凭证'
    return
  }

  try {
    // 从 JWT payload 解析用户信息
    // JWT 格式: header.payload.signature，payload 是 base64url 编码
    const payload = parseJwtPayload(token)

    // 构造 user 对象（与 SsoLoginResponse 对齐）
    const user = {
      userId: payload.sub || '',
      username: payload.username || '',
      role: payload.role || ''
    }

    // 存入 localStorage
    authApi.loginCustomUser(token, user)

    ElMessage.success('登录成功')

    // 根据角色跳转到对应页面
    const redirectPath = (user.role === 'teacher' || user.role === 'admin')
      ? '/workspace'
      : '/learning/dashboard'
    router.replace(redirectPath)
  } catch (e: any) {
    error.value = e.message || '登录处理失败'
  }
})

/**
 * 解析 JWT payload（不解签名，只取 payload 部分做base64解码）
 */
function parseJwtPayload(token: string): Record<string, any> {
  const parts = token.split('.')
  if (parts.length !== 3) {
    throw new Error('无效的 JWT 格式')
  }
  // JWT 使用 base64url 编码，替换 - -> +, _ -> / 后解码
  let base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/')
  // 补齐 padding
  const padding = base64.length % 4
  if (padding > 0) {
    base64 += '='.repeat(4 - padding)
  }
  const jsonStr = atob(base64)
  return JSON.parse(jsonStr)
}
</script>

<style scoped>
.sso-callback-page {
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--student-shell-bg);
}

.sso-callback-content {
  display: grid;
  justify-items: center;
  gap: 24px;
  box-sizing: border-box;
  width: min(400px, calc(100vw - 36px));
  padding: 32px 24px;
  border: 1px solid var(--student-border);
  border-radius: var(--portal-radius);
  box-shadow: var(--portal-shadow);
  background: var(--student-surface);
  text-align: center;
}

.sso-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  color: var(--student-muted);
  font-family: var(--font-body);
  font-size: 0.9375rem;
}

.sso-spinner {
  width: 32px;
  height: 32px;
  border: 3px solid var(--student-border);
  border-top-color: var(--student-accent);
  border-radius: 50%;
  animation: sso-spin 0.8s linear infinite;
}

@keyframes sso-spin {
  to { transform: rotate(360deg); }
}

.sso-error h1 { margin: 0; font-size: 21px; color: var(--student-text); }
.sso-error p, .sso-loading p { margin: 0; color: var(--student-muted); line-height: 1.6; overflow-wrap: anywhere; }
.sso-error .el-button { min-height: 40px; padding-inline: 24px; margin-top: 8px; }
.sso-error {
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  color: var(--status-fail-color);
  font-family: var(--font-body);
}
</style>
