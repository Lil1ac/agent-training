import type { WorkflowToolDefinition } from '../types'

export const baiduMapSearchPlacesToolId = 'langgenius/baidu_map_tool/baidu_map/search_places'
export const baiduMapDirectionsToolId = 'langgenius/baidu_map_tool/baidu_map/directions'
export const baiduMapWeatherToolId = 'langgenius/baidu_map_tool/baidu_map/weather'

const PROVIDER_ID = 'langgenius/baidu_map_tool/baidu_map'

const mapProvider = {
  provider_id: PROVIDER_ID,
  provider_type: 'builtin' as const,
  provider_name: PROVIDER_ID
}

export const baiduMapSearchPlacesDefinition: WorkflowToolDefinition = {
  id: baiduMapSearchPlacesToolId,
  label: '地点搜索',
  ...mapProvider,
  tool_name: 'search_places',
  tool_label: '地点搜索',
  settings: [],
  parameters: [
    {
      key: 'query',
      label: '搜索关键词',
      description: '要搜索的地点类型或名称，例如景点、博物馆、餐厅。不要把数量填在这里。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 interests'
    },
    {
      key: 'region',
      label: '城市或区域',
      description: '用于限定搜索范围的城市或区域，例如上海、北京海淀。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 city'
    },
    {
      key: 'limit',
      label: '返回数量',
      description: '本地限制返回地点数量，只能填写 1-20 的整数；不要填景点、城市等文本。',
      valueType: 'constant',
      inputType: 'number',
      default: '5',
      placeholder: '1-20'
    }
  ],
  outputVariables: [
    { name: 'places', type: 'Array[Object]' },
    { name: 'summary', type: 'String' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'query', label: '关键词' },
      { key: 'region', label: '城市' },
      { key: 'limit', label: '数量' }
    ],
    outputFields: [
      { key: 'summary', label: '摘要' },
      { key: 'places', label: '地点列表' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}

export const baiduMapDirectionsDefinition: WorkflowToolDefinition = {
  id: baiduMapDirectionsToolId,
  label: '路线规划',
  ...mapProvider,
  tool_name: 'directions',
  tool_label: '路线规划',
  settings: [],
  parameters: [
    {
      key: 'origin',
      label: '起点',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量或地点搜索结果'
    },
    {
      key: 'destination',
      label: '终点',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量或地点搜索结果'
    },
    {
      key: 'mode',
      label: '出行方式',
      valueType: 'constant',
      default: 'driving',
      options: [
        { value: 'driving', label: '驾车' },
        { value: 'walking', label: '步行' },
        { value: 'cycling', label: '骑行' },
        { value: 'transit', label: '公交' }
      ]
    }
  ],
  outputVariables: [
    { name: 'route_summary', type: 'String' },
    { name: 'distance', type: 'String' },
    { name: 'duration', type: 'String' },
    { name: 'steps', type: 'Array[String]' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'origin', label: '起点' },
      { key: 'destination', label: '终点' },
      { key: 'mode', label: '方式' }
    ],
    outputFields: [
      { key: 'route_summary', label: '路线摘要' },
      { key: 'distance', label: '距离' },
      { key: 'duration', label: '耗时' },
      { key: 'steps', label: '步骤' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}

export const baiduMapWeatherDefinition: WorkflowToolDefinition = {
  id: baiduMapWeatherToolId,
  label: '天气查询',
  ...mapProvider,
  tool_name: 'weather',
  tool_label: '天气查询',
  settings: [],
  parameters: [
    {
      key: 'district_id',
      label: '行政区划代码',
      description: '天气查询使用的 6 位行政区划代码。已知编码时优先填写该参数。',
      valueType: 'variable',
      default: '',
      placeholder: '可选，例如上游变量 district_id'
    },
    {
      key: 'region',
      label: '城市或区域',
      description: '没有行政区划代码时填写城市或区县名称，插件会先解析为行政区划代码或经纬度。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 city'
    }
  ],
  outputVariables: [
    { name: 'weather_text', type: 'String' },
    { name: 'temperature', type: 'String' },
    { name: 'forecast', type: 'Array[Object]' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'district_id', label: '区划代码' },
      { key: 'region', label: '城市' }
    ],
    outputFields: [
      { key: 'weather_text', label: '天气' },
      { key: 'temperature', label: '温度' },
      { key: 'forecast', label: '预报' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}
