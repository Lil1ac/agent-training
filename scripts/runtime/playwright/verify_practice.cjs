// 运行方式见 verify_practice.py。只访问本轮回环网关，令牌由父进程经标准输入传递。
const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const { chromium } = require('playwright')
const root = path.resolve(__dirname, '../../..')
// 与独立工作流共用构建快照约定，避免在多人验收时误用正在重建的 dist。
const build = process.env.TRAINING_UI_SNAPSHOT
if (build) assert.match(build, /^resource-web-\d{8}-\d{6}$/)
const dist = build ? path.join(root, '.cache', build) : path.join(root, 'agent-training-web/dist')
if (build) assert.equal(fs.realpathSync(dist), dist)
assert.ok(fs.existsSync(path.join(dist, 'index.html')), '请先构建前端')
const { gateway, users, ids, preview } = JSON.parse(fs.readFileSync(0, 'utf8'))
const interactive = preview === 'interactive'
assert.match(gateway, /^http:\/\/127\.0\.0\.1:\d+$/)
const issues = []
const pages = []
const button = (scope, name) => scope.getByRole('button', { name, exact: true })

async function snapshot(page, name) {
  if (process.env.TRAINING_PRACTICE_PREVIEW !== '1') return
  await page.screenshot({
    path: path.join(root, 'output/oj-project/screens', name + '.png'),
    animations: 'disabled'
  })
}

async function open(browser, role, route) {
  const page = await browser.newPage({
    viewport: interactive ? null : { width: 1536, height: 926 },
    locale: 'zh-CN'
  })
  pages.push(page)
  page.setDefaultTimeout(14000)
  await page.addInitScript(
    ({ identity, origin }) => {
      if (location.origin !== origin) return
      const { role, userId, token } = identity
      localStorage.setItem('custom_user', JSON.stringify({ username: '体验账号', id: userId, userId, role }))
      localStorage.setItem('custom_auth_token', token)
    },
    { identity: users[role], origin: gateway }
  )
  await page.route('**/*', async (route) => {
    const url = new URL(route.request().url())
    if (url.origin !== gateway || !url.pathname.startsWith('/agent/')) return route.abort()
    if (url.pathname.startsWith('/agent/api/')) return route.continue()
    const file = path.resolve(dist, url.pathname.slice('/agent/'.length))
    const target =
      file.startsWith(dist + path.sep) && fs.existsSync(file) && fs.statSync(file).isFile()
        ? file
        : path.join(dist, 'index.html')
    return route.fulfill({ path: target })
  })
  page.on('pageerror', (error) => issues.push(error.message.slice(0, 160)))
  page.on('response', async (response) => {
    const url = new URL(response.url())
    if (!url.pathname.startsWith('/agent/api/')) return
    if (response.status() >= 400) issues.push([url.pathname, response.status()])
    else if (response.headers()['content-type']?.includes('application/json')) {
      const body = await response.json().catch(() => null)
      if (body?.code && body.code !== 200) issues.push([url.pathname, body.code, body.error?.message])
    }
  })
  await page.goto(gateway + '/agent/' + route)
  return page
}

async function attempt(page, expected) {
  const submit = page.locator('.practice-submit')
  // 提交先执行完整工作流再取得评测单。网络等待的预算应覆盖执行时限，失败时区分执行失败和导航问题。
  const phases = []
  const observe = (response) => {
    const endpoint = new URL(response.url()).pathname
    if (endpoint.includes('/api/lab/')) phases.push([endpoint.split('/').pop(), response.status()])
  }
  page.on('response', observe)
  await page.evaluate(() => {
    window.practiceNotices = []
    window.practiceNoticeObserver = new MutationObserver(() => {
      for (const entry of document.querySelectorAll('.el-message__content')) {
        const value = entry.textContent.trim().slice(0, 150)
        if (value && !window.practiceNotices.includes(value)) window.practiceNotices.push(value)
      }
    })
    window.practiceNoticeObserver.observe(document.body, { childList: true, subtree: true })
  })
  try {
    await submit.click()
    await button(page, '确认提交').click()
    await page.waitForURL('**/learning/submissions/*', {timeout: 70000})
  } catch (e) {
    console.error('提交阶段', phases, await page.evaluate(() => window.practiceNotices))
    throw e
  } finally {
    page.off('response', observe)
    await page.evaluate(() => window.practiceNoticeObserver?.disconnect()).catch(() => {})
  }
  const final = page.locator('h1.oj-status:is(.is-PASSED,.is-FAILED,.is-ERROR)')
  await final.waitFor({ timeout: 60000 })
  assert.ok(
    await final.evaluate((node, state) => node.classList.contains('is-' + state), expected),
    '预期 ' + expected + '，收到 ' + (await final.innerText())
  )
}

