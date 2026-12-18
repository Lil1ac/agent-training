// 把本地构建资源交给浏览器，只把真实 API 发到本轮隔离网关。测试账号和运行结果不落盘。
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const { chromium } = require('playwright')

const root = path.resolve(__dirname, '../../..')
// 同一工作区有其他前端构建时，可固定一份本地构建快照，避免新旧 HTML 与分块混用。
const snapshot = process.env.TRAINING_UI_SNAPSHOT
if (snapshot) assert.match(snapshot, /^resource-web-\d{8}-\d{6}$/)
const dist = snapshot ? path.join(root, '.cache', snapshot) : path.join(root, 'agent-training-web/dist')
if (snapshot) assert.equal(fs.realpathSync(dist), dist)
const { gateway, users, offline, extensions, toolsOnly, document: sample, attachments } = JSON.parse(fs.readFileSync(0, 'utf8'))
assert.match(gateway, /^http:\/\/127\.0\.0\.1:\d+$/)
const failures = []

// 仅在显式开启时保留合成练习的局部截图，不截取账号栏或请求信息。
async function preview(locator, name) {
  if (process.env.TRAINING_UI_PREVIEW !== '1') return
  await locator.screenshot({ path: path.join(root, '.cache/native-preview', name + '.png'), animations: 'disabled' })
}

async function open(browser, role, route) {
  const page = await browser.newPage({ viewport: { width: 1590, height: 975 }, locale: 'zh-CN' })
  page.setDefaultTimeout(15000)
  await page.addInitScript(({ identity, origin }) => {
    if (location.origin !== origin) return
    const { role, userId, token } = identity
    localStorage.setItem('custom_user', JSON.stringify({ username: 'fixture', id: userId, userId, role }))
    localStorage.setItem('custom_auth_token', token)
  }, { identity: users[role], origin: gateway })
  await page.route('**/*', async request => {
    const url = new URL(request.request().url())
    if (url.origin !== gateway) return request.abort()
    if (url.pathname.startsWith('/agent/api/')) return request.continue()
    if (!url.pathname.startsWith('/agent/')) return request.abort()
    const file = path.resolve(dist, url.pathname.slice('/agent/'.length))
    const target = file.startsWith(dist + path.sep) && fs.existsSync(file) && fs.statSync(file).isFile()
      ? file : path.join(dist, 'index.html')
    return request.fulfill({ path: target })
  })
  page.on('pageerror', error => failures.push(error.name))
  page.on('response', async response => {
    const url = new URL(response.url())
    if (!url.pathname.startsWith('/agent/api/')) return
    if (response.status() >= 400) failures.push([url.pathname, response.status()])
    else if (response.headers()['content-type']?.includes('application/json')) {
      const body = await response.json().catch(() => null)
      if (body?.code && body.code !== 200) failures.push([url.pathname, body.code])
    }
  })
  await page.goto(gateway + '/agent/' + route)
  return page
}

async function verifyStepPreview(browser) {
  const page = await open(browser, 'teacher', 'workspace/task-manage')
  await page.getByRole('button', { name: '创建任务', exact: true }).first().click()
  await page.getByRole('button', { name: '使用会议纪要示例' }).click()
  await page.locator('.config-preview').waitFor()
  await page.getByRole('button', { name: '创建草稿', exact: true }).click()
  await page.locator('.config-preview').waitFor({ state: 'hidden' })
  await page.getByText('权限与协议', { exact: true }).click()
  const steps = page.locator('.step-item[role=button]')
  await steps.nth(5).waitFor()
  await steps.first().click()
  await page.getByText('实时进度', { exact: true }).click()
  const canvas = page.locator('.column-canvas')
  await canvas.locator('.vue-flow__node').filter({ hasText: '排版纪要' }).first().click()
  const text = canvas.locator('.canvas-drawer textarea[placeholder*="在此编写模板"]')
  assert.equal(await text.inputValue(), '')
  // 不重新选择节点，核对同一个属性面板跟随步骤前进和回退。
  await page.locator('.column-steps .back-link').click()
  await steps.nth(4).click()
  await page.waitForFunction(() => document.querySelector('.canvas-drawer textarea[placeholder*="在此编写模板"]')
    ?.value.includes('## 会议决定'))
  await page.locator('.column-steps .back-link').click()
  await steps.nth(3).click()
  await page.waitForFunction(() => document.querySelector('.canvas-drawer textarea[placeholder*="在此编写模板"]')
    ?.value === '')
  assert.equal(await canvas.locator('.warnings-bar').count(), 0)
  assert.deepEqual(failures, [])
  await page.close()
}

