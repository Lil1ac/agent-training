/**
 * Agent 节点内置工具定义：供属性面板「工具列表」下拉选择与模板生成。
 * 后续可在此目录增加其他 tools 模块（如 otherTools.ts）统一从 @/tools 引用。
 */

export interface AgentToolOption {
  id: string
  label: string
  template: () => Record<string, any>
}

export const BUILDIN_AGENT_TOOLS: AgentToolOption[] = [
  {
    id: 'time/current_time',
    label: '获取当前时间',
    template: () => ({
      provider_name: 'time',
      provider_show_name: 'time',
      type: 'builtin',
      tool_name: 'current_time',
      tool_label: '获取当前时间',
      tool_description: '一个用于获取当前时间的工具。',
      settings: {
        format: { value: { type: 'mixed', value: '%Y-%m-%d %H:%M:%S' } },
        timezone: { value: { type: 'constant', value: 'Asia/Shanghai' } }
      },
      parameters: {},
      enabled: true,
      extra: { description: '一个用于获取当前时间的工具。' }
    })
  }
]

/** 当前时间工具的时区选项（与 time/current_time 配套） */
export const TIMEZONE_OPTIONS = [
  { value: 'Asia/Shanghai', label: '亚洲/上海' },
  { value: 'UTC', label: 'UTC' }
]