async function independentLab(browser) {
  const route='learning/problems/'+ids.A1007+'/experiment'
  const page=await open(browser,'student',route+'?node=loop')
  await page.locator('.lab-grid .vue-flow__node[data-id="loop"]').waitFor()
  await button(page,'试运行').click()
  await button(page,'运行实验').click()
  await page.getByText('实验输出',{exact:true}).waitFor()
  const raw = page.locator('.lab-run > .payload').getByText('查看原始 JSON', { exact: true })
  await raw.click()
  const payload = page.locator('.lab-run > .payload details pre')
  await payload.waitFor()
  assert.ok(JSON.parse(await payload.innerText()).answer)
  await raw.click()
  await page.locator('.case-replay > details > summary').click()
  await button(page,'下一步').click()
  await snapshot(page,'independent')

  // 同一图用三组输入走不同的退出路径。断言始终读取实际输出，不从已有文本推测是否退出。
  const samples = page.locator('#node-sample')
  // 学生尚未开始拖动时就应该能找出分支出口和下游入口。
  await samples.selectOption('if-else')
  const branch = page.locator('.lab-grid .vue-flow__node[data-id="branch"]')
  await branch.locator('.if-else-handle').nth(1).waitFor()
  const ports = await branch.locator('.vue-flow__handle').evaluateAll(items =>
    items.map(item => ({ opacity: getComputedStyle(item).opacity, title: item.getAttribute('title') }))
  )
  assert.equal(ports.length, 3)
  assert.ok(ports.every(port => port.opacity === '1' && port.title?.includes('端口')))
  assert.ok(ports.some(port => port.title.startsWith('IF ')))
  assert.ok(ports.some(port => port.title.startsWith('ELSE ')))
  assert.deepEqual(await branch.locator('.branch-rule').allTextContents(), ['question 包含 “退款”', '其他情况'])
  for (const [kind, settings] of [
    ['iteration-start', /输入列表[\s\S]*每项收集/],
    ['loop-start', /draft、done[\s\S]*逐处审校/],
    ['loop-end', /需要保留原文吗 · IF/]
  ]) {
    await samples.selectOption(kind)
    await page.locator('.lab-settings .marker-info dl').filter({hasText: settings}).waitFor()
  }
  await button(page, '试运行').click()
  const panel = page.locator('.lab-run')
  for (const [name, expected] of [
    ['保留原文', '第 1 轮 · 显式退出'],
    ['两处错字', '第 2 轮 · 满足条件退出'],
    ['五处错字', '第 4 轮 · 达到轮数上限']
  ]) {
    await button(panel, name).click()
    assert.equal(await panel.locator('input[type="checkbox"]').isChecked(), name === '保留原文')
    await button(panel, '运行实验').click()
    await page.locator('.lab-run > .payload .exit-label').filter({hasText: expected}).waitFor()
  }
  await samples.selectOption('template-transform')
  await button(page,'试运行').click()
  await button(page,'导入文件').click()
  const importer=page.getByRole('dialog',{name:'从文件提取正文'})
  await importer.getByLabel('选择待识别文件').setInputFiles({name:'notice.txt',mimeType:'text/plain',buffer:Buffer.from('回执 截止周五 12 月 18 日')})
  await importer.getByLabel('核对识别文字').waitFor()
  await button(importer,'清理中文间空格').click()
  assert.equal(await importer.getByLabel('核对识别文字').inputValue(),'回执截止周五 12 月 18 日')
  await button(importer,'恢复识别原文').click()
  assert.equal(await importer.getByLabel('核对识别文字').inputValue(),'回执 截止周五 12 月 18 日')
  await importer.getByLabel('核对识别文字').fill('回执截止周四')
  await button(importer,'填入正文').click()
  await button(page,'运行实验').click()
  await page.locator('.lab-run').getByText(/回执截止周四/).first().waitFor()
  await page.goto(gateway+'/agent/'+route+'?mode=solution')
  await button(page,'笔记').click()
  const note=page.getByPlaceholder('记录修改前后的区别')
  const saved=page.waitForResponse(r=>r.request().method()==='PUT'&&r.url().endsWith('/drafts/solution'))
  await note.fill('可编辑副本独立保存')
  await saved
  await button(page,'已同步').waitFor()
  await page.evaluate(()=>Object.keys(localStorage).filter(k=>k.startsWith('practice:draft')).forEach(k=>localStorage.removeItem(k)))
  await page.reload()
  await button(page,'笔记').click()
  assert.equal(await note.inputValue(),'可编辑副本独立保存')
  await page.goto(gateway+'/agent/learning/training/'+ids.A1004+'/experiment?from=blank')
  await button(page,'已同步').waitFor()
  await page.locator('.node-item').filter({hasText:'模板转换'}).first().click()
  await page.locator('.practice-inspector').waitFor()
  await button(page,'固定题面').click()
  await page.locator('.left-statement').waitFor()
  assert.equal(await page.locator('.practice-inspector').isVisible(),true)
  await snapshot(page,'pinned')
  console.log('独立实验、题解笔记和三栏画布浏览器验收通过')
  await page.close()
}

