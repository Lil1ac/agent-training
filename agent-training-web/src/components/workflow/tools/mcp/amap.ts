import type { WorkflowToolDefinition } from '../types'

const PROVIDER_ID = 'amap-mcp-server'
const PROVIDER_NAME = '高德地图'

const toolOutputVariables = [
  { name: 'text', type: 'String' },
  { name: 'files', type: 'Array[File]' },
  { name: 'json', type: 'Array[Object]' }
]

const baseProvider = {
  provider_id: PROVIDER_ID,
  provider_type: 'mcp' as const,
  provider_name: PROVIDER_NAME,
  plugin_id: '',
  plugin_unique_identifier: '',
  is_team_authorization: true,
  outputVariables: toolOutputVariables
}

const label = (name: string) => ({
  en_US: name,
  zh_Hans: name,
  pt_BR: name,
  ja_JP: name
})

const schema = (name: string, type: 'string' | 'number', description: string, required = true) => ({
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

export const amapMcpWeatherToolId = 'mcp/amap-mcp-server/maps_weather'
export const amapMcpTextSearchToolId = 'mcp/amap-mcp-server/maps_text_search'
export const amapMcpGeoToolId = 'mcp/amap-mcp-server/maps_geo'
export const amapMcpDrivingToolId = 'mcp/amap-mcp-server/maps_direction_driving'

export const amapMcpWeatherDefinition: WorkflowToolDefinition = {
  id: amapMcpWeatherToolId,
  label: '高德 MCP 天气查询',
  ...baseProvider,
  tool_name: 'maps_weather',
  tool_label: 'maps_weather',
  tool_description: '根据城市名称或者标准adcode查询指定城市的天气',
  settings: [],
  parameters: [
    {
      key: 'city',
      label: '城市或 adcode',
      description: '城市名称或者 adcode。',
      valueType: 'mixed',
      placeholder: '例如：上海 或 {{#normalize_params.destination#}}'
    }
  ],
  paramSchemas: [schema('city', 'string', '城市名称或者adcode')],
  params: { city: '' }
}

export const amapMcpTextSearchDefinition: WorkflowToolDefinition = {
  id: amapMcpTextSearchToolId,
  label: '高德 MCP 关键词搜索',
  ...baseProvider,
  tool_name: 'maps_text_search',
  tool_label: 'maps_text_search',
  tool_description: '关键词搜索 API 根据用户输入的关键字进行 POI 搜索，并返回相关的信息',
  settings: [],
  parameters: [
    {
      key: 'keywords',
      label: '关键词',
      description: 'POI 搜索关键词。',
      valueType: 'mixed',
      placeholder: '例如：{{#normalize_params.attraction_keyword#}}'
    },
    {
      key: 'city',
      label: '城市',
      description: '限定搜索城市，可选。',
      valueType: 'mixed',
      placeholder: '例如：{{#normalize_params.destination#}}'
    }
  ],
  paramSchemas: [
    schema('keywords', 'string', '搜索关键词'),
    schema('city', 'string', '查询城市，可选', false)
  ],
  params: { keywords: '', city: '' }
}

export const amapMcpGeoDefinition: WorkflowToolDefinition = {
  id: amapMcpGeoToolId,
  label: '高德 MCP 地址转坐标',
  ...baseProvider,
  tool_name: 'maps_geo',
  tool_label: 'maps_geo',
  tool_description: '将详细的结构化地址转换为经纬度坐标',
  settings: [],
  parameters: [
    {
      key: 'address',
      label: '地址',
      description: '详细的结构化地址。',
      valueType: 'mixed',
      placeholder: '例如：{{#normalize_params.arrival_address#}}'
    },
    {
      key: 'city',
      label: '城市',
      description: '查询城市，可选。',
      valueType: 'mixed',
      placeholder: '例如：{{#normalize_params.destination#}}'
    }
  ],
  paramSchemas: [
    schema('address', 'string', '详细的结构化地址'),
    schema('city', 'string', '查询城市，可选', false)
  ],
  params: { address: '', city: '' }
}

export const amapMcpDrivingDefinition: WorkflowToolDefinition = {
  id: amapMcpDrivingToolId,
  label: '高德 MCP 驾车路径规划',
  ...baseProvider,
  tool_name: 'maps_direction_driving',
  tool_label: 'maps_direction_driving',
  tool_description: '驾车路径规划，根据起点和终点经纬度规划驾车路线',
  settings: [],
  parameters: [
    {
      key: 'origin',
      label: '起点经纬度',
      description: '起点经纬度。',
      valueType: 'mixed',
      placeholder: '例如：{{#extract_route_points.origin_location#}}'
    },
    {
      key: 'destination',
      label: '终点经纬度',
      description: '终点经纬度。',
      valueType: 'mixed',
      placeholder: '例如：{{#extract_route_points.destination_location#}}'
    }
  ],
  paramSchemas: [
    schema('origin', 'string', '起点经纬度'),
    schema('destination', 'string', '终点经纬度')
  ],
  params: { origin: '', destination: '' }
}