async function verifyTrajectoryEditor(browser) {
  const page = await open(browser, 'teacher', 'workspace/task-manage')
  let toolRequests = 0
  page.on('request', request => {
    if (new URL(request.url()).pathname.endsWith('/lab/workflow/capabilities')) toolRequests++
  })
  const search = page.getByPlaceholder('搜索任务名称')
  await search.fill('用计算器核对乘法')
  await search.press('Enter')
  await page.getByRole('button', { name: '选择任务 用计算器核对乘法', exact: true }).click()
  await page.getByText('预览与发布', { exact: true }).click()
  const area = page.locator('.generic-case').first()
  const policy = area.locator('.trajectory')
  await policy.getByText('math.calculate', { exact: true }).first().waitFor()
  const first = policy.locator('fieldset').first()
  assert.equal(await first.locator('input[aria-label=left]').inputValue(), '9')
  assert.equal(await first.locator('input[aria-label=right]').inputValue(), '5')
  await policy.getByRole('button', { name: '添加等价路径' }).click()
  const other = policy.locator('fieldset').nth(1)
  await other.locator('.el-select').first().click()
  await page.locator('.el-select-dropdown__item:visible').filter({ hasText: 'math.calculate' }).first().click()
  await other.locator('input[aria-label=left]').fill('5')
  await other.locator('input[aria-label=right]').fill('9')
  await other.getByRole('button', { name: '移除路径' }).click()
  assert.equal(await policy.locator('fieldset').count(), 1)
  // 两份用例共用同一份工具签名。复制或新增路径不应重复向 Lab 查询。
  assert.equal(await page.locator('.generic-case .trajectory').count(), 2)
  assert.equal(toolRequests, 1)
  await preview(policy, 'agent-trajectory')
  const sent = page.waitForResponse(r => r.url().includes('/generic-grading/') && r.url().endsWith('/preview'))
  await area.getByRole('button', { name: '用参考工作流试判' }).click()
  const data = (await (await sent).json()).data
  assert.equal(data?.status, 'PASSED')
  assert.equal(data?.judgments?.[0]?.evidence, '45')
  await area.locator('.generic-preview').getByText('规则检查', { exact: true }).waitFor()
  assert.deepEqual(failures, [])
  await page.close()
}

async function publish(browser, file) {
  const teacher = await open(browser, 'teacher', 'workspace/task-manage')
  await teacher.getByRole('button', { name: '导入工作流', exact: true }).waitFor()
  const lesson = JSON.parse(fs.readFileSync(path.join(root, 'docs/examples', file), 'utf8'))
  lesson.name += ' · 浏览器'
  const added = teacher.waitForResponse(r => r.url().endsWith('/from-graph') && r.request().method() === 'POST')
  await teacher.locator('input[type=file][accept*="json"]').first().setInputFiles({
    name: file, mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(lesson))
  })
  const task = (await (await added).json()).data
  assert.equal(task.workflowMode, lesson.mode)
  await teacher.getByText('已导入工作流', { exact: true }).waitFor()
  await teacher.getByText('预览与发布', { exact: true }).click()
  await teacher.getByRole('button', { name: '发布任务', exact: true }).click()
  await teacher.getByText('发布成功', { exact: true }).waitFor()
  await teacher.close()
  return task.id
}

async function verifyHistory(browser, runId) {
  const page = await open(browser, 'student', 'learning/execution-trace?traceId=' + encodeURIComponent(runId))
  const detail = page.locator('.execution-detail-panel')
  await detail.waitFor()
  for (const phase of ['决策 1', '工具 1', '决策 2']) {
    await detail.getByText('调用计算器复核 · ' + phase, { exact: true }).first().waitFor()
  }
  assert.equal(await detail.locator('.edp-loop-tabs').count(), 2)
  await detail.getByRole('button', { name: '第 9 轮', exact: true }).click()
  const downloaded = page.waitForEvent('download')
  await page.getByRole('button', { name: '导出报告', exact: true }).click()
  const file = await downloaded
  try {
    const chunks = []
    for await (const chunk of await file.createReadStream()) chunks.push(chunk)
    const markdown = Buffer.concat(chunks).toString('utf8')
    assert.ok(markdown.includes('"topics": "搜索、评估"'))
    assert.ok(markdown.includes('"answer": "逐轮累计 117 分钟，计算器复核 117 分钟"'))
  } finally {
    await file.delete()
    await page.close()
  }
}