async function studentFlow(browser) {
  const page = await open(browser, 'student', 'learning/dashboard')
  const questions = page.locator('article.oj-question')
  await questions.nth(7).waitFor()
  await snapshot(page, 'bank')
  const search = page.getByPlaceholder('搜索题号、题目或知识点')
  await search.fill('Agent')
  assert.equal(await questions.count(), 2)
  await search.fill('')
  await button(page, '按能力').click()
  await page.locator('.oj-subject').filter({ hasText: '智能体' }).first().waitFor()
  await page.evaluate(() => document.documentElement.classList.add('dark'))
  await snapshot(page, 'dark')
  await page.evaluate(() => document.documentElement.classList.remove('dark'))
  await button(page, '读题').click()
  await page.locator('.reading-list button').filter({ hasText: 'A1007' }).click()
  await page.locator('.reading-detail h2').filter({ hasText: '文章自动审校' }).waitFor()
  await snapshot(page, 'reading')
  await button(page, '列表').click()
  const saved = page.waitForResponse(r => r.request().method() === 'PUT' && r.url().includes('/practice/favorites/'))
  await questions.filter({ hasText: 'A1005' }).locator('.oj-save').click()
  const favorite = await (await saved).json()
  assert.equal(favorite.data?.active,true,'未保存至服务器')
  await page.evaluate(() => Object.keys(localStorage).filter(key=>key.startsWith('practice:stars:')).forEach(key=>localStorage.removeItem(key)))
  await button(page, '收藏').click()
  assert.equal(await questions.count(), 1)
  await page.reload()
  await questions.nth(7).waitFor()
  await questions.filter({ hasText: 'A1005' }).locator('.oj-save[aria-pressed=true]').waitFor()
  await button(page, '收藏').click()
  assert.equal(await questions.count(), 1)
  await page.locator('article.oj-question .oj-question-link').click()
  await page.locator('h1').filter({ hasText: '城市摄影时间助手' }).waitFor()
  await snapshot(page, 'problem')
  await button(page, '初始画布').click()
  const agent = page.locator('.vue-flow__node[data-id=agent]')
  await agent.waitFor()
  const bench = page.locator('.oj-bench')
  await page.locator('.node-item.is-disabled').filter({ hasText: '本题未指定共享知识库' }).waitFor()
  assert.equal(await page.locator('.run-input-result-panel').getByText('添加参数').count(), 0)
  await button(bench, '运行全部').click()
  const test = page.locator('.el-drawer').filter({ hasText: '公开样例试评' })
  await test.locator('article span.oj-status').nth(2).waitFor()
  assert.equal(await test.locator('article span.oj-status.is-FAILED').count(), 1)
  await snapshot(page, 'samples')
  await test.getByText('在画布上调试').nth(1).click()
  await test.waitFor({ state: 'hidden' })
  await attempt(page, 'FAILED')
  await snapshot(page, 'partial')
  await page.getByRole('link', { name: '继续作答' }).click()
  await agent.waitFor()
  await agent.click()
  await page.locator('.practice-inspector').waitFor()
  await page.locator('.practice-inspector .el-loading-mask').first().waitFor({ state: 'hidden' })
  await snapshot(page, 'agent')
  const tool = page.locator('.tool-list button').filter({ hasText: '日落时间' })
  await tool.dragTo(agent)
  await agent.getByText(/日落时间/).waitFor()
  await snapshot(page, 'authorized')
  await attempt(page, 'PASSED')
  await button(page, '对比上次').click()
  await button(page, '收起对比').waitFor()
  await snapshot(page, 'report')
  await button(page, '恢复此版画布').click()
  await page.locator('.el-message-box .el-button--primary').click()
  // 恢复后等作答编辑器完成草稿读取，走学生界面的导航，避免与旧图回放或地址重定向竞争。
  await page.waitForURL(url => url.pathname.endsWith('/' + ids.A1005 + '/experiment') &&
    url.searchParams.get('from') === 'starter')
  await page.locator('.draft-state').filter({hasText:'已同步'}).waitFor()
  await agent.getByText(/日落时间/).waitFor()
  await button(page, '返回题面').click()
  await page.getByRole('link', { name: '返回题库', exact: true }).click()
  await page.getByRole('link', { name: '排行榜', exact: true }).first().click()
  await page.locator('.oj-rank.mine').waitFor()
  await page.getByRole('link', { name: '能力分析', exact: true }).first().click()
  await page.locator('.oj-skill').first().waitFor()
  await page.goto(gateway + '/agent/learning/problems/' + ids.A1007)
  // 模拟学生在慢网络下立即选第二个样例。保持草稿请求挂起，核对它尚未允许填入。
  let sampleLockedWhileLoading = false
  await page.route(
    (url) => url.pathname.endsWith('/lab/experiment/workflow') && url.searchParams.get('taskId') === ids.A1007,
    async (pending) => {
      try {
        // 任务进度未返回前不挂载可编辑区，不能展示或写入别的起点。
        await page.locator('.workflow-workbench-layout .loading-prepare').waitFor()
        sampleLockedWhileLoading = !(await button(bench, '两处').count()) && !(await page.locator('.workflow-canvas .vue-flow__node').count())
      } finally {
        await pending.fallback()
      }
    },
    { times: 1 }
  )
  await button(page, '初始画布').click()
  const runLoop = async (reason, imageName, twoRounds) => {
    await button(bench, '两处').click()
    const input = page.locator('.run-input-result-panel .param-value textarea').first()
    await input.waitFor()
    assert.equal(sampleLockedWhileLoading, true, '草稿加载时不能先行填入样例')
    assert.equal(await input.inputValue(), (await bench.locator('.oj-input-preview span').innerText()).trim())
    assert.match(await input.inputValue(), /在接再厉/)
    const stream = page.waitForResponse((response) =>
      new URL(response.url()).pathname.endsWith('/experiment/execute/stream')
    )
    await input.press('Control+Enter')
    assert.equal(await (await stream).finished(), null)
    await button(page, '逐步看').click()
    const walk = page.locator('.walk')
    await walk.waitFor()
    await button(page, '下一步').click()
    await walk.locator('section h3').filter({ hasText: '循环第 1 轮' }).waitFor()
    if (twoRounds) {
      await walk.locator('nav button').filter({ hasText: '循环第 2 轮' }).first().click()
      await walk.locator('section h3').filter({ hasText: '循环第 2 轮' }).waitFor()
    }
    await walk.locator('nav button').filter({ hasText: '循环结果' }).click()
    await walk.locator('section').getByText(reason, { exact: true }).first().waitFor()
    await snapshot(page, imageName)
    await page.keyboard.press('Escape')
    await walk.waitFor({ state: 'hidden' })
  }
  await runLoop('达到轮数上限', 'limit', false)
  await page.locator('.vue-flow__node[data-id=review]').click({ position: { x: 30, y: 23 } })
  await page.locator('.practice-inspector').waitFor()
  const loop = page.locator('.loop-config')
  await loop.getByRole('button', { name: '添加条件' }).click()
  const condition = loop.locator('.condition-row')
  await condition.locator('.el-select').first().click()
  await page.getByRole('option', { name: 'done', exact: true }).click()
  await loop.locator('.el-input-number input').fill('3')
  await loop.locator('.el-input-number input').press('Tab')
  await loop
    .locator('.explanation')
    .getByText(/done 等于 真.*最多 3 轮/)
    .waitFor()
  const stripTitle = page.locator('.exec-strip__title')
  await stripTitle.filter({ hasText: '画布已修改' }).waitFor()
  await snapshot(page, 'loop')
  await runLoop('满足退出条件', 'replay', true)
  assert.equal(await stripTitle.innerText(), '执行流')
  await attempt(page, 'PASSED')
  assert.match(await page.locator('h1.oj-status').innerText(), /100/)
  await snapshot(page, 'loop-result')
  await blankCanvas(page)
  await page.goto(gateway + '/agent/learning/dashboard')
  await questions.nth(7).waitFor()
  await page.setViewportSize({ width: 390, height: 844 })
  await snapshot(page, 'mobile')
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1))
  console.log('student browser passed')
}

