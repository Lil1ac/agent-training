import type { Component } from 'vue'
import { Cpu, ChatLineSquare, Edit, Monitor, Document, Connection, List, Tickets, Collection, SetUp } from '@element-plus/icons-vue'
import { workflowExits } from '@/utils/workflowGraphSpec'
import { defineNode } from './shared/defineNode'
import ActionConfig from './shared/NativeActionConfig.vue'
import DataConfig from './shared/NativeDataConfig.vue'
import DocumentConfig from './document-extractor/Config.vue'
import AssignerConfig from './assigner/Config.vue'

// 同类动作共用参数面板，默认参数、输出和摘要由工作流协议定义。
function action(type: string, label: string, icon: Component, category: string, configComponent: Component) {
  return defineNode({ type, label, icon, defaultData: () => ({ type, title: label }) }, {
    configComponent,
    sidebar: { category, draggable: true },
    sourceHandles: (data) => workflowExits({ data }),
    canvasSummary: (data) => {
      if (type === 'question-classifier') return [(data.classes?.length ?? 0) + ' 个分类']
      if (type === 'parameter-extractor') return [(data.parameters?.length ?? 0) + ' 个字段']
      if (type === 'assigner') return [(data.items?.length ?? 0) + ' 项赋值']
      return []
    }
  })
}

export const agentDefinition = action('agent', 'Agent', Cpu, 'llm', ActionConfig)
export const answerDefinition = action('answer', '回答', ChatLineSquare, 'answer', DataConfig)
export const assignerDefinition = action('assigner', '变量赋值', Edit, 'data', AssignerConfig)
export const codeDefinition = action('code', '代码计算', Monitor, 'data', DataConfig)
export const documentExtractorDefinition = action('document-extractor', '读取文档', Document, 'data', DocumentConfig)
export const httpRequestDefinition = action('http-request', 'HTTP 请求', Connection, 'tool-request', ActionConfig)
export const listOperatorDefinition = action('list-operator', '列表操作', List, 'data', DataConfig)
export const parameterExtractorDefinition = action('parameter-extractor', '参数提取', Tickets, 'data', ActionConfig)
export const questionClassifierDefinition = action('question-classifier', '问题分类', Collection, 'branch', ActionConfig)
export const toolDefinition = action('tool', '工具', SetUp, 'tool-request', ActionConfig)
