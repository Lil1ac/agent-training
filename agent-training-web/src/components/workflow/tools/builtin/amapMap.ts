import type { WorkflowToolDefinition } from '../types'

export const amapMapSearchPlacesToolId = 'langgenius/amap_map_tool/amap_map/search_places'
export const amapMapGeocodeToolId = 'langgenius/amap_map_tool/amap_map/geocode'
export const amapMapDirectionsToolId = 'langgenius/amap_map_tool/amap_map/directions'
export const amapMapWeatherToolId = 'langgenius/amap_map_tool/amap_map/weather'

const PROVIDER_ID = 'langgenius/amap_map_tool/amap_map'

const mapProvider = {
  provider_id: PROVIDER_ID,
  provider_type: 'builtin' as const,
  provider_name: PROVIDER_ID
}

export const amapMapSearchPlacesDefinition: WorkflowToolDefinition = {
  id: amapMapSearchPlacesToolId,
  label: '高德地点搜索',
  ...mapProvider,
  tool_name: 'search_places',
  tool_label: '地点搜索',
  settings: [],
  parameters: [
    {
      key: 'keywords',
      label: '搜索关键词',
      description: '要搜索的 POI 关键词，例如景点、博物馆、餐厅。不要把数量填在这里。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 interests'
    },
    {
      key: 'city',
      label: '城市',
      description: '用于限定搜索范围的城市，例如杭州、上海。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 city'
    },
    {
      key: 'limit',
      label: '返回数量',
      description: '本地限制返回地点数量，只能填写 1-20 的整数。',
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
      { key: 'keywords', label: '关键词' },
      { key: 'city', label: '城市' },
      { key: 'limit', label: '数量' }
    ],
    outputFields: [
      { key: 'summary', label: '摘要' },
      { key: 'places', label: '地点列表' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}

export const amapMapGeocodeDefinition: WorkflowToolDefinition = {
  id: amapMapGeocodeToolId,
  label: '高德地址转坐标',
  ...mapProvider,
  tool_name: 'geocode',
  tool_label: '地址转坐标',
  settings: [],
  parameters: [
    {
      key: 'address',
      label: '地址',
      description: '结构化地址或地标名称，例如杭州西湖、北京市朝阳区阜通东大街6号。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 address'
    },
    {
      key: 'city',
      label: '城市',
      description: '可选城市，用于提高地理编码准确度。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 city'
    }
  ],
  outputVariables: [
    { name: 'location', type: 'String' },
    { name: 'formatted_address', type: 'String' },
    { name: 'adcode', type: 'String' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'address', label: '地址' },
      { key: 'city', label: '城市' }
    ],
    outputFields: [
      { key: 'location', label: '坐标' },
      { key: 'formatted_address', label: '标准地址' },
      { key: 'adcode', label: '区域编码' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}

export const amapMapDirectionsDefinition: WorkflowToolDefinition = {
  id: amapMapDirectionsToolId,
  label: '高德路线规划',
  ...mapProvider,
  tool_name: 'directions',
  tool_label: '路线规划',
  settings: [],
  parameters: [
    {
      key: 'origin',
      label: '起点坐标',
      description: '高德经纬度坐标，格式为 经度,纬度。地址路线请先使用地址转坐标。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 origin_location'
    },
    {
      key: 'destination',
      label: '终点坐标',
      description: '高德经纬度坐标，格式为 经度,纬度。地址路线请先使用地址转坐标。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 destination_location'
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
    },
    {
      key: 'city',
      label: '起点城市',
      description: '公交模式必填；其他模式可留空。',
      valueType: 'variable',
      default: '',
      placeholder: '公交模式请选择起点城市变量'
    },
    {
      key: 'cityd',
      label: '终点城市',
      description: '公交模式必填；其他模式可留空。',
      valueType: 'variable',
      default: '',
      placeholder: '公交模式请选择终点城市变量'
    }
  ],
  outputVariables: [
    { name: 'route_summary', type: 'String' },
    { name: 'distance', type: 'String' },
    { name: 'duration', type: 'String' },
    { name: 'steps', type: 'Array[String]' },
    { name: 'raw_result', type: 'Object' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'origin', label: '起点' },
      { key: 'destination', label: '终点' },
      { key: 'mode', label: '方式' },
      { key: 'city', label: '起点城市' },
      { key: 'cityd', label: '终点城市' }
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

export const amapMapWeatherDefinition: WorkflowToolDefinition = {
  id: amapMapWeatherToolId,
  label: '高德天气查询',
  ...mapProvider,
  tool_name: 'weather',
  tool_label: '天气查询',
  settings: [],
  parameters: [
    {
      key: 'city',
      label: '城市或 adcode',
      description: '城市名称或高德 adcode，一次只查询一个城市。',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量，例如 city'
    }
  ],
  outputVariables: [
    { name: 'weather_text', type: 'String' },
    { name: 'temperature', type: 'String' },
    { name: 'forecast', type: 'Array[Object]' },
    { name: 'raw_result', type: 'Object' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'city', label: '城市' }
    ],
    outputFields: [
      { key: 'weather_text', label: '天气' },
      { key: 'temperature', label: '温度' },
      { key: 'forecast', label: '预报' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}
