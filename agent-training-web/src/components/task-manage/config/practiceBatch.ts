import type { GenericGradingCase, GenericGradingCheck } from '@/api/taskManageApi'
import type { PracticeSettings } from '@/types/Practice'
import { randomUUID } from '../../../utils/uuid.ts'

export type PracticeInput = { name: string; label: string; required: boolean; multiline: boolean; maxLength: number }
export type PracticeBatchRow = {
  values: string[]
  answer: string
  excluded: string
  example: string
  visible: boolean
}
export const batchModes = {
  text: '文本相等',
  json: 'JSON 相等',
  words: '关键词',
  semantic: '语义评审'
}
export type BatchMode = keyof typeof batchModes
export const practiceLimit = 12
export type BatchOptions = {
  mode: BatchMode
  output: string
  action: string
  criterion: string
  inputs: PracticeInput[]
  settings: PracticeSettings
}

// 可见性不从粘贴内容推断，避免把隐藏答案当成公开样例。
export function batchRow(inputCount: number, cells: string[] = []): PracticeBatchRow {
  return {
    values: Array.from({ length: inputCount }, (_, i) => cells[i] ?? ''),
    answer: cells[inputCount] ?? '',
    excluded: cells[inputCount + 1] ?? '',
    example: cells[inputCount + 2] ?? '',
    visible: false
  }
}

export function batchInputs(rows: PracticeBatchRow[], inputs: PracticeInput[], retained: GenericGradingCase[]) {
  if (!rows.length || rows.length + retained.length > practiceLimit) throw new Error('每题最多 12 个用例，请核对行数')
  // 空的可选输入与未填写等价。按开始节点的声明顺序比较多列输入。
  const key = (values: Record<string, string>) => JSON.stringify(inputs.map(input => values[input.name] ?? ''))
  const seen = new Map(retained.map(item => [key(item.inputs), '已有用例「' + item.name + '」']))
  return rows.map((row, index) => {
    const line = '第 ' + (index + 1) + ' 行'
    const values = Object.fromEntries(inputs.map((input, i) => {
      const value = row.values[i] ?? ''
      if (input.required && !value.trim()) throw new Error(line + '缺少「' + input.label + '」')
      if (value.length > 12000 || [...value].length > input.maxLength) {
        throw new Error(line + '的「' + input.label + '」超过长度限制')
      }
      return [input.name, value]
    }))
    const signature = key(values)
    if (seen.has(signature)) throw new Error(line + '与' + seen.get(signature) + '的输入重复')
    seen.set(signature, line)
    return values
  })
}

function keywords(text: string) {
  return [...new Set(text.split(/[|｜\n]/).map(s => s.trim()).filter(Boolean))]
}

// 只检查同一字段上的纯文本规则。找到反例时提示教师，不据此判定学生成绩或推断实际执行路径。
export function acceptsConstantText(cases: GenericGradingCase[]) {
  const checks = cases.flatMap(item => item.checks)
  if (!checks.length || checks.some(c => c.output !== checks[0].output || c.path || c.outputFormat === 'JSON'
    || typeof c.expected !== 'string' || !['EQUALS', 'CONTAINS', 'EXCLUDES'].includes(c.type))) return false
  const exact = checks.find(c => c.type === 'EQUALS')
  const candidate = exact ? String(exact.expected)
    : [...new Set(checks.filter(c => c.type === 'CONTAINS').map(c => c.expected))].join(' ')
  if (!candidate || JSON.stringify(candidate).length > 48000) return false
  return checks.every(c => c.type === 'EQUALS' ? candidate === c.expected
    : candidate.includes(String(c.expected)) === (c.type === 'CONTAINS'))
}

function jsonAnswer(raw: string, line: string) {
  let parsed
  try {
    parsed = JSON.parse(raw, (_, value) => {
      // 避免把超出浏览器精度的整数静默改写成另一份标准答案。
      if (typeof value === 'number' && (!Number.isFinite(value) || (Number.isInteger(value) && !Number.isSafeInteger(value)))) {
        throw new Error()
      }
      return value
    })
  } catch {
    throw new Error(line + '的 JSON 无效或数字超出安全范围')
  }
  if (!parsed || typeof parsed !== 'object') throw new Error(line + '需要 JSON 对象或数组')
  if (JSON.stringify(parsed).length > 4000) throw new Error(line + '的 JSON 超过 4000 字符')
  return parsed
}