async function editScripts(page) {
  const select = async title => {
    const node = page.locator('.vue-flow__node').filter({ hasText: title }).first()
    const bar = page.locator('.floating-inspector .drawer-header')
    if (await bar.isVisible()) {
      const panel = await page.locator('.floating-inspector').boundingBox()
      const target = await node.boundingBox()
      const center = target.x + target.width / 2
      if (center >= panel.x && center < panel.x + panel.width) {
        // 配置面板可能挡住相邻节点。拖动标题栏，保持编辑器打开并走真实的节点切换。
        const handle = await bar.boundingBox()
        const start = handle.x + handle.width / 2
        await page.mouse.move(start, handle.y + handle.height / 2)
        await page.mouse.down()
        await page.mouse.move(start + (center > page.viewportSize().width / 2 ? -panel.width - 40 : panel.width + 40),
                              handle.y + handle.height / 2, { steps: 12 })
        await page.mouse.up()
      }
    }
    await node.click()
    await page.locator('.panel-node-heading').getByText(title, { exact: true }).waitFor()
  }
  const editor = page.locator('.native-data .source')
  const content = editor.locator('.cm-content')
  await select('计算三轮时长')
  await editor.locator('.cm-lineNumbers').getByText('2', { exact: true }).first().waitFor()
  await preview(page.locator('.property-panel:visible').first(), 'python')
  await content.click()
  await page.keyboard.press('Control+End')
  await page.keyboard.insertText('\n# 保留编辑')
  await content.locator('.cm-line').filter({ hasText: '保留编辑' }).waitFor()
  await select('整理结果')
  await content.locator('.cm-line').filter({ hasText: 'function main' }).waitFor()
  await content.click()
  await page.keyboard.press('Control+z')
  assert.ok((await content.innerText()).includes('function main'))
  assert.ok(!(await content.innerText()).includes('保留编辑'))
  await select('计算三轮时长')
  await content.locator('.cm-line').filter({ hasText: '保留编辑' }).waitFor()
  await page.getByRole('button', { name: '关闭节点配置' }).click()
  await editor.waitFor({ state: 'hidden' })
}

async function verifyToolPanels(page) {
  const panel = page.locator('.native-action:visible')
  // 两个入口都要告知学员参数的去向，只展示工具别名和签名。
  const openNode = async title => {
    await page.locator('.vue-flow__node').filter({ hasText: title }).first().click()
    await panel.getByText('mcp.catalog', { exact: true }).first().waitFor()
    assert.doesNotMatch(await panel.innerText(), /127\.0\.0\.1|Bearer /)
  }
  const closeNode = async () => {
    await page.getByRole('button', { name: '关闭节点配置' }).click()
    await panel.waitFor({ state: 'hidden' })
  }
  await openNode('查找推荐章节')
  await panel.getByText('第三方工具会收到以下参数', { exact: false }).waitFor()
  await panel.locator('.argument').first().waitFor()
  await preview(page.locator('.property-panel:visible').first(), 'mcp-tool')
  await closeNode()
  await openNode('查询章节内容')
  await panel.getByText('模型可以把参数发送给选中的第三方工具', { exact: false }).waitFor()
  await panel.getByText('ecnu-plus', { exact: false }).first().waitFor()
  await preview(page.locator('.property-panel:visible').first(), 'mcp-agent')
  await panel.getByRole('button', { name: '配置参数' }).click()
  const params = page.getByRole('dialog', { name: '模型参数' })
  await params.getByText('温度', { exact: true }).waitFor()
  assert.deepEqual(await params.locator('.el-form-item__label').allTextContents(), ['温度', '最大长度', 'Top P'])
  const length = params.locator('.el-input-number input')
  assert.equal(await length.inputValue(), '128')
  await length.fill('65536')
  await length.press('Tab')
  assert.equal(await length.inputValue(), '4096')
  await preview(params.locator('.model-params-dialog'), 'ecnu-params')
  await params.getByRole('button', { name: '取消' }).click()
  await params.waitFor({ state: 'hidden' })
  const budget = panel.locator('.el-form-item').filter({ hasText: '上下文上限（字节）' }).last()
  const input = budget.getByRole('spinbutton')
  assert.equal(await input.inputValue(), '32768')
  await input.fill('4096')
  await input.press('Tab')
  await closeNode()
  await openNode('查询章节内容')
  assert.equal(await input.inputValue(), '4096')
  await budget.getByText('回读原文占一轮决策', { exact: false }).waitFor()
  await preview(budget, 'agent-context')
  await closeNode()
}