async function blankCanvas(page) {
  await page.goto(gateway + '/agent/learning/problems/' + ids.A1005)
  await button(page, '自主搭建').click()
  const nodes = page.locator('.workflow-canvas .vue-flow__node')
  await nodes.first().waitFor()
  await page.getByText('已同步', { exact: true }).waitFor()
  assert.equal(await nodes.count(), 1)
  const canvas = page.locator('.workflow-canvas')
  const rect = await canvas.boundingBox()
  const start = nodes.first()
  const source = start.locator('.custom-source-handle')
  const startPoint = await source.boundingBox()
  const x = Math.min(rect.width - 245, startPoint.x + 65 - rect.x)
  const y = Math.min(rect.height - 180, startPoint.y + 95 - rect.y)
  const template = page.locator('.node-item').filter({ hasText: '模板转换' })
  await template.dragTo(canvas, { targetPosition: { x, y } })
  await nodes.nth(1).waitFor()
  const target = nodes.nth(1).locator('.custom-target-handle')
  await source.dragTo(target)
  await page.locator('.workflow-canvas .vue-flow__edge').first().waitFor()
  await snapshot(page, 'blank')
  await button(page, '撤销').click()
  await page.locator('.workflow-canvas .vue-flow__edge').first().waitFor({ state: 'hidden' })
  assert.equal(await nodes.count(), 2, '撤销连接时不应删除节点')
  await button(page, '重做').click()
  await page.locator('.workflow-canvas .vue-flow__edge').first().waitFor()
  await page.getByText('已同步', { exact: true }).waitFor()
  // 模拟草稿读取慢于通用工作流，确认用户不会先看到三节点的初始图。
  let noStaleCanvas = false
  await page.route((url) => url.pathname.endsWith('/' + ids.A1005 + '/drafts/blank'), async (pending) => {
    try {
      await page.locator('.workflow-workbench-layout .loading-prepare').waitFor()
      noStaleCanvas = (await nodes.count()) === 0
    } finally {
      await pending.fallback()
    }
  }, { times: 1 })
  await page.reload()
  await nodes.nth(1).waitFor()
  await page.locator('.workflow-canvas .vue-flow__edge').first().waitFor()
  assert.equal(noStaleCanvas, true, '草稿读取时不应展示其他起点的画布')
  assert.equal(await nodes.count(), 2)
  await button(page, '自主搭建').click()
  await page.getByText('切换到初始画布', { exact: true }).click()
  await page
    .locator('.vue-flow__node[data-id=agent]')
    .getByText(/日落时间/)
    .waitFor()
  assert.equal(await nodes.count(), 3)
  const plus = page.locator('[data-insert-edge="start-agent"]')
  await plus.waitFor()
  await template.dragTo(plus)
  await nodes.nth(3).waitFor()
  await page.locator('.workflow-canvas .vue-flow__edge').nth(2).waitFor()
  await page.getByText('已同步', { exact: true }).waitFor()
  await snapshot(page, 'insert')
  await button(page, '撤销').click()
  await nodes.nth(3).waitFor({ state: 'hidden' })
  assert.equal(await page.locator('.workflow-canvas .vue-flow__edge').count(), 2)
  await plus.click()
  await page.locator('.insert-options button').filter({ hasText: '工具调用' }).click()
  await nodes.nth(3).waitFor()
  await page.locator('.workflow-canvas .vue-flow__edge').nth(2).waitFor()
  await button(page, '撤销').click()
  await nodes.nth(3).waitFor({ state: 'hidden' })
  await page.locator('.vue-flow__node[data-id=end]').click()
  const endField = page.locator('.practice-inspector .variable-input-wrapper').first()
  await endField.getByText('text', { exact: true }).waitFor()
  const question = page
    .locator('.vue-flow__node[data-id=start] .output-fields')
    .getByText('question', { exact: true })
  await question.dragTo(endField)
  await endField.getByText('question', { exact: true }).waitFor()
  await page.getByText('已同步', { exact: true }).waitFor()
  await snapshot(page, 'fields')
  await button(page, '撤销').click()
  await page.locator('.vue-flow__node[data-id=end]').click()
  await endField.getByText('text', { exact: true }).waitFor()
}