function answerRules(row: PracticeBatchRow, options: BatchOptions, line: string) {
  const { output, mode, criterion } = options
  const checks: GenericGradingCheck[] = []
  const add = (rule: Omit<GenericGradingCheck, 'id' | 'output'>) =>
    checks.push({ id: randomUUID(), output, outputFormat: 'TEXT', ...rule })
  const answer = row.answer
  if (!answer.trim()) throw new Error(line + (mode === 'words' ? '缺少必含词' : '缺少答案'))
  let example = answer
  if (mode === 'words') {
    const include = keywords(answer)
    const exclude = keywords(row.excluded)
    if (!include.length || include.length + exclude.length > 12) throw new Error(line + '至少需要一个必含词，合计最多 12 个词')
    if ([...include, ...exclude].some(word => word.length > 4000)) throw new Error(line + '的单个关键词超过 4000 字符')
    if (exclude.some(no => include.some(yes => yes.includes(no)))) throw new Error(line + '的必含词与排除词冲突')
    include.forEach((word, i) => add({ type: 'CONTAINS', label: '包含关键词 ' + (i + 1), expected: word }))
    exclude.forEach((word, i) => add({ type: 'EXCLUDES', label: '排除关键词 ' + (i + 1), expected: word }))
    example = row.example.trim() || include.join(' ')
    if (row.visible && (include.some(w => !example.includes(w)) || exclude.some(w => example.includes(w)))) {
      throw new Error(line + '的公开答案不符合关键词要求')
    }
  } else if (mode === 'json') {
    const expected = jsonAnswer(answer, line)
    add({ type: 'JSON_EQUALS', outputFormat: 'JSON', label: 'JSON 结构与值', expected })
    example = JSON.stringify(expected)
  } else if (mode === 'semantic') {
    if (answer.length > 2000) throw new Error(line + '的参考答案超过 2000 字符')
    example = answer.trim()
    add({ type: 'SEMANTIC', label: '语义评审', criterion: criterion.trim(), referenceText: example })
  } else {
    // 服务端会去掉 sample 两端的空白，但 EQUALS 原样比较，不能生成展示与判分不一致的公开样例。
    if (row.visible && answer.trim() !== answer) throw new Error(line + '的公开答案有首尾空白，请核对后移除')
    if (answer.length > 4000) throw new Error(line + '的文本答案超过 4000 字符')
    add({ type: 'EQUALS', label: '文本相等', expected: answer })
  }
  if (row.visible && example.length > 4000) throw new Error(line + '的公开答案超过 4000 字符')
  return { checks, sample: row.visible ? example : null }
}

// 直接构造现有通用判题草稿。试评、保存和发布均使用这同一组检查项。
export function generatePracticeCases(rows: PracticeBatchRow[], options: BatchOptions, retained: GenericGradingCase[]) {
  const { action, settings, mode, criterion } = options
  if (!options.output) throw new Error('请选择要判分的输出变量')
  if (mode === 'semantic' && (!criterion.trim() || criterion.length > 1000)) throw new Error('请填写 1 至 1000 字的评审标准')
  const tools = action.startsWith('tools:') ? action.slice(6).split(',').length
    : action === 'any-tool' || action.startsWith('tool:') ? 1 : 0
  if (tools > (settings.maxTools ?? 256)) throw new Error('执行要求与题目的工具调用上限冲突')
  if (settings.maxModels === 0 && ['agent', 'question-classifier', 'parameter-extractor'].includes(action)) {
    throw new Error('执行要求需要模型，题目的模型调用上限为 0')
  }
  const values = batchInputs(rows, options.inputs, retained)
  const names = new Set(retained.map(item => item.name.trim()))
  let next = retained.length + 1
  const generated = rows.map((row, index): GenericGradingCase => {
    while (names.has('用例 ' + next)) next++
    return {
      name: '用例 ' + next++, inputs: values[index], action: action || null,
      ...answerRules(row, options, '第 ' + (index + 1) + ' 行')
    }
  })
  const all = [...retained, ...generated]
  if (!all.some(item => item.sample != null)) throw new Error('请至少勾选一行作为公开样例')
  if (!all.some(item => item.sample == null)) throw new Error('请至少保留一行隐藏用例')
  return generated
}
