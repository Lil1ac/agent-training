/** prompt_template 按 role 拆分的虚拟路径后缀（用于分步配置 system / user / assistant） */
export const PROMPT_TEMPLATE_ROLE_PATHS = ['system', 'user', 'assistant'] as const

export function collectLeafPaths(obj: any, prefix = 'data'): string[] {
  const out: string[] = []
  const walk = (value: any, path: string) => {
    if (value && typeof value === 'object' && !Array.isArray(value)) {
      for (const key of Object.keys(value)) {
        walk(value[key], path ? `${path}.${key}` : key)
      }
      return
    }
    if (Array.isArray(value)) {
      out.push(path)
      return
    }
    out.push(path)
  }
  walk(obj ?? {}, prefix)
  return Array.from(new Set(out)).sort((a, b) => a.localeCompare(b))
}

/**
 * 在 collectLeafPaths 基础上，若存在 data.prompt_template 数组，则仅增加「答案里实际出现的 role」的虚拟路径，
 * 如 data.prompt_template.system、data.prompt_template.user（不固定出现 assistant）。
 */
export function collectLeafPathsWithPromptRoles(obj: any, prefix = 'data'): string[] {
  const base = collectLeafPaths(obj, prefix)
  const promptPath = prefix ? `${prefix}.prompt_template` : 'prompt_template'
  const pt = obj?.prompt_template
  if (!Array.isArray(pt)) return base
  const rolesInAnswer = new Set<string>()
  for (const item of pt) {
    if (item && typeof item === 'object' && item.role != null) {
      const r = String(item.role).toLowerCase()
      if (PROMPT_TEMPLATE_ROLE_PATHS.includes(r as any)) rolesInAnswer.add(r)
    }
  }
  const withRoles = [...base]
  for (const role of rolesInAnswer) {
    const rolePath = `${promptPath}.${role}`
    if (!withRoles.includes(rolePath)) withRoles.push(rolePath)
  }
  return withRoles.sort((a, b) => a.localeCompare(b))
}

function getPromptTemplateTextByRole(list: any[], role: string): string | undefined {
  if (!Array.isArray(list)) return undefined
  for (const item of list) {
    if (item && typeof item === 'object' && String((item as any).role) === role) {
      const t = (item as any).text
      return t != null ? String(t) : undefined
    }
  }
  return undefined
}

export function deepGet(obj: any, path: string): any {
  if (!obj || !path) return undefined
  const parts = path.split('.')
  let cur: any = obj
  for (const p of parts) {
    if (cur == null) return undefined
    if (Array.isArray(cur) && PROMPT_TEMPLATE_ROLE_PATHS.includes(p as any))
      return getPromptTemplateTextByRole(cur, p)
    cur = cur[p]
  }
  return cur
}

/** 解包 Dify 字段格式 { type: "constant"|"variable", value }，便于展示与校验一致。 */
export function unwrapDifyFieldValue(value: any): any {
  if (value == null) return value
  if (typeof value !== 'object') return value
  const type = value?.type
  if (type === 'constant' || type === 'variable') return value.value
  return value
}