// 在临时题库里测试教师批量出题。只生成草稿，避免改变后续学生榜单与题目数量。
async function batchGrading(browser) {
  const page = await open(browser, 'teacher', 'workspace/problems')
  await page.locator('.manage-row').nth(7).waitFor()
  await button(page, '自定义题目').click()
  await button(page, '创建并编辑').click()
  const cases = page.locator('.generic-case')
  await cases.nth(1).waitFor()
  const dialog = page.locator('.el-dialog').filter({ has: page.locator('.batch-body') })
  const capture = async (name) => {
    if (process.env.TRAINING_BATCH_PREVIEW === '1') {
      await page.screenshot({ path: path.join(root, 'output/playwright/practice-batch', name + '.png'), animations: 'disabled' })
    }
  }
  await button(page, '批量生成规则').click()
  await dialog.getByText('替换全部', { exact: true }).click()
  await button(dialog, '粘贴表格').click()
  await dialog.getByLabel('表格数据').fill('春天来了。\t春天来了。\n请查收第二份文件。\n第三行保留标点！')
  await button(dialog, '导入到表格').click()
  await button(dialog, '用参考图补全空白答案').click()
  await dialog.getByText('用参考图补全空白答案', { exact: true }).waitFor()
  assert.equal(await dialog.getByLabel('第 3 行期望答案').inputValue(), '第三行保留标点！')
  await button(dialog, '预览规则').click()
  await dialog.getByText('请至少勾选一行作为公开样例').waitFor()
  await dialog.locator('tbody tr').first().locator('.el-checkbox').click()
  await capture('generate')
  await button(dialog, '预览规则').click()
  await dialog.getByText('3 个用例 · 3 条检查项').waitFor()
  await capture('preview')
  await button(dialog, '确认替换用例').click()
  await cases.nth(2).waitFor()
  await button(page, '试评全部用例').click()
  await page.locator('.practice-settings li').nth(2).waitFor()
  assert.equal(await page.locator('.practice-settings li').filter({ hasText: '通过' }).count(), 3)
  await button(page, '保存草稿').click()
  await page.getByText('草稿已保存，发布后对学生生效', { exact: true }).waitFor()
  await page.reload()
  await cases.nth(2).waitFor()
  await cases.nth(2).locator('.generic-case__summary').click()
  await cases.nth(2).getByLabel('检查项名称').waitFor()
  assert.equal(await cases.nth(2).getByLabel('检查项名称').inputValue(), '文本相等')
  await button(page, '查看学生题面').click()
  const paper = page.locator('.el-drawer').filter({ hasText: '学生题面预览' })
  await paper.locator('.oj-example').waitFor()
  assert.equal(await paper.locator('.oj-example').count(), 1)
  assert.doesNotMatch(await paper.innerText(), /第二份文件|第三行/)
  await page.keyboard.press('Escape')
  await paper.waitFor({ state: 'hidden' })
  async function append(mode, text) {
    await button(page, '批量生成规则').click()
    await dialog.getByText(mode, { exact: true }).click()
    await button(dialog, '粘贴表格').click()
    await dialog.getByLabel('表格数据').fill(text)
    await button(dialog, '导入到表格').click()
  }
  await append('JSON 相等', '{"b":2,"a":1}\t{"a":1,"b":2}')
  await button(dialog, '预览规则').click()
  await button(dialog, '应用到草稿').click()
  await append('语义评审', '杭州\t杭州\n上海\t南京')
  await dialog.getByLabel('共用评审标准').fill('按参考答案核对地点')
  await button(dialog, '预览规则').click()
  await button(dialog, '应用到草稿').click()
  await page.getByRole('combobox', { name: '通用判题评分模型' }).click()
  await page.getByRole('option', { name: /ecnu-plus/ }).first().click()
  await button(page, '试评全部用例').click()
  const results = page.locator('.practice-settings li')
  await results.nth(5).waitFor()
  assert.match(await results.nth(3).innerText(), /通过/)
  assert.match(await results.nth(4).innerText(), /通过/)
  assert.match(await results.nth(5).innerText(), /不符合要求/)
  await button(page, '保存草稿').click()
  await page.getByText('草稿已保存，发布后对学生生效', { exact: true }).waitFor()
  await page.reload()
  await cases.nth(5).waitFor()
  await append('关键词', '苏州一日游\t晴|拙政园|07:30\t小雨\n杭州一日游\t小雨|博物馆|09:00\t晴')
  await page.locator('html').evaluate((root) => root.classList.add('dark'))
  await capture('keywords')
  await button(dialog, '预览规则').click()
  await dialog.getByText('2 个用例 · 8 条检查项').waitFor()
  await button(dialog, '应用到草稿').click()
  await cases.nth(7).waitFor()
  assert.match(await cases.first().innerText(), /春天来了/)
  await cases.nth(7).locator('.generic-case__summary').click()
  assert.equal(await cases.nth(7).locator('.rule').count(), 4)
  await page.close()
  console.log('batch grading browser passed')
}