async function exercise(browser, file, cases) {
  const id = await publish(browser, file)
  const page = await open(browser, 'student', 'learning/training/' + id + '/experiment')
  await page.locator('.vue-flow__node').first().waitFor()
  if (file === 'code-workflow.json') await editScripts(page)
  if (file === 'mcp-workflow.json') await verifyToolPanels(page)
  const tab = page.getByText('运行与结果', { exact: true })
  if (await tab.isVisible()) await tab.click()
  const panel = page.locator('.run-input-result-panel')
  await panel.waitFor()
  const rows = panel.locator('.param-row')
  assert.equal(await rows.count(), cases[0][0].length)
  let firstRunId
  for (const [inputs, expected] of cases) {
    for (const [index, value] of inputs.entries()) {
      const field = rows.nth(index).locator('.param-value textarea,.param-value input').first()
      await field.fill(value)
      await field.press('Tab')
    }
    const response = page.waitForResponse(r => r.url().includes('/execute/stream') && r.request().method() === 'POST')
    await panel.getByRole('button', { name: '运行', exact: true }).click()
    const stream = await response
    try {
      for (const text of expected) await panel.getByText(text, { exact: false }).first().waitFor({ timeout: 40000 })
    } catch (error) {
      throw new Error(`${file} 未展示预期结果。\n${error.message}`)
    }
    if (file === 'mcp-workflow.json') {
      // 避免面板仅更新本地输入框，序列化时又把上限还原。
      const nodes = stream.request().postDataJSON().graph.graph.nodes
      assert.equal(nodes.find(n => n.data.type === 'agent')?.data.context_bytes, 4096)
      const frames = (await stream.text()).split('\n').filter(s => /^data:\s*\{/.test(s)).map(s => JSON.parse(s.slice(5)))
      const decisions = frames.filter(f => f.event === 'node_finished' && f.data.execution_metadata?.agent_phase === 'model')
      assert.equal(decisions.length, 2)
      for (const step of decisions) {
        const size = step.data.outputs.context.bytes
        assert.ok(size > 0 && size <= 4096)
      }
    }
    if (file === 'offline-workflow.json' && !firstRunId) {
      const frames = (await stream.text()).split('\n').filter(s => /^data:\s*\{/.test(s)).map(s => JSON.parse(s.slice(5)))
      const previous = frames.find(f => f.event === 'run_receipt')?.data.runId
      assert.ok(previous)
      const rerun = page.waitForResponse(r => r.url().includes('/execute/stream') && r.request().method() === 'POST')
      const trial = panel.getByRole('button', { name: '增量试跑', exact: true })
      await trial.hover()
      const hint = page.getByRole('tooltip').filter({ hasText: '模型回答' }).first()
      await hint.waitFor()
      assert.doesNotMatch(await hint.innerText(), /交卷/)
      await trial.click()
      await page.mouse.move(0, 0)
      await hint.waitFor({ state: 'hidden' })
      const replay = await rerun
      assert.equal(replay.request().postDataJSON().baseRunId, previous)
      const repeated = (await replay.text()).split('\n').filter(s => /^data:\s*\{/.test(s)).map(s => JSON.parse(s.slice(5)))
      const summary = repeated.find(f => f.event === 'workflow_finished')?.data
      assert.equal(summary?.base_run_id, previous)
      assert.ok(summary?.reused_nodes > 1)
      await panel.getByText('本次试跑复用 ' + summary.reused_nodes + ' 个节点实例。', { exact: true }).waitFor()
      await preview(panel, 'incremental-run')
      firstRunId = previous
    }
    if (file === 'independent-workflow.json') {
      if (!firstRunId) {
        const frames = (await stream.text()).split('\n').filter(s => /^data:\s*\{/.test(s)).map(s => JSON.parse(s.slice(5)))
        firstRunId = frames.find(f => f.event === 'run_receipt')?.data.runId
        assert.ok(firstRunId)
        for (const phase of ['决策 1', '工具 1', '决策 2']) {
          await page.locator('.exec-node__name').filter({ hasText: '调用计算器复核 · ' + phase }).first().waitFor()
        }
      }
      const outputs = panel.locator('.output-fields')
      assert.deepEqual((await outputs.locator('dt').allTextContents()).sort(), ['answer', 'topics'])
      await outputs.getByText('搜索、评估', { exact: true }).waitFor()
      await outputs.getByText(expected.at(-1), { exact: true }).waitFor()
    }
  }
  if (file === 'offline-workflow.json') {
    await page.getByText('三轮学习时长 · 3 轮', { exact: true }).first().waitFor()
    await page.getByText('清理主题 · 2 轮', { exact: true }).first().waitFor()
  }
  await page.close()
  if (firstRunId && file === 'independent-workflow.json') await verifyHistory(browser, firstRunId)
  assert.deepEqual(failures, [])
}

// 聊天终态先于异步审计。验证刷新恢复前，逐轮确认运行单已投递，不用固定延时猜测。
function nextChatResponse(page) {
  return page.waitForResponse(r => r.url().endsWith('/execute/chat/stream') && r.request().method() === 'POST')
}

async function waitForChatHistory(page, responses) {
  for (const pending of responses) {
    const stream = await pending
    const frames = (await stream.text()).split('\n').filter(s => /^data:\s*\{/.test(s)).map(s => JSON.parse(s.slice(5)))
    const id = frames.find(f => f.event === 'run_receipt')?.data.runId
    assert.ok(id)
    const deadline = Date.now() + 15000
    for (;;) {
      const result = await page.request.get(gateway + '/agent/api/lab/experiment/runs/' + id, {
        headers: { Authorization: 'Bearer ' + users.student.token }, maxRedirects: 0
      })
      assert.equal(result.status(), 200)
      const run = (await result.json()).data
      assert.equal(run.status, 'SUCCEEDED')
      if (run.auditDelivered) break
      assert.ok(Date.now() < deadline, '聊天已完成，运行审计仍未投递')
      await new Promise(resolve => setTimeout(resolve, 150))
    }
  }
}

async function chat(browser) {
  const id = await publish(browser, 'chat-workflow.json')
  const page = await open(browser, 'student', 'learning/training/' + id + '/experiment')
  await page.locator('.vue-flow__node').filter({ hasText: '记住练习主题' }).first().click()
  const memory = page.locator('.native-chat-window input')
  await memory.waitFor()
  assert.equal(await memory.inputValue(), '4')
  assert.equal(await page.locator('.llm-node-config .memory-section').count(), 0)
  const tab = page.getByText('运行与结果', { exact: true })
  if (await tab.isVisible()) await tab.click()
  const panel = page.locator('.workflow-chat-panel')
  const input = panel.locator('.chat-input textarea')
  const ask = async (question, answer) => {
    await input.fill(question)
    await input.press('Enter')
    await panel.locator('.chat-message__content').getByText(answer, { exact: true }).first().waitFor({ timeout: 30000 })
  }
  await panel.waitFor()
  assert.equal(await panel.locator('.chat-mic-btn').count(), 0)
  const first = nextChatResponse(page)
  await ask('本次练习主题是木星，请只回复已记住', '已记住')
  const question = '刚才说的练习主题是什么？只回复主题名'
  const second = nextChatResponse(page)
  await ask(question, '木星')
  await waitForChatHistory(page, [first, second])
  await page.reload()
  await page.locator('.vue-flow__node').first().waitFor()
  await page.getByRole('button', { name: '运行记录', exact: true }).click()
  await page.locator('.eaw-chat-session-item').filter({ hasText: '木星' }).first().click()
  await page.getByRole('button', { name: '继续对话', exact: true }).click()
  if (await tab.isVisible()) await tab.click()
  await panel.locator('.chat-message__content').getByText('木星', { exact: true }).waitFor()
  assert.equal(await panel.locator('.chat-message__content').count(), 4)
  await ask('在主题前加上复习两个字', '复习木星')
  // waitFor 可命中滚动区外的内容。检查短回复完整进入可视区域，避免历史恢复后看不到新答案。
  const viewport = await panel.locator('.chat-messages').boundingBox()
  const reply = await panel.locator('.chat-message__content').getByText('复习木星', { exact: true }).boundingBox()
  assert.ok(viewport && reply && reply.y >= viewport.y && reply.y + reply.height <= viewport.y + viewport.height + 1,
    '继续对话后没有显示最新回复')
  await preview(panel, 'chat')
  await panel.getByRole('button', { name: '新建对话' }).click()
  assert.equal(await panel.locator('.chat-message__content').count(), 0)
  await ask(question, '尚未提供')
  await page.close()
  assert.deepEqual(failures, [])
}

async function documents(browser) {
  const page = await open(browser, 'student', 'learning/training/' + sample.taskId + '/experiment')
  await page.locator('.vue-flow__node').filter({ hasText: '读取混合资料' }).first().click()
  await page.locator('.native-document-config').getByRole('button', { name: '查看内容' }).click()
  const preview = page.getByRole('dialog', { name: '查看知识库内容' })
  await preview.getByText('mixed.pdf', { exact: true }).click()
  await preview.getByText('第 1 页 · 文字层', { exact: true }).waitFor()
  await preview.getByText('第 2 页 · OCR', { exact: true }).waitFor()
  await preview.getByText('Updated moon chapter', { exact: true }).waitFor()
  await page.keyboard.press('Escape')
  await preview.waitFor({ state: 'hidden' })
  await page.close()
  await documentNode(browser)
  await visit(browser)
}

// 从空模板开始，验证学生无需插入检索节点或配置向量模型。
async function bindDocument(browser, lesson, title, dataset, attachment) {
  const id = await publish(browser, lesson)
  const page = await open(browser, 'student', 'learning/training/' + id + '/experiment')
  await page.locator('.vue-flow__node').filter({ hasText: title }).first().click()
  const config = page.locator('.native-document-config')
  await config.getByRole('button', { name: '新建', exact: true }).click()
  const create = page.getByRole('dialog', { name: '新建资料集' })
  await create.getByPlaceholder(/产品使用手册/).fill(dataset)
  await create.getByRole('button', { name: '创建', exact: true }).click()
  await create.waitFor({ state: 'hidden' })
  await config.getByRole('button', { name: '上传', exact: true }).click()
  const upload = page.getByRole('dialog', { name: '上传文档到资料集' })
  await upload.getByText(/扫描页最多 12 页/).waitFor()
  const file = upload.locator('input[type=file]')
  assert.ok((await file.getAttribute('accept')).includes(path.extname(attachment.name)))
  await file.setInputFiles(attachment)
  await upload.getByRole('button', { name: '上传并绑定' }).click()
  await page.getByText('原件已保存，索引完成后可检索').waitFor()
  const row = page.locator('.upload-status-item').filter({ hasText: attachment.name }).first()
  await row.getByText('可检索', { exact: true }).waitFor({ timeout: 30000 })
  await config.locator('.document-choice .el-select').click()
  await page.getByRole('option', { name: attachment.name, exact: true }).click()
  if (lesson === 'document-workflow.json') await preview(page.locator('.property-panel:visible').first(), 'document')
  await page.getByRole('button', { name: '关闭节点配置' }).click()
  await config.waitFor({ state: 'hidden' })
  const tab = page.getByText('运行与结果', { exact: true })
  if (await tab.isVisible()) await tab.click()
  return page
}

async function visit(browser) {
  const page = await bindDocument(browser, 'visit-workflow.json', '读取活动卡', '研学预约资料', {
    name: 'visit-card.txt', mimeType: 'text/plain',
    buffer: fs.readFileSync(path.join(root, 'docs/examples/visit-card.txt'))
  })
  const panel = page.locator('.workflow-chat-panel')
  const input = panel.locator('.chat-input textarea')
  const answers = panel.locator('.chat-message__answer .chat-message__content')
  const ask = async (question, expected) => {
    await input.fill(question)
    await input.press('Enter')
    await answers.filter({ hasText: expected }).filter({ hasText: '推荐预习：第一章' }).waitFor({ timeout: 30000 })
  }
  const first = nextChatResponse(page)
  await ask('我们小组叫星河。请问活动地点在哪里？只回复地点名。', '四号展厅')
  await waitForChatHistory(page, [first])
  await page.reload()
  await page.locator('.vue-flow__node').first().waitFor()
  await page.getByRole('button', { name: '运行记录', exact: true }).click()
  // 历史列表显示最近一次回答。组名只出现在第一轮问题中，第二轮必须从历史中找回。
  await page.locator('.eaw-chat-session-item').filter({ hasText: '四号展厅' }).first().click()
  await page.getByRole('button', { name: '继续对话', exact: true }).click()
  const tab = page.getByText('运行与结果', { exact: true })
  if (await tab.isVisible()) await tab.click()
  await answers.filter({ hasText: '四号展厅' }).waitFor()
  await ask('我们小组叫什么名字？只回复组名。', '星河')
  assert.equal(await answers.count(), 2)
  await preview(panel, 'visit')
  await page.close()
  assert.deepEqual(failures, [])
}

async function documentNode(browser) {
  const page = await bindDocument(browser, 'document-workflow.json', '提取课堂资料', '文档提取专用', {
    name: 'browser.docx', mimeType: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    buffer: Buffer.from(sample.file, 'base64')
  })
  const panel = page.locator('.run-input-result-panel')
  await panel.getByRole('button', { name: '运行', exact: true }).click()
  await panel.getByText('四号展厅', { exact: false }).first().waitFor({ timeout: 30000 })
  await page.close()
  assert.deepEqual(failures, [])
}

async function applyKnowledgeSettings(browser) {
  const task = await publish(browser, 'hybrid-retrieval-workflow.json')
  const page = await open(browser, 'student', 'learning/training/' + task + '/experiment')
  await page.locator('.vue-flow__node').filter({ hasText: '查找课程资料' }).first().click()
  const panel = page.locator('.property-panel:visible').first()
  await panel.getByRole('tab', { name: '资料集' }).click()
  const library = panel.locator('.kr-node-config:visible')
  await library.locator('.el-select').first().click()
  await page.getByRole('option', { name: /新生自助服务/ }).click()
  await page.keyboard.press('Escape')
  await panel.getByRole('tab', { name: '参数配置' }).click()
  // 检索选项由学生在节点上显式选择，切库不能自动开启重排。
  const config = panel.locator('.kr-node-config:visible')
  await config.getByText('全文检索', { exact: true }).waitFor()
  await config.locator('.el-select').first().click()
  await page.getByRole('option', { name: '混合检索', exact: true }).click()
  await config.locator('input[role="spinbutton"]').fill('3')
  await config.locator('input[role="spinbutton"]').press('Tab')
  await config.locator('.el-switch').click()
  await config.locator('.rerank-model-select .el-select').click()
  await page.getByRole('option', { name: /ecnu-rerank/ }).first().click()
  await config.getByText('混合检索', { exact: true }).waitFor()
  await config.locator('.rerank-model-select').getByText(/ecnu-rerank/).first().waitFor()
  await preview(panel, 'hybrid')
  const ranking = config.locator('.rerank-model-select')
  await ranking.scrollIntoViewIfNeeded()
  await preview(ranking, 'rerank')
  await page.getByRole('button', { name: '关闭节点配置' }).click()
  const tab = page.getByText('运行与结果', { exact: true })
  if (await tab.isVisible()) await tab.click()
  const runPanel = page.locator('.run-input-result-panel')
  const question = runPanel.locator('.param-value textarea,.param-value input').first()
  await question.fill('补办校园卡')
  await question.press('Tab')
  const response = page.waitForResponse(r => r.url().includes('/execute/stream') && r.request().method() === 'POST')
  await runPanel.getByRole('button', { name: '运行', exact: true }).click()
  const stream = await response
  // 运行请求的 graph 是顶层工作流，内层 graph 保存节点、边和协议版本。
  const graph = stream.request().postDataJSON().graph.graph
  assert.equal(graph.flowVersion, 'training.flow/1')
  const nodes = graph.nodes
  const options = nodes.find(n => n.data.type === 'knowledge-retrieval').data.retrieval
  assert.equal(options.top_k, 3)
  assert.equal(options.search_method, 'hybrid_search')
  assert.equal(options.reranking_enable, true)
  assert.ok(options.reranking_model.id)
  const events = (await stream.text()).split('\n').filter(s => /^data:\s*\{/.test(s)).map(s => JSON.parse(s.slice(5)))
  const hits = events.find(f => f.event === 'workflow_finished')?.data.outputs?.items
  assert.equal(hits?.length, 3)
  // Chrome 对未声明 charset 的事件流使用 UTF-8，调试接口返回的中文可能按单字节解码。
  // 用事件核对引用和顺序，中文正文从页面实际展示的结构化结果读取。
  const values = runPanel.locator('.result-section .output-fields dd').first()
  await values.waitFor()
  const shown = JSON.parse(await values.textContent())
  const markers = ['学生活动中心一楼', '此页已过期', '线上申请']
  assert.equal(shown.length, markers.length)
  const seen = new Set()
  for (const [index, marker] of markers.entries()) {
    assert.ok(shown[index].content.includes(marker))
    const ref = shown[index].metadata
    assert.ok(ref.dataset_id && ref.document_id && ref.segment_id)
    assert.ok(['dataset_id', 'document_id', 'segment_id'].every(key => ref[key] === hits[index].metadata[key]))
    seen.add(ref.segment_id)
  }
  assert.equal(seen.size, markers.length)
  await page.close()
  assert.deepEqual(failures, [])
}

async function uploadAttachment(browser) {
  const task = await publish(browser, 'attachment-workflow.json')
  const page = await open(browser, 'student', 'learning/training/' + task + '/experiment')
  await page.locator('.vue-flow__node').first().waitFor()
  const tab = page.getByText('运行与结果', { exact: true })
  if (await tab.isVisible()) await tab.click()
  const panel = page.locator('.run-input-result-panel')
  const form = panel.locator('.workflow-file-upload')
  await form.waitFor()
  const select = form.locator('input[type=file]')
  const text = '浏览器附件内容七九六'
  await select.setInputFiles({ name: 'lesson.md', mimeType: 'text/markdown', buffer: Buffer.from(text) })
  const uploaded = page.waitForResponse(r => r.url().endsWith('/run/upload-file') && r.request().method() === 'POST')
  await form.getByRole('button', { name: '上传', exact: true }).click()
  const ref = (await (await uploaded).json()).data?.id
  assert.ok(ref)
  await form.getByText('lesson.md', { exact: true }).waitFor()
  await form.getByText('已上传，24 小时内可用').waitFor()
  assert.equal(await form.getByRole('button', { name: '上传', exact: true }).count(), 0)
  const response = page.waitForResponse(r => r.url().includes('/execute/stream') && r.request().method() === 'POST')
  await panel.getByRole('button', { name: '运行', exact: true }).click()
  const body = (await response).request().postDataJSON()
  assert.deepEqual(body.inputs.material, { attachmentId: ref })
  assert.equal(JSON.stringify(body.graph).includes(ref), false)
  await panel.locator('.result-section').getByText(text, { exact: false }).first().waitFor({ timeout: 30000 })
  await preview(panel, 'attachment')
  await form.getByRole('button', { name: '清除' }).click()
  await form.getByText('未选择文件').waitFor()
  await page.close()
  assert.deepEqual(failures, [])
}

async function main() {
  const browser = await chromium.launch({ channel: 'chrome', args: ['--disable-background-networking'] })
  try {
    if (attachments) {
      await uploadAttachment(browser)
      await applyKnowledgeSettings(browser)
      return
    }
    if (extensions) {
      if (!toolsOnly) {
        await exercise(browser, 'code-workflow.json', [
          [['25'], ['三轮共 75 分钟']]
        ])
      }
      await exercise(browser, 'mcp-workflow.json', [
        [['天文'], ['第一章 · 行星']]
      ])
      if (sample) await documents(browser)
      return
    }
    if (!offline) await verifyTrajectoryEditor(browser)
    await verifyStepPreview(browser)
    await exercise(browser, 'offline-workflow.json', [
      [[' 搜索 , 评估 ', '20'], ['可在九十分钟内完成三轮练习', '搜索、评估']],
      [[' 搜索 , 评估 ', '35'], ['总时长超过九十分钟', '搜索、评估']]
    ])
    if (offline) return
    await exercise(browser, 'structured-workflow.json', [
      [['每轮 25 分钟，练习 3 轮', '检索,评估,检索'], ['检索、评估 · 共 75 分钟']],
      [['晚点再安排', '检索,评估,检索'], ['检索、评估 · 请补充每轮时长和练习轮数']]
    ])
    await exercise(browser, 'independent-workflow.json', [
      [[' 搜索 , 评估 ', '13', '9'], ['搜索、评估', '逐轮累计 117 分钟，计算器复核 117 分钟']],
      [[' 搜索 , 评估 ', '13', '11'], ['请填写正数分钟数和 1 至 10 的整数轮数']]
    ])
    await chat(browser)
  } finally {
    await browser.close()
  }
}

main().catch(error => {
  console.error('工作流页面验收失败', failures, error.message.slice(0, 1150))
  process.exitCode = 1
})
