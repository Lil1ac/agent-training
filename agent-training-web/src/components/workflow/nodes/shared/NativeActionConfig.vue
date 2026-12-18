<template>
  <div class="native-action" v-loading="loading">
    <el-alert v-if="error && !structured" title="暂时无法加载节点能力" type="warning" :closable="false">
      <el-button link type="primary" @click="load">重新加载</el-button>
    </el-alert>
    <template v-if="agent || structured">
      <ModelSelectAndConfig
        :select-label="agent ? '决策模型' : '模型'"
        :selection="{ provider: formData.model?.provider, model: formData.model?.name }"
        :completion-params="formData.model?.completion_params"
        :disabled="!canEdit('data.model')"
        @select="selectModel"
        @update:completion-params="updateField('data.model', { ...formData.model, completion_params: $event })"
      />
      <el-form-item label="任务指令">
        <el-input type="textarea" :rows="3" :maxlength="agent ? 4000 : 2000" :disabled="!canEdit('data.instruction')"
          :model-value="formData.instruction" :placeholder="agent ? '说明目标、工具使用条件和回答要求' : '可补充业务规则，系统会自动约束输出格式'"
          @update:model-value="updateField('data.instruction', $event)" />
      </el-form-item>
      <el-form-item label="问题">
        <el-input type="textarea" :rows="3" maxlength="8000" :disabled="!canEdit('data.query')"
          :model-value="formData.query" placeholder="请输入问题或插入上游变量"
          :class="{ 'variable-drop-target': canInsertQuery }" @dragover="drag.over($event,canInsertQuery)" @drop="dropQuery"
          @update:model-value="updateField('data.query', $event)" />
        <el-select v-if="variableGroups.length" placeholder="插入变量" :model-value="undefined" filterable
          :disabled="!canEdit('data.query')" @change="insertVariable">
          <el-option-group v-for="group in variableGroups" :key="group.id" :label="group.label">
            <el-option v-for="opt in group.options" :key="opt.value" :label="opt.label" :value="group.id + '.' + opt.value" />
          </el-option-group>
        </el-select>
      </el-form-item>
      <NativeModelSchema v-if="structured" :form-data="formData" :can-edit="canEdit" :update-field="updateField" />
      <el-form-item v-if="agent" label="允许使用的工具">
        <el-select multiple :multiple-limit="8" :model-value="allowed" :disabled="!canEdit('data.tools')" placeholder="至少选择一个工具"
          @update:model-value="updateField('data.tools', $event)">
          <el-option v-for="tool in capabilities?.tools" :key="tool.name" :label="toolLabel(tool.name)"
            :value="tool.name" :title="tool.description" />
        </el-select>
      </el-form-item>
      <p v-if="agent && allowed.some(isExternal)" class="hint">模型可以把参数发送给选中的第三方工具。请勿输入敏感信息。</p>
      <NativeChatWindow v-if="agent && (isChatWorkflow || practice)" :value="formData.history_turns"
        :disabled="!canEdit('data.history_turns')" @change="updateField('data.history_turns', $event)" />
      <el-form-item v-if="agent" label="最大决策轮数">
        <el-input-number :min="1" :max="6" :step="1" step-strictly :model-value="formData.max_steps ?? DEFAULT_AGENT_STEPS"
          :disabled="!canEdit('data.max_steps')" @change="updateField('data.max_steps', $event ?? DEFAULT_AGENT_STEPS)" />
        <p class="hint">每轮调用一次模型，最后一轮只允许给出答案。</p>
      </el-form-item>
      <el-form-item v-if="agent" label="上下文上限（字节）">
        <el-input-number :min="4096" :max="64000" :step="1024" :precision="0"
          :model-value="formData.context_bytes ?? DEFAULT_AGENT_CONTEXT_BYTES" :disabled="!canEdit('data.context_bytes')"
          @change="updateField('data.context_bytes', $event ?? DEFAULT_AGENT_CONTEXT_BYTES)" />
        <p class="hint">按 UTF-8 计。长结果保留摘要，回读原文占一轮决策。</p>
      </el-form-item>
    </template>
    <template v-else>
      <el-form-item :label="http ? '教学端点' : '平台工具'">
        <el-select :model-value="selection" :disabled="!canEdit(http ? 'data.endpoint' : 'data.tool')"
          :placeholder="http ? '选择已注册的端点' : '选择工具'" @change="selectAction">
          <el-option v-for="option in choices" :key="option.name" :value="option.name" :label="option.label" />
        </el-select>
        <p v-if="http && capabilities && !choices.length" class="hint">当前环境还没有开放教学端点。</p>
        <p v-else-if="http" class="hint">地址与请求方法由管理员配置。请求超时后不会自动重发。</p>
        <p v-else-if="signature" class="hint">{{ signature.description }}</p>
        <p v-if="!http && isExternal(selection)" class="hint">第三方工具会收到以下参数，请勿发送敏感信息。</p>
      </el-form-item>
      <el-alert v-if="selection && capabilities && !selected" type="warning" :closable="false"
        title="原配置已不可用，请重新选择" />
      <section v-for="arg in argumentsList" :key="arg.key + ':' + selection" class="argument"
        :class="{ 'variable-drop-target':canBind(arg.type) }" @dragover="drag.over($event,canBind(arg.type))"
        @drop="dropArgument($event,arg.key,arg.type)">
        <div class="argument-heading">
          <label>{{ labels[arg.key] ?? arg.key }}</label>
          <el-radio-group :model-value="isRef(arg.key)" size="small" :disabled="!canEdit('data.arguments')"
            @change="setArgument(arg.key, $event ? { ref: ['', ''] } : initial(arg.key, arg.type))">
            <el-radio-button :value="false">常量</el-radio-button>
            <el-radio-button :value="true">变量</el-radio-button>
          </el-radio-group>
        </div>
        <el-select v-if="isRef(arg.key)" filterable :model-value="reference(arg.key)" :disabled="!canEdit('data.arguments')"
          :placeholder="'选择上游变量 · ' + arg.type" no-data-text="请先连接有对应输出的上游节点"
          @change="setArgument(arg.key, { ref: $event.split('.') })">
          <el-option-group v-for="group in compatible(arg.type)" :key="group.id" :label="group.label">
            <el-option v-for="opt in group.options" :key="opt.value"
              :label="group.label + ' · ' + opt.label" :value="group.id + '.' + opt.value" />
          </el-option-group>
        </el-select>
        <el-switch v-else-if="arg.type === 'boolean'" :model-value="args[arg.key] === true"
          :disabled="!canEdit('data.arguments')" @change="setArgument(arg.key, $event)" />
        <el-input-number v-else-if="arg.type === 'number'" :model-value="args[arg.key] ?? 0"
          :disabled="!canEdit('data.arguments')" @change="setArgument(arg.key, $event ?? 0)" />
        <el-select v-else-if="selection === 'math.calculate' && arg.key === 'op'" :model-value="args.op"
          :disabled="!canEdit('data.arguments')" @change="setArgument('op', $event)">
          <el-option v-for="op in ['+', '-', '*', '/']" :key="op" :label="op" :value="op" />
        </el-select>
        <el-select v-else-if="arg.type === 'array[string]'" :model-value="args[arg.key] ?? []" multiple
          filterable allow-create default-first-option :multiple-limit="32" placeholder="逐项输入并回车"
          :disabled="!canEdit('data.arguments')" @change="setArgument(arg.key, $event)" />
        <el-input v-else :type="arg.key === 'text' ? 'textarea' : 'text'" :model-value="args[arg.key]"
          :disabled="!canEdit('data.arguments')" :maxlength="arg.key === 'separator' ? 64 : 4000"
          @update:model-value="setArgument(arg.key, $event)" />
      </section>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import labApi from '@/api/labApi'
