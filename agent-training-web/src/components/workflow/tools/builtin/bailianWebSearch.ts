import type { WorkflowToolDefinition } from '../types'

export const bailianWebSearchToolId = 'langgenius/bailian_web_search_tool/bailian_web_search/web_search'

const PROVIDER_ID = 'langgenius/bailian_web_search_tool/bailian_web_search'

const webSearchProvider = {
  provider_id: PROVIDER_ID,
  provider_type: 'builtin' as const,
  provider_name: PROVIDER_ID
}

export const bailianWebSearchDefinition: WorkflowToolDefinition = {
  id: bailianWebSearchToolId,
  label: '百炼网页搜索',
  ...webSearchProvider,
  tool_name: 'web_search',
  tool_label: '网页搜索',
  settings: [],
  parameters: [
    {
      key: 'query',
      label: '搜索问题',
      description: '要搜索的问题或关键词，建议保持具体明确。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 query'
    },
    {
      key: 'count',
      label: '返回数量',
      description: '最多返回网页结果数量，只能填写 1-20 的整数。',
      valueType: 'constant',
      inputType: 'number',
      default: '5',
      placeholder: '1-20'
    }
  ],
  outputVariables: [
    { name: 'results', type: 'Array[Object]' },
    { name: 'summary', type: 'String' },
    { name: 'raw_result', type: 'Object' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'query', label: '问题' },
      { key: 'count', label: '数量' }
    ],
    outputFields: [
      { key: 'summary', label: '摘要' },
      { key: 'results', label: '搜索结果' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}
