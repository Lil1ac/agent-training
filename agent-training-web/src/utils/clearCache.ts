import { ElMessageBox } from 'element-plus'

// 设置和命令面板共用确认流程。输入搜索词后按回车不能直接丢弃尚未同步的草稿。
export async function confirmClearCache() {
  try {
    await ElMessageBox.confirm('将清除本地偏好、最近访问和未同步的草稿，保留登录状态。页面随后会刷新。', '清理本地缓存', {
      confirmButtonText: '确认清理',
      cancelButtonText: '取消',
      type: 'warning',
      autofocus: false
    })
  } catch {
    return
  }

  const sessionKeys = new Set(['custom_auth_token', 'custom_refresh_token', 'custom_user'])
  for (const key of Object.keys(localStorage)) {
    if (!sessionKeys.has(key)) localStorage.removeItem(key)
  }
  location.reload()
}
