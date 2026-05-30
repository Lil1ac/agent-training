/**
 * 适配工具：获取当前时间
 * 与 Dify 内置 time/current_time 一致，tool_configurations 为 { format: { type, value }, timezone: { type, value } }
 */
import type { WorkflowToolDefinition } from '../types'

export const currentTimeToolId = 'time/current_time'

/** 时区选项（与 Dify paramSchemas 常用项一致），Agent 节点与工作流工具共用 */
export const TIMEZONE_OPTIONS = [
  { value: 'UTC', label: 'UTC' },
  { value: 'Asia/Shanghai', label: '亚洲/上海' },
  { value: 'Asia/Tokyo', label: '亚洲/东京' },
  { value: 'Asia/Singapore', label: '亚洲/新加坡' },
  { value: 'Asia/Seoul', label: '亚洲/首尔' },
  { value: 'Asia/Dubai', label: '亚洲/迪拜' },
  { value: 'Asia/Kolkata', label: '亚洲/加尔各答' },
  { value: 'Asia/Ho_Chi_Minh', label: '亚洲/胡志明市' },
  { value: 'Europe/London', label: '欧洲/伦敦' },
  { value: 'Europe/Berlin', label: '欧洲/柏林' },
  { value: 'Europe/Moscow', label: '欧洲/莫斯科' },
  { value: 'America/New_York', label: '美洲/纽约' },
  { value: 'America/Los_Angeles', label: '美洲/洛杉矶' },
  { value: 'America/Chicago', label: '美洲/芝加哥' },
  { value: 'America/Sao_Paulo', label: '美洲/圣保罗' },
  { value: 'Australia/Sydney', label: '澳大利亚/悉尼' },
  { value: 'Pacific/Auckland', label: '太平洋/奥克兰' },
  { value: 'Africa/Cairo', label: '非洲/开罗' }
]

export const currentTimeDefinition: WorkflowToolDefinition = {
  id: currentTimeToolId,
  label: '获取当前时间',
  provider_id: 'time',
  provider_type: 'builtin',
  provider_name: 'time',
  tool_name: 'current_time',
  tool_label: '获取当前时间',
  settings: [
    {
      key: 'format',
      label: '格式',
      description: 'strftime 标准的时间格式。',
      valueType: 'mixed',
      default: '%Y-%m-%d %H:%M:%S',
      placeholder: '%Y-%m-%d %H:%M:%S'
    },
    {
      key: 'timezone',
      label: '时区',
      valueType: 'constant',
      default: 'Asia/Shanghai',
      options: TIMEZONE_OPTIONS,
      placeholder: 'UTC'
    }
  ],
  parameters: [],
  /** 执行流卡片：展示格式、时区与输出（Dify 实际返回 text/files/json，以 text 为主） */
  card: {
    inputFields: [
      { key: 'format', label: '格式' },
      { key: 'timezone', label: '时区' }
    ],
    outputFields: [
      { key: 'text', label: '当前时间' }
    ]
  }
}
