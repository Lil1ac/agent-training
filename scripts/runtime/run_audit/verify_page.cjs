// 浏览器回放同一交卷在回执前后的真实 API 响应；外围名册和任务列表使用最小夹具。
const { chromium } = require('playwright')
const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const dist = path.resolve(__dirname, '../../../agent-training-web/dist')
const results = path.resolve(process.argv[2])
const read = name => JSON.parse(fs.readFileSync(path.join(results, name), 'utf8'))
const pending = read('teacher-pending.json')
const ready = read('teacher-ready.json')

async function main() {
  assert.equal(pending.submittedRunId, ready.submittedRunId)
  assert.equal(pending.auditDelivered, false)
  assert.equal(ready.auditDelivered, true)
  const browser = await chromium.launch({channel: 'chrome', args: ['--disable-background-networking']})
  try {
    const page = await browser.newPage({viewport: {width: 1440, height: 900}, locale: 'zh-CN'})
    await page.addInitScript(() => {
      localStorage.setItem('custom_auth_token', 'isolated-browser-fixture')
      localStorage.setItem('custom_user', JSON.stringify({id: 'teacher', username: '测试教师', role: 'teacher'}))
    })
    let delivered = false
    await page.route('**/*', async route => {
      const url = new URL(route.request().url())
      if (url.host !== 'audit.test') return route.abort()
      const api = url.pathname.split('/api/')[1]
      if (api) {
        let data = []
        if (api === 'task/manage/list') data = [{id: pending.taskId, name: '审计恢复实训'}]
        if (api === 'users') data = {items: [{id: pending.userId, username: '测试学生', role: 'student'}], total: 1}
        if (api === 'lab/submissions') data = [pending]
        if (api === 'lab/submissions/' + pending.submittedRunId) data = delivered ? ready : pending
        return route.fulfill({json: {code: 200, data}})
      }
      const asset = path.resolve(dist, url.pathname.replace(/^\/agent\//, ''))
      if (!asset.startsWith(dist + path.sep)) return route.abort()
      return route.fulfill({path: fs.existsSync(asset) && fs.statSync(asset).isFile() ? asset : path.join(dist, 'index.html')})
    })
    await page.goto('http://audit.test/agent/workspace/student-task-progress')
    await page.getByRole('button', {name: '查看提交'}).click()
    await page.getByRole('tab', {name: '节点轨迹'}).click()
    await page.getByText('轨迹正在同步，落库后可回看').waitFor()
    assert.equal(await page.locator('.execution-detail-panel:visible').count(), 0)
    await page.screenshot({path: path.join(results, 'teacher-pending.png')})
    delivered = true
    await page.getByRole('button', {name: '重新加载'}).click()
    await page.locator('.execution-detail-panel:visible').waitFor()
    assert.equal(await page.locator('.edp-timeline-item').count(), 3)
    await page.screenshot({path: path.join(results, 'teacher-ready.png')})
    console.log('同一提交已验证待同步、刷新及三个节点回看', pending.submittedRunId)
  } finally { await browser.close() }
}
main().catch(error => { console.error(error); process.exitCode = 1 })
