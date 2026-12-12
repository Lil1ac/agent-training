// 在真实浏览器加载生产构建。考试、名册和交卷接口全部转发到验收用的 Spring 服务。
const { chromium } = require('playwright')
const assert = require('node:assert/strict')
const crypto = require('node:crypto')
const fs = require('node:fs')
const path = require('node:path')
const out = process.env.EXAM_BENCH_DIR
const fixture = JSON.parse(fs.readFileSync(path.join(out, 'verified-fixture.json'), 'utf8'))
const config = JSON.parse(fs.readFileSync(path.join(out, 'environment.json'), 'utf8'))
const dist = path.resolve(__dirname, '../../../agent-training-web/dist')

function token(id, role) {
  const encode = (value) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const now = Math.floor(Date.now() / 1000)
  const payload =
    encode({ alg: 'HS512', typ: 'JWT' }) +
    '.' +
    encode({ sub: id, username: '验收', role, type: 'access', iat: now, exp: now + 600 })
  return (
    payload + '.' + crypto.createHmac('sha512', config.secret).update(payload).digest('base64url')
  )
}

async function session(browser, id, role) {
  const page = await browser.newPage({ locale: 'zh-CN', viewport: { width: 1440, height: 960 } })
  await page.addInitScript(
    ({ id, role, jwt }) => {
      localStorage.setItem('custom_auth_token', jwt)
      localStorage.setItem('custom_user', JSON.stringify({ id, role, username: '学习平台验收' }))
    },
    { id, role, jwt: token(id, role) }
  )
  await page.route('**/*', async (route) => {
    const url = new URL(route.request().url())
    if (url.host !== 'exam.test') return route.abort()
    if (url.pathname.startsWith('/agent/api/')) {
      const api = url.pathname.slice(6)
      const root = api.split('/')[2]
      const port = {
        lab: 28491,
        task: 28481,
        users: 28486,
        auth: 28486,
        executions: 28483,
        'execution-trace': 28483
      }[root]
      if (!port) return route.fulfill({ status: 404, body: 'unknown test route' })
      const upstream = process.env.EXAM_BENCH_GATEWAY_URL
      if (upstream && upstream !== 'http://127.0.0.1:28480') throw Error('需要隔离网关地址')
      const target = upstream
        ? upstream + url.pathname + url.search
        : 'http://127.0.0.1:' + port + api + url.search
      const response = await route.fetch({ url: target })
      return route.fulfill({ response })
    }
    const file = path.resolve(dist, decodeURIComponent(url.pathname.replace(/^\/agent\//, '')))
    if (!file.startsWith(dist + path.sep)) return route.abort()
    await route.fulfill({
      path: fs.existsSync(file) && fs.statSync(file).isFile() ? file : path.join(dist, 'index.html')
    })
  })
  return page
}

async function main() {
  const browser = await chromium.launch({
    channel: 'chrome',
    args: ['--disable-background-networking']
  })
  try {
    const base = 'http://exam.test/agent/'
    const teacher = await session(browser, fixture.teacher, 'teacher')
    await teacher.goto(base + 'workspace/tests')
    await teacher.getByRole('heading', { name: '测试管理' }).waitFor()
    await teacher.getByRole('button', { name: '发布测试', exact: true }).click()
    const dialog = teacher.getByRole('dialog', { name: '发布公开测试' })
    const name = '工作流挑战 ' + Date.now()
    await dialog.getByRole('textbox').first().fill(name)
    await dialog.getByText('试题', { exact: true }).click()
    await dialog.locator('.el-select__wrapper').first().click()
    await teacher
      .getByRole('option')
      .filter({ hasText: fixture.task.replaceAll('-', '').slice(0, 8) })
      .first()
      .click()
    await teacher.keyboard.press('Escape')
    await dialog.getByRole('button', { name: '确认发布' }).click()
    await teacher.getByRole('heading', { name, exact: true }).waitFor()
    const student = await session(browser, fixture.student, 'student')
    const fresh = await session(browser, fixture.fresh, 'student')
    const badges = await Promise.all([student, fresh].map(async page => {
      await page.goto(base + 'learning/tests')
      await page.locator('article').filter({hasText:name}).getByRole('button',{name:'查看测试'}).click()
      await page.getByRole('button',{name:'参加测试'}).click()
      const badge = page.getByText(/我的参与编号\s*\d+/)
      await badge.waitFor()
      return badge.textContent()
    }))
    assert.notEqual(badges[0], badges[1])
    console.log('两个未预登记的账号通过学习目录参加了同一份新测试，各自获得唯一编号。')
    await teacher.getByText('返回测试列表', { exact: true }).click()
    await teacher
      .locator('article')
      .filter({ hasText: fixture.title })
      .getByRole('button', { name: '管理测试' })
      .click()
    await teacher.getByRole('button', { name: '查看答卷' }).click()
    await teacher.getByRole('tab', { name: '节点轨迹' }).waitFor()
    await teacher.getByRole('tab', { name: '判题', exact: true }).click()
    await teacher.getByRole('heading', { name: '用例1' }).waitFor()
    assert.equal(await teacher.getByRole('button', { name: /^确认为/ }).count(), 0)
    assert.equal(await teacher.getByRole('textbox', { name: /批改|复核/ }).count(), 0)
    await teacher.screenshot({ path: path.join(out, 'teacher-exam-evaluation.png') })
    await student.goto(base + 'learning/tests')
    await student
      .locator('article')
      .filter({ hasText: fixture.title })
      .getByRole('button', { name: '查看测试' })
      .click()
    await student.getByText('我的名次：第 1 名，15 分').waitFor()
    assert.equal(await student.getByRole('button', { name: '进入答题' }).count(), 0)
    await student.screenshot({ path: path.join(out, 'student-exam-board.png') })
    await fresh.goto(base + 'learning/tests/' + fixture.exam)
    await fresh.getByRole('button', {name:'参加测试'}).click()
    await fresh.getByRole('button', { name: '进入答题' }).click()
    await fresh.getByRole('button', { name: '完成本步' }).waitFor()
    if (process.argv.includes('--submit')) {
      await fresh.getByRole('button', {name:'完成本步'}).click()
      await fresh.getByRole('button', {name:'运行与结果'}).click()
      await fresh.locator('.param-value input, .param-value textarea').filter({visible:true}).first().fill('公开测试样例')
      const finished = fresh.waitForResponse(r => r.url().includes('/standard/execute/stream') && r.status() === 200)
      await fresh.getByRole('button', {name:'运行',exact:true}).click()
      await finished
      await fresh.getByRole('button', {name:'提交任务'}).click()
      await fresh.getByText('提交成功', {exact:true}).waitFor()
      console.log('学员在测试工作台完成步骤、运行真实工作流并提交答案。')
    }
    await fresh.getByRole('button', { name: '返回测试' }).click()
    await fresh.getByRole('heading', { name: '实时排行榜' }).waitFor()
    console.log('浏览器通过公开发布、自主参加、查看答卷、核分排行及返回测试页。')
  } finally {
    await browser.close()
  }
}
main().catch((error) => {
  console.error(error)
  process.exitCode = 1
})
