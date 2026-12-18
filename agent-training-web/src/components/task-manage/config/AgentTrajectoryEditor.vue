<template>
  <section class="trajectory" aria-label="Agent 调用过程">
    <el-form-item label="取证 Agent">
      <el-select v-model="rule.agentId" aria-label="取证 Agent" :disabled="disabled" no-data-text="请先在参考流程添加 Agent">
        <el-option v-for="item in agents" :key="item.id" :label="item.title || item.id" :value="item.id" />
      </el-select>
    </el-form-item>
    <el-form-item label="工具调用上限">
      <el-input-number :model-value="rule.maxCalls" :min="1" :max="5" :precision="0" :controls="false"
        placeholder="留空严格匹配" aria-label="工具调用上限" :disabled="disabled" @change="rule.maxCalls = $event ?? undefined" />
    </el-form-item>
    <el-form-item label="决策总 token 上限">
      <el-input-number :model-value="rule.maxTokens" :min="1" :max="1000000" :precision="0" :controls="false"
        placeholder="不限" aria-label="决策总 token 上限" :disabled="disabled" @change="rule.maxTokens = $event ?? undefined" />
    </el-form-item>
    <p>输出须直接引用该 Agent 的 text。设置调用上限后，可额外调用工具，但须按顺序完成所列步骤。</p>
    <fieldset v-for="(path, index) in rule.paths" :key="index">
      <legend>路径 {{ index + 1 }}</legend>
      <section v-for="(step, position) in path" :key="position" class="action">
        <el-form-item :label="'第 ' + (position + 1) + ' 步'">
          <el-select :model-value="step.tool" aria-label="预期工具" :disabled="disabled" :loading="loading"
            no-data-text="该 Agent 没有可选工具" @change="choose(step, $event)">
            <el-option v-for="name in available" :key="name" :value="name" :label="name" :disabled="!catalog.has(name)" />
          </el-select>
        </el-form-item>
        <p v-if="step.tool && !loading && (!available.includes(step.tool) || !catalog.has(step.tool))" role="alert">
          当前 Agent 无法使用 {{ step.tool }}，请检查配置或重新选工具。
        </p>
        <el-form-item v-for="(type, name) in catalog.get(step.tool)?.inputs" :key="name" :label="String(name)">
          <el-input-number v-if="type === 'number'" :model-value="Number(step.arguments[name])" :controls="false"
            :aria-label="String(name)" :disabled="disabled" @change="step.arguments[name] = $event ?? 0" />
          <el-switch v-else-if="type === 'boolean'" :model-value="step.arguments[name] === true"
            :aria-label="String(name)" :disabled="disabled" @change="step.arguments[name] = Boolean($event)" />
          <el-select v-else-if="type === 'array[string]'" :model-value="step.arguments[name]" multiple allow-create filterable
            default-first-option :disabled="disabled" :multiple-limit="32" placeholder="逐项输入并回车"
            :aria-label="String(name)" @change="step.arguments[name] = $event" />
          <el-input v-else :model-value="String(step.arguments[name] ?? '')" :aria-label="String(name)" :disabled="disabled"
            @update:model-value="step.arguments[name] = $event" />
        </el-form-item>
        <el-form-item v-if="step.tool.startsWith('mcp.')" label="模拟返回的文本" class="wide">
          <el-input v-model="step.response" type="textarea" :rows="2" maxlength="4000" :disabled="disabled"
            aria-label="模拟返回的文本" placeholder="只在本用例内提供给 Agent，不调用第三方" />
        </el-form-item>
        <el-form-item v-if="citable(step.tool).length" label="答案须引用">
          <el-select :model-value="step.cite" clearable placeholder="可选" aria-label="答案须引用" :disabled="disabled"
            @change="step.cite = $event || undefined">
            <el-option v-for="field in citable(step.tool)" :key="field" :value="field" :label="field" />
          </el-select>
        </el-form-item>
        <el-button v-if="path.length > 1" text type="danger" :disabled="disabled" @click="path.splice(position, 1)">移除步骤</el-button>
      </section>
      <el-button size="small" :disabled="disabled || path.length >= (rule.maxCalls ?? 5)" @click="path.push(blank())">添加步骤</el-button>
      <el-button v-if="rule.paths.length > 1" text type="danger" :disabled="disabled" @click="rule.paths.splice(index, 1)">移除路径</el-button>
    </fieldset>
    <el-button class="wide" plain size="small" :disabled="disabled || rule.paths.length >= 6" @click="rule.paths.push([blank()])">
      添加等价路径
    </el-button>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { TrajectoryAction, TrajectoryRule } from '@/api/taskManageApi'
import type { WorkflowToolCatalog } from '@/utils/workflowGraphSpec'

const props = defineProps<{
  agents: Array<{ id: string; title: string; tools: string[] }>
  catalog: WorkflowToolCatalog
  loading: boolean
  rule: TrajectoryRule
  disabled: boolean
}>()
const available = computed(() => props.agents.find(agent => agent.id === props.rule.agentId)?.tools ?? [])

function blank(): TrajectoryAction { return { tool: '', arguments: {} } }

function citable(name: string) {
  const fields = props.catalog.get(name)?.outputs ?? {}
  return Object.keys(fields).filter(field => ['number', 'string'].includes(fields[field] ?? ''))
}

function choose(step: TrajectoryAction, tool: string) {
  if (step.tool === tool) return
  // 参数和引用字段属于签名，不能随工具切换带到新步骤。
  step.tool = tool
  delete step.response
  delete step.cite
  const inputs = props.catalog.get(tool)?.inputs ?? {}
  step.arguments = Object.fromEntries(Object.entries(inputs).map(([key, type]) => [key,
    type === 'boolean' ? false : type === 'number' ? 0 : type === 'array[string]' ? [] : key === 'op' ? '+' : '',
  ]))
}
</script>

<style scoped>
.trajectory, .action {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(130px, 100%), 1fr));
  gap: 8px;
  align-items: end;
}
.trajectory :deep(.el-input-number) { width: 100%; }
.trajectory p, .wide, fieldset { grid-column: 1 / -1; }
.trajectory p { margin: 0; color: var(--text-color-secondary); font-size: 12px; }
fieldset {
  margin: 0;
  min-width: 0;
  padding: 10px;
  border: 1px solid var(--card-border);
  border-radius: 8px;
}
.action { margin-bottom: 10px; }
</style>