async function teacherFlow(browser) {
  const page = await open(browser, 'teacher', 'workspace/problems')
  await page.locator('.manage-row').nth(7).waitFor()
  await snapshot(page, 'manage')
  const row = page.locator('.manage-row').filter({ hasText: 'A1005' })
  await button(row, '提交统计').click()
  const stats = page.locator('.statistics')
  await stats.locator('.item').nth(1).waitFor()
  await snapshot(page, 'statistics')
  const csvFile = page.waitForEvent('download')
  await button(stats, '导出 CSV').click()
  const download = await csvFile
  assert.match(download.suggestedFilename(), /^A1005-.*-提交记录\.csv$/)
  const csv = fs.readFileSync(await download.path(), 'utf8')
  assert.match(csv, /题号.*通过用例/)
  assert.equal(csv.trim().split('\r\n').length, 4)
  // 起始图缺少日落查询，三个日落用例失败。按服务端整数得分核对 CSV 和逐例统计。
  assert.match(csv, /"62","5","8"/)
  await download.delete()
  await button(stats, '用例通过率').click()
  await stats.locator('.case-stat').nth(7).waitFor()
  assert.equal(await stats.locator('.case-stat').filter({ hasText: '2 / 3' }).count(), 3)
  await snapshot(page, 'case-stats')
  await button(stats, '按提交者').click()
  await stats.locator('.item').first().click()
  await page.locator('.submission-tabs').waitFor()
  await snapshot(page, 'evidence')
  await page.goto(gateway + '/agent/workspace/problems')
  await button(page, '题目模板').click()
  const templates = page.locator('.examples article')
  await templates.nth(7).waitFor()
  await snapshot(page, 'templates')
  await page.getByRole('button',{name:/进阶与实践/}).click()
  assert.equal(await templates.count(),4)
  await button(templates.filter({hasText:'X2003'}), '创建草稿').click()
  const knowledge = page.getByRole('dialog',{name:'研习室手册检索与引用'})
  await button(knowledge,'新建共享库并导入手册').click()
  await knowledge.getByText(/手册已可检索/).waitFor({timeout:45000})
  await snapshot(page,'shared-index')
  await button(knowledge,'取消').click()
  await page.getByRole('button',{name:/基础题 ·/}).click()
  await button(templates.filter({ hasText: 'A1007' }), '创建草稿').click()
  await button(page, '创建并编辑').click()
  await page.locator('.practice-settings').waitFor()
  await page.locator('.generic-case').nth(4).waitFor()
  await page.locator('.practice-settings .el-form-item input').first().waitFor()
  await snapshot(page, 'settings')
  await button(page, '查看学生题面').click()
  const paper = page.locator('.el-drawer').filter({ hasText: '学生题面预览' })
  await paper.locator('.oj-example').nth(1).waitFor()
  assert.equal(await paper.locator('.oj-example').count(), 2)
  await snapshot(page, 'teacher-preview')
  await page.keyboard.press('Escape')
  await paper.waitFor({ state: 'hidden' })
  // 用不同名称编辑同一节点，刷新后确认两张图没有串写。
  await button(page, '编辑教师参考图').click()
  const editor = page.locator('.template-canvas')
  const node = editor.locator('.vue-flow__node[data-id=start]')
  async function rename(label) {
    await node.click()
    const panel = page.locator('.template-property')
    await panel.getByRole('tab', { name: '基础信息' }).click()
    const name = panel.getByPlaceholder('节点名称')
    await name.fill(label)
    await name.press('Tab')
  }
  await rename('仅供教师使用')
  await page.locator('.template-toolbar').getByText('学生起始图', { exact: true }).click()
  await node.getByText('用户输入', { exact: true }).first().waitFor()
  await rename('学生原稿输入')
  await page.locator('.template-expanded').waitFor()
  assert.ok((await editor.boundingBox()).width > 800)
  await snapshot(page, 'teacher-canvas')
  await button(page, '退出全屏').click()
  await node.getByText('学生原稿输入', { exact: true }).waitFor()
  await button(page, '全屏编辑').click()
  await page.locator('.template-expanded').waitFor()
  await button(page, '保存模板').click()
  await page.getByText('模板已保存，可直接进入下一步', { exact: true }).waitFor()
  await page.reload()
  await button(page, '编辑教师参考图').click()
  await node.getByText('仅供教师使用', { exact: true }).waitFor()
  await page.locator('.template-toolbar').getByText('学生起始图', { exact: true }).click()
  await node.getByText('学生原稿输入', { exact: true }).waitFor()
  await button(page, '返回试评').click()
  await button(page, '试评学生起始图').click()
  await page.locator('.practice-settings li').nth(4).waitFor()
  assert.ok((await page.locator('.practice-settings li').filter({ hasText: '不符合要求' }).count()) > 0)
  await button(page, '试评全部用例').click()
  await page.locator('.practice-settings li').nth(4).waitFor()
  assert.equal(await page.locator('.practice-settings li').filter({ hasText: '通过' }).count(), 5)
  const code = page.locator('.practice-settings .el-form-item').first().locator('input')
  await code.fill('B2007')
  await button(page, '保存草稿').click()
  await page.getByText('草稿已保存，发布后对学生生效', { exact: true }).waitFor()
  await button(page, '发布任务').click()
  await page.getByText('发布成功', { exact: true }).first().waitFor()
  await page.goto(gateway + '/agent/workspace/problems')
  const published = page.locator('.manage-row').filter({ hasText: 'B2007' })
  const reader = await open(browser, 'student', 'learning/problems')
  const studentQuestion = reader.locator('article.oj-question').filter({ hasText: 'B2007' })
  await studentQuestion.locator('.oj-question-link').click()
  await button(reader, '初始画布').click()
  await reader.locator('.vue-flow__node[data-id=start]').getByText('学生原稿输入', { exact: true }).waitFor()
  assert.equal(await reader.getByText('仅供教师使用', { exact: true }).count(), 0)
  await reader.goto(gateway + '/agent/learning/problems')
  await studentQuestion.waitFor()
  await button(published, '下架').click()
  await button(page.locator('.el-message-box'), '下架题目').click()
  await button(published, '发布').waitFor()
  await reader.reload()
  await reader.locator('article.oj-question').filter({ hasText: 'A1007' }).waitFor()
  assert.equal(await reader.locator('article.oj-question').filter({ hasText: 'B2007' }).count(), 0)
  await button(page, '题目模板').click()
  await button(page, '批量创建草稿').click()
  await button(page, '仅无需模型').click()
  await button(page, '创建 3 份草稿').click()
  await page.locator('.manage-row').filter({ hasText: 'A1004-2' }).waitFor()
  for (const code of ['A1003-2', 'A1004-2', 'A1007-2']) {
    await page.locator('.manage-row').filter({ hasText: code }).getByText('草稿', { exact: true }).waitFor()
  }
  await reader.reload()
  await reader.locator('article.oj-question').nth(7).waitFor()
  const visibleCodes = await reader.locator('article.oj-question .oj-id').allTextContents()
  assert.deepEqual(visibleCodes.map((code) => code.trim()).sort(), Object.keys(ids).sort())
  await button(page.locator('.manage-row').filter({ hasText: 'B2007' }), '复制').click()
  const duplicate = page.locator('.el-dialog').filter({ hasText: '复制题目' })
  assert.equal(await duplicate.locator('input').first().inputValue(), 'B2007-2')
  await button(duplicate, '创建并编辑').click()
  await page.locator('.generic-case').nth(4).waitFor()
  assert.equal(await page.locator('.practice-settings .el-form-item input').first().inputValue(), 'B2007-2')
  // 复制后的题目沿用循环参考图，新行只约束实际调用工具，不指定工具名或次数。
  await button(page, '批量生成规则').click()
  const batch = page.locator('.el-dialog').filter({ has: page.locator('.batch-body') })
  await batch.getByRole('combobox', { name: '批量执行要求' }).click()
  await page.getByRole('option', { name: '至少调用一次工具' }).click()
  await batch.locator('tbody textarea').first().fill('我己经到校。')
  await batch.getByLabel('第 1 行期望答案').fill('我已经到校。')
  await button(batch, '预览规则').click()
  await button(batch, '应用到草稿').click()
  await button(page, '试评全部用例').click()
  const appended = page.locator('.practice-settings li').nth(5)
  await appended.waitFor()
  assert.match(await appended.innerText(), /通过/)
  await button(page, '编辑教师参考图').click()
  await editor.locator('.vue-flow__node[data-id=start]').getByText('仅供教师使用', { exact: true }).waitFor()
  console.log('teacher browser passed')
}

