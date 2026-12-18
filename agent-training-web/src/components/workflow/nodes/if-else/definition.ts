import { branchSummary } from '../shared/conditions'
import { branchHandles } from '@/utils/workflowGraphSpec'
import * as meta from './meta'
import Config from './Config.vue'
import { defineNode } from '../shared/defineNode'

export const definition = defineNode(meta, {
  configComponent: Config,
  canvasSummary(data) {
    return branchSummary(data.cases)
  },
  sourceHandles(data) {
    return branchHandles(data.cases)
  },
  sidebar: { category: 'branch', draggable: true }
})
