import type { WorkflowToolDefinition } from '../types'

const toolOutputVariables = [
  { name: 'text', type: 'String' },
  { name: 'files', type: 'Array[File]' },
  { name: 'json', type: 'Array[Object]' }
]

const label = (name: string) => ({
  en_US: name,
  zh_Hans: name,
  pt_BR: name,
  ja_JP: name
})

const schema = (name: string, type: 'string' | 'number', description: string, required: boolean) => ({
  name,
  label: label(name),
  placeholder: null,
  scope: null,
  auto_generate: null,
  template: null,
  required,
  default: null,
  min: null,
  max: null,
  precision: null,
  options: [],
  type,
  human_description: {
    en_US: description,
    zh_Hans: description,
    pt_BR: description,
    ja_JP: description
  },
  form: 'llm',
  llm_description: description
})

export const bailianMcpWebSearchToolId = 'mcp/websearch/bailian_web_search'

export const bailianMcpWebSearchDefinition: WorkflowToolDefinition = {
  id: bailianMcpWebSearchToolId,
  label: '百炼 MCP 联网搜索',
  provider_id: 'websearch',
  provider_type: 'mcp',
  provider_name: '联网搜索',
  provider_icon: {
    content: '🔗',
    background: '#6366F1'
  },
  plugin_id: '',
  plugin_unique_identifier: '',
  is_team_authorization: true,
  tool_name: 'bailian_web_search',
  tool_label: 'bailian_web_search',
  tool_description: '搜索可用于查询百科知识、时事新闻、天气等信息',
  settings: [],
  parameters: [
    {
      key: 'query',
      label: '搜索词',
      description: 'user query in the format of string',
      valueType: 'mixed',
      placeholder: '例如：{{#normalize_params.destination#}} 旅游 最新攻略'
    },
    {
      key: 'count',
      label: '返回数量',
      description: 'number of search results',
      valueType: 'constant',
      inputType: 'number',
      default: '3',
      placeholder: '1-20'
    }
  ],
  paramSchemas: [
    schema('query', 'string', 'user query in the format of string', true),
    schema('count', 'number', 'number of search results', false)
  ],
  params: { query: '', count: '' },
  outputVariables: toolOutputVariables
}
