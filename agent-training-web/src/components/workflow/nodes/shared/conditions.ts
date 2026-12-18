/** 与工作流编译器 Conditions.group 的类型约束一致，循环与条件分支共用。 */
const names: Record<string, string> = {
  '=': '等于',
  '!=': '不等于',
  '>': '大于',
  '<': '小于',
  '>=': '大于等于',
  '<=': '小于等于',
  contains: '包含',
  'not contains': '不包含',
  empty: '为空',
  'not empty': '不为空'
}
const aliases: Record<string, string> = { is: '=', '==': '=', 'is not': '!=', '≠': '!=', '≥': '>=', '≤': '<=' }
const empty = ['empty', 'not empty']
const equals = ['=', '!=']

export function canonicalOperator(op: string) {
  return aliases[op] || op
}
export function comparisons(type?: string) {
  const kind = (type || 'string').toLowerCase()
  const options =
    kind === 'boolean'
      ? equals
      : kind === 'number'
        ? [...equals, '>', '>=', '<', '<=']
        : kind.startsWith('array')
          ? empty
          : kind === 'object'
            ? []
            : [...equals, 'contains', 'not contains', ...empty]
  return options.map((value) => ({ value, label: names[value] + (value.length <= 2 ? ' (' + value + ')' : '') }))
}
export function usesValue(op: string) {
  return !empty.includes(op)
}
export function initialLiteral(type?: string) {
  return type === 'number' ? '0' : type === 'boolean' ? 'false' : ''
}

type Condition = { variable_selector?: string[]; comparison_operator: string; value?: unknown; varType?: string }

// 与引擎的 String.contains("") 一致。显式提示常量条件，避免把留空误解成“暂不判断”。
export function constantCondition(op: string, value: unknown) {
  if (value !== '') return ''
  if (op === 'contains') return '任何文本都包含空文本，此条件始终成立。'
  if (op === 'not contains') return '任何文本都包含空文本，此条件始终不成立。'
  return ''
}

function literalText(value: unknown, type?: string) {
  if (type === 'boolean' || (!type && typeof value === 'boolean')) {
    if (value === true || value === 'true') return '真 (true)'
    if (value === false || value === 'false') return '假 (false)'
    return '待选择布尔值'
  }
  if (type === 'number') return value == null || value === '' ? '待填写数字' : String(value)
  if (value == null || value === '') return '空文本'
  return type === 'string' ? '“' + String(value) + '”' : String(value)
}

// 条件分支和循环共享文字、数值与布尔值的展示规则。省略比较值的运算符不会显示旧值。
function conditionLabel(condition: Condition, valueType?: string) {
  const op = canonicalOperator(condition.comparison_operator || 'is')
  const name = condition.variable_selector?.[1] || '未选变量'
  const remark = constantCondition(op, condition.value)
  const text = usesValue(op) ? literalText(condition.value, valueType?.toLowerCase()) : ''
  return [name, names[op] || op, text].join(' ').trim() + (remark ? '（' + remark.replace('。', '') + '）' : '')
}

type Branch = { logical_operator?: string; conditions?: Condition[] }

/** 每个出口保留独立一行，顺序与 branchHandles 的 IF、ELIF、ELSE 一致。 */
export function branchSummary(cases?: Branch[]) {
  const rows: Branch[] = Array.isArray(cases) && cases.length ? cases : [{}]
  const labels = rows.map((row) => {
    if (!Array.isArray(row?.conditions) || !row.conditions.length) return '待设置条件'
    return row.conditions.map((condition) => {
      const kind = condition.varType || (typeof condition.value === 'string' ? 'string' : undefined)
      return conditionLabel(condition, kind)
    }).join(row.logical_operator === 'or' ? ' 或 ' : ' 且 ')
  })
  return [...labels, '其他情况']
}

export function exitSummary(
  conditions: Condition[],
  logic: string,
  rounds: number,
  kinds: Record<string, string> = {}
) {
  if (!conditions.length) return '未设置退出条件。若没有执行“退出循环”节点，最多运行 ' + rounds + ' 轮。'
  const parts = conditions.map((condition) => {
    const name = condition.variable_selector?.[1] || ''
    const kind = Object.prototype.hasOwnProperty.call(kinds, name) ? kinds[name] : condition.varType
    return conditionLabel(condition, kind)
  })
  return '每轮赋值后，若 ' + parts.join(logic === 'or' ? ' 或 ' : ' 且 ') + '，立即退出。最多 ' + rounds + ' 轮。'
}
