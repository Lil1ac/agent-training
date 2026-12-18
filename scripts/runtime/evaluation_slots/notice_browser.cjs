// 加载真实构建并将收件箱、答卷请求转给本轮隔离服务。首页其他业务不参与验收。
const { chromium } = require('playwright')
const fs = require('node:fs')
const path = require('node:path')
const crypto = require('node:crypto')
const assert = require('node:assert/strict')
const dist = path.resolve(__dirname, '../../../agent-training-web/dist')
const actors = JSON.parse(fs.readFileSync(path.join(process.env.PROBE_OUTPUT, 'notice-actors.json'), 'utf8'))

async function openInbox(browser, user, role) {
  const page = await browser.newPage({ locale: 'zh-CN' })
  const encode = data => Buffer.from(JSON.stringify(data)).toString('base64url')
  const now = Math.floor(Date.now() / 1000)
  const signed = encode({ alg: 'HS512', typ: 'JWT' }) + '.' + encode({
    sub: user, username: '通知验收', role, type: 'access', iat: now, exp: now + 600,
  })
  const jwt = signed + '.' + crypto.createHmac('sha512', process.env.JWT_SECRET).update(signed).digest('base64url')
  await page.addInitScript(({ jwt, user, role }) => {
    localStorage.setItem('custom_auth_token', jwt)
    localStorage.setItem('custom_user', JSON.stringify({ id: user, role, username: '通知验收' }))
  }, { jwt, user, role })
  await page.route('**/*', async route => {
    const url = new URL(route.request().url())
    if (url.host !== 'notice.test') return route.abort()
    if (url.pathname.startsWith('/agent/api/')) {
      const api = url.pathname.slice(6)
      const port = api.startsWith('/api/lab/') ? process.env.LAB_PORT :
        api.startsWith('/api/users/me/notifications') ? process.env.USER_PORT : null
      if (!port) return route.fulfill({ status: 200, json: { code: 200, data: [] } })
      const response = await route.fetch({ url: 'http://127.0.0.1:' + port + api + url.search })
      return route.fulfill({ response })
    }
    const file = path.resolve(dist, decodeURIComponent(url.pathname.replace(/^\/agent\//, '')))
    if (!file.startsWith(dist + path.sep)) return route.abort()
    await route.fulfill({ path: fs.existsSync(file) && fs.statSync(file).isFile() ? file : path.join(dist, 'index.html') })
  })
  await page.goto('http://notice.test/agent/' + (role === 'teacher' ? 'workspace/tests' : 'learning/tests'))
  const inboxLoaded = page.waitForResponse(response => response.url().includes('/users/me/notifications?'))
  await page.getByRole('button', { name: '查看通知' }).click()
  await inboxLoaded
  return page
}

async function verify() {
  const browser = await chromium.launch({ channel: 'chrome', args: ['--disable-background-networking'] })
  try {
    const student = await openInbox(browser, actors.bob, 'student')
    await student.getByRole('button', { name: '自动评测异常' }).click()
    const paper = student.getByRole('dialog', { name: '我的答卷' })
    await paper.getByRole('status').getByText('评测异常', { exact: true }).waitFor()
    await paper.getByText(/交卷编号/).waitFor()
    const teacher = await openInbox(browser, actors.teacher, 'teacher')
    assert.equal(await teacher.getByRole('button', { name: /答卷需要复核/ }).count(), 0)
    console.log('学生可从铃铛查看异常答卷，教师无判题待办。')
  } finally {
    await browser.close()
  }
}

verify().catch(error => { console.error(error); process.exitCode = 1 })