// 两个独立浏览器上下文分别登录，使用同一套真实服务。最后关闭的窗口负责结束预览。
async function aiGrading(browser) {
  const page = await open(browser, 'teacher', 'workspace/problems')
  const calls = { generate: 0, trial: 0, publish: 0 }
  page.on('request', req => {
    if (req.method() !== 'POST') return
    const route = new URL(req.url()).pathname
    if (route.endsWith('/task/manage/practice/jobs')) calls.generate++
    if (route.includes('/generic-grading/') && route.endsWith('/preview')) calls.trial++
    if (route.endsWith('/publish')) calls.publish++
  })
  const capture = async name => {
    if (process.env.TRAINING_BATCH_PREVIEW === '1') {
      await page.screenshot({ path: path.join(root, 'output/playwright/practice-batch', name + '.png'), animations: 'disabled' })
    }
  }
  await button(page, 'AI 出题').click()
  const dialog = page.getByRole('dialog', { name: 'AI 出题' })
  const generate = button(dialog, '生成并试评')
  assert.ok(await generate.isDisabled())
  await dialog.getByLabel('出题需求').fill('出一道用条件分支按关键词给图书馆咨询分流的题，续借或借期交给借阅组，其他咨询转人工。')
  await capture('ai-create')
  await generate.click()
  const rows = page.locator('.practice-settings li')
  await rows.nth(2).waitFor({ timeout: 30000 }).catch(async error => {
    await capture('ai-error')
    throw error
  })
  assert.equal(await rows.filter({ hasText: '通过' }).count(), 3)
  assert.equal(await rows.filter({ hasText: '隐藏' }).count(), 2)
  await rows.nth(1).locator('summary').click()
  assert.match(await rows.nth(1).innerText(), /请问借期有几天？/)
  assert.match(await rows.nth(1).innerText(), /实际输出.*借阅组/)
  await capture('ai-review')
  await button(page, '编辑教师参考图').click()
  await page.locator('.template-canvas .vue-flow__node[data-id=start]').waitFor()
  await button(page, '返回试评').click()
  await rows.nth(2).waitFor()
  const student = await open(browser, 'student', 'learning/problems')
  const questions = student.locator('article.oj-question')
  await questions.nth(7).waitFor()
  const generated = questions.filter({ hasText: '图书馆咨询分流' })
  assert.equal(await generated.count(), 0)
  await button(page, '发布任务').click()
  const review = page.locator('.el-message-box').filter({ hasText: '审核 AI 题目' })
  await button(review, '返回检查').click()
  await review.waitFor({ state: 'hidden' })
  assert.deepEqual(calls, { generate: 1, trial: 0, publish: 0 })
  await button(page, '发布任务').click()
  await button(review, '确认发布').click()
  await page.getByText('发布成功', { exact: true }).first().waitFor()
  await page.reload()
  await page.locator('.generic-case').nth(2).waitFor()
  await rows.nth(2).waitFor()
  assert.deepEqual(calls, { generate: 1, trial: 0, publish: 1 })
  await student.reload()
  await generated.locator('.oj-question-link').click()
  await student.locator('.oj-example').first().waitFor()
  assert.equal(await student.locator('.oj-example').count(), 1)
  const paper = await student.locator('body').innerText()
  assert.match(paper, /我的书可以续借吗？/)
  assert.doesNotMatch(paper, /请问借期有几天？|阅览室几点开门？/)
  console.log('AI 出题验收通过，1 条公开、2 条隐藏，参考图自动试评 3/3，教师确认后发布')

  // 真实执行智能体的两次工具调用和语义评审，模型服务使用本机替身。
  await page.goto(gateway + '/agent/workspace/problems')
  await button(page, 'AI 出题').click()
  await dialog.getByLabel('出题需求').fill('出一道旅行规划题。按天气查询推荐场馆和开放时间，模拟错误时间。')
  await generate.click()
  await rows.nth(2).waitFor({ timeout: 30000 })
  assert.match(await rows.nth(0).innerText(), /通过/)
  assert.match(await rows.nth(1).innerText(), /不符合要求/)
  assert.match(await rows.nth(1).innerText(), /09:30/)
  assert.match(await rows.nth(1).innerText(), /实际输出.*09:00/)
  assert.match(await rows.nth(2).innerText(), /通过/)
  await capture('ai-correction')
  const wrong = page.locator('.generic-case').nth(1)
  await wrong.locator('.generic-case__summary').click()
  const expectedTime = wrong.getByLabel('应包含的文本', { exact: true }).nth(2)
  assert.equal(await expectedTime.inputValue(), '09:30')
  await expectedTime.fill('09:00')
  await rows.first().waitFor({ state: 'detached' })
  await button(page, '试评全部用例').click()
  await rows.nth(2).waitFor({ timeout: 30000 })
  assert.equal(await rows.filter({ hasText: '通过' }).count(), 3)
  assert.deepEqual(calls, { generate: 2, trial: 3, publish: 1 })
  console.log('AI 旅行题发现错误的开放时间，教师修正后试评 3/3，题目仍为草稿')

  await page.goto(gateway + '/agent/workspace/problems')
  await button(page, 'AI 出题').click()
  await dialog.getByLabel('出题需求').fill('出 8 道练习题')
  await dialog.getByText(/一次可出 1 至 5 题/).waitFor()
  assert.equal(await generate.isDisabled(), true)
  await dialog.getByLabel('出题需求').fill('批量环境验收，出两道题，一道查库存，一道预约会议室。')
  assert.equal(await dialog.getByRole('spinbutton', { name: '题目数量' }).inputValue(), '2')
  await generate.click()
  const queue = page.locator('section.queue')
  await queue.getByText(/第 2 \/ 2 题/).first().waitFor()
  await page.reload()
  const inventory = queue.locator('.queue-item').filter({ hasText: '馆藏批量验收' })
  await inventory.getByText('试评通过', { exact: true }).waitFor({ timeout: 40000 })
  const room = queue.locator('.queue-item').filter({ hasText: '会议室批量验收' })
  await room.getByText('试评通过', { exact: true }).waitFor({ timeout: 40000 })
  await capture('batch-queue')
  await button(inventory, '审核题目').click()
  await rows.nth(3).waitFor()
  await page.locator('.probe-report summary').click()
  assert.match(await page.locator('.probe-report').innerText(), /始终用首例参数查询/)
  await capture('probes')
  const first = page.locator('.generic-case').first()
  await first.locator('.generic-case__summary').click()
  await button(first, '编辑模拟环境').click()
  const edit = page.getByRole('dialog', { name: '编辑用例环境' })
  await edit.getByLabel('可借数量1').fill('9')
  await button(edit, '预览结果').click()
  await edit.getByText('《海风》可借9本，位于一楼。').waitFor()
  await capture('edit-environment')
  await button(edit, '应用修改').click()
  await first.getByText(/环境推导答案.*9本/).waitFor()
  await button(page, '模拟环境').click()
  const create = page.getByRole('dialog', { name: '生成模拟环境用例' })
  await button(create, '预览结果').click()
  await create.getByText('环境推导结果 · 4 个用例').waitFor()
  await capture('new-environment')
  await button(create, '添加用例').click()
  await page.locator('.generic-case').nth(7).waitFor()
  assert.deepEqual(calls, { generate: 3, trial: 3, publish: 1 })
  console.log('批量生成两道题、刷新后继续、错误解法报告、调整单例及追加环境变体通过')
}