import type { WorkflowModel } from '@/api/modelCatalogApi'
import { toolLabel } from '../../nodeGuide'
import { usePracticeContext } from '../../composables/usePracticeContext'
import { DEFAULT_AGENT_CONTEXT_BYTES, DEFAULT_AGENT_STEPS, type WorkflowCapabilities } from '@/utils/workflowGraphSpec'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'
import { useVariableDrag } from '../../composables/useVariableDrag'
import { completionForModel } from '@/config/modelParameters'
import ModelSelectAndConfig from './ModelSelectAndConfig.vue'
import NativeModelSchema from './NativeModelSchema.vue'
import NativeChatWindow from './NativeChatWindow.vue'

defineOptions({ inheritAttrs: false })
const practice = usePracticeContext()
const props = defineProps<{
  isChatWorkflow?: boolean
  formData: Record<string, any>
  variableGroups: VariableGroup[]
  canEdit: (path: string) => boolean
  updateField: (path: string, value: any) => void
}>()
const loading = ref(false)
const error = ref(false)
const capabilities = ref<WorkflowCapabilities>()
async function load() {
  loading.value = true
  error.value = false
  try {
    const data = await labApi.getWorkflowCapabilities()
    if (!Array.isArray(data?.tools) || !Array.isArray(data?.endpoints)) throw new Error()
    capabilities.value = data
  } catch {
    error.value = true
  } finally {
    loading.value = false
  }
}
const structured = computed(() => ['question-classifier', 'parameter-extractor'].includes(props.formData.type))
// 属性面板在切换节点时复用组件。纯结构化模型无需加载工具和端点。
onMounted(() => { if (!structured.value) void load() })

