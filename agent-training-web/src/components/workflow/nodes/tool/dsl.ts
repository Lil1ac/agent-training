const TOOL_DIFY_FIELDS = new Set([
  'title',
  'desc',
  'type',
  'version',
  'error_strategy',
  'default_value',
  'retry_config',
  'provider_id',
  'provider_type',
  'provider_name',
  'tool_name',
  'tool_label',
  'tool_configurations',
  'credential_id',
  'plugin_unique_identifier',
  'tool_parameters',
  'tool_node_version'
])

function normalizeToolInput(raw: any): any {
  if (!raw || typeof raw !== 'object') return raw
  const type = raw.type === 'variable' || raw.type === 'mixed' || raw.type === 'constant'
    ? raw.type
    : 'constant'
  return {
    type,
    value: raw.value
  }
}

export function normalizeDifyData(data: Record<string, any>): Record<string, any> {
  const normalized: Record<string, any> = {}
  for (const [key, value] of Object.entries(data || {})) {
    if (TOOL_DIFY_FIELDS.has(key)) normalized[key] = value
  }
  normalized.type = 'tool'
  normalized.tool_configurations = normalized.tool_configurations && typeof normalized.tool_configurations === 'object' && !Array.isArray(normalized.tool_configurations)
    ? normalized.tool_configurations
    : {}
  const toolParameters = normalized.tool_parameters && typeof normalized.tool_parameters === 'object' && !Array.isArray(normalized.tool_parameters)
    ? normalized.tool_parameters
    : {}
  normalized.tool_parameters = Object.fromEntries(
    Object.entries(toolParameters)
      .map(([key, value]) => [key, normalizeToolInput(value)])
      .filter(([, value]) => value?.value != null)
  )
  if (!normalized.tool_node_version) normalized.tool_node_version = '2'
  return normalized
}