async function previewWorkspace(browser) {
  const teacher = await open(browser, 'teacher', 'workspace/problems')
  await teacher.locator('.manage-row').nth(7).waitFor()
  const student = await open(browser, 'student', 'learning/problems')
  await student.locator('article.oj-question').nth(7).waitFor()
  console.log('已打开学生题库和教师题库管理，两个窗口可独立操作。')
  const closed = [teacher, student].map(
    (page) =>
      new Promise((resolve) => {
        if (page.isClosed()) resolve()
        else page.once('close', resolve)
      })
  )
  if (!interactive) {
    assert.deepEqual(issues, [])
    await teacher.close()
    assert.equal(student.isClosed(), false)
    await student.close()
  }
  await Promise.all(closed)
}

async function main() {
  const browser = await chromium.launch({
    channel: 'chrome',
    headless: !interactive,
    args: ['--disable-background-networking']
  })
  try {
    if (preview) return await previewWorkspace(browser)
    // 每一段都有自己的登录上下文，完成后立即释放页面，避免六个服务与多个渲染进程同时驻留。
    for (const scenario of [batchGrading, studentFlow, teacherFlow, independentLab, aiGrading]) {
      await scenario(browser)
      for (const page of pages.splice(0)) {
        if (!page.isClosed()) await page.context().close()
      }
    }
    assert.deepEqual(issues, [])
  } catch (error) {
    console.error('browser issues', issues)
    for (const [index, page] of pages.entries()) await snapshot(page, 'error' + index).catch(() => {})
    throw error
  } finally {
    await browser.close()
  }
}
main().catch((error) => {
  console.error(error.stack)
  process.exitCode = 1
})