const agent = computed(() => props.formData.type === 'agent')
const http = computed(() => props.formData.type === 'http-request')
const allowed = computed(() => (Array.isArray(props.formData.tools) ? props.formData.tools : [])
  .filter((name: unknown) => typeof name === 'string'))
const selection = computed(() => http.value ? props.formData.endpoint : props.formData.tool)
const signature = computed(() => capabilities.value?.tools.find(t => t.name === selection.value))
const endpoint = computed(() => capabilities.value?.endpoints.find(e => e.name === selection.value))
const selected = computed(() => http.value ? endpoint.value : signature.value)
const choices = computed(() => http.value
  ? (capabilities.value?.endpoints ?? []).map(e => ({ name: e.name, label: e.method + ' · ' + e.name }))
  : (capabilities.value?.tools ?? [])
    .filter(t => !practice.value || !t.name.startsWith('mcp.'))
    .map(t => ({ name: t.name, label: toolLabel(t.name) })))
const labels: Record<string, string> = { text: '文本', items: '文本列表', separator: '分隔符', left: '左操作数', right: '右操作数', op: '运算符' }
const argumentsList = computed(() => http.value
  ? (endpoint.value?.parameters ?? []).map(key => ({ key, type: '标量' }))
  : Object.entries(signature.value?.inputs ?? {}).map(([key, type]) => ({ key, type })))
const args = computed<Record<string, any>>(() => props.formData.arguments ?? {})
function isExternal(name: unknown) { return typeof name === 'string' && name.startsWith('mcp.') }
function initial(key: string, type: string) {
  if (type === 'boolean') return false
  if (type === 'number') return 0
  if (type === 'array[string]') return []
  if (!http.value && key === 'op') return '+'
  return !http.value && key === 'separator' ? ',' : ''
}
function selectAction(name: string) {
  if (name === selection.value) return
  // 参数属于签名。切换端点后不可将旧参数或变量误发到新端点。
  props.updateField(http.value ? 'data.endpoint' : 'data.tool', name)
  props.updateField('data.arguments', Object.fromEntries(argumentsList.value.map(a => [a.key, initial(a.key, a.type)])))
}
function isRef(key: string) { return Array.isArray(args.value[key]?.ref) }
function reference(key: string) {
  const pair = args.value[key]?.ref
  return pair?.[0] && pair?.[1] ? pair.join('.') : undefined
}
function setArgument(key: string, value: unknown) {
  props.updateField('data.arguments', { ...args.value, [key]: value })
}
function compatible(type: string) {
  return props.variableGroups.map(group => ({ ...group, options: group.options.filter(opt => {
    const actual = (opt.type ?? 'String').toLowerCase()
    return type === '标量' ? ['string', 'number', 'boolean'].includes(actual) : actual === type
  }) })).filter(group => group.options.length)
}
function selectModel(selection: WorkflowModel) {
  props.updateField('data.model', { provider: selection.provider, name: selection.model, mode: 'chat',
    completion_params: completionForModel(selection.provider, selection.model, props.formData.model?.completion_params) })
}
const drag=useVariableDrag()
const canInsertQuery=computed(() => props.canEdit('data.query') && !!drag.match(props.variableGroups))
function dropQuery(e:DragEvent) {
  const item=drag.take(e, props.canEdit('data.query') ? props.variableGroups : [])
  if (item) insertVariable(item.node+'.'+item.key)
}
function canBind(type:string) {
  return props.canEdit('data.arguments') && !!drag.match(compatible(type))
}
function dropArgument(e:DragEvent, key:string, type:string) {
  const item=drag.take(e, props.canEdit('data.arguments') ? compatible(type) : [])
  if (item) setArgument(key, {ref:[item.node,item.key]})
}
function insertVariable(value: string) {
  props.updateField('data.query', (props.formData.query ?? '') + '{{#' + value + '#}}')
}
</script>

<style scoped>
.native-action { min-height: 100px; }
.argument { margin-block: 16px; }
.argument-heading { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 8px; }
.argument-heading label { color: var(--el-text-color-regular); font-weight: 500; overflow-wrap: anywhere; }
.native-action :deep(.model-select-and-config) { margin-bottom: 16px; }
.native-action :deep(.model-select-and-config .el-form-item) { margin-bottom: 4px; }
.hint { width: 100%; margin: 6px 0 0; font-size: 12px; line-height: 1.55; color: var(--el-text-color-secondary); }
.native-action :deep(.el-textarea + .el-select) { margin-top: 8px; }
</style>
