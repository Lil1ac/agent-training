<template>
  <div class="tool-node-config">
    <p class="form-tip">在节点内选择工具后，展示该工具的配置（与 Dify 一致）。</p>

    <div class="section">
      <h4>选择工具</h4>
      <el-select
        v-model="selectedToolId"
        placeholder="请选择工具"
        style="width: 100%"
        :disabled="!canEdit('data.tool_name')"
        clearable
        @change="onToolSelect"
      >
        <el-option
          v-for="t in workflowToolsList"
          :key="t.id"
          :label="t.label"
          :value="t.id"
        />
      </el-select>
    </div>

    <template v-if="activeTool">
      <!-- 设置：根据工具定义的 settings 渲染 -->
      <div v-if="activeTool.settings?.length" class="section">
        <h4>设置</h4>
        <div v-for="setting in activeTool.settings" :key="setting.key" class="setting-row">
          <div class="setting-label">
            <span>{{ setting.label }}</span>
            <el-tooltip v-if="setting.description" :content="setting.description" placement="top">
              <el-icon class="help-icon"><QuestionFilled /></el-icon>
            </el-tooltip>
          </div>
          <p v-if="setting.description" class="setting-desc">{{ setting.description }}</p>
          <template v-if="setting.valueType === 'variable'">
            <VariableSelector
              :model-value="getSettingValueSelector(setting.key)"
              :source-nodes="sourceNodes"
              @update:model-value="(v: [string, string]) => setSettingValue(setting.key, 'variable', v)"
            />
          </template>
          <el-select
            v-else-if="setting.options?.length"
            v-model="settingsValues[setting.key]"
            :placeholder="setting.placeholder"
            style="width: 100%"
            :disabled="!canEdit('data.tool_configurations')"
            @change="emitToolConfigurations"
          >
            <el-option
              v-for="opt in setting.options"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>
          <el-input
            v-else
            v-model="settingsValues[setting.key]"
            :placeholder="setting.placeholder ?? setting.default"
            :disabled="!canEdit('data.tool_configurations')"
            @change="emitToolConfigurations"
          />
        </div>
      </div>

      <!-- 工具参数（部分工具有） -->
      <div v-if="activeTool.parameters?.length" class="section">
        <div class="section-header">
          <h4>工具参数</h4>
        </div>
        <div v-for="param in activeTool.parameters" :key="param.key" class="setting-row">
          <div class="setting-label">{{ param.label }}</div>
          <p v-if="param.description" class="setting-desc">{{ param.description }}</p>
          <template v-if="param.valueType === 'variable'">
            <VariableSelector
              :model-value="getParamValueSelector(param.key)"
              :source-nodes="sourceNodes"
              @update:model-value="(v: [string, string]) => setParamValue(param.key, 'variable', v)"
            />
          </template>
          <el-select
            v-else-if="param.options?.length"
            v-model="paramsValues[param.key]"
            :placeholder="param.placeholder"
            style="width: 100%"
            :disabled="!canEdit('data.tool_parameters')"
            @change="emitToolParameters"
          >
            <el-option
              v-for="opt in param.options"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>
          <el-input-number
            v-else-if="param.inputType === 'number'"
            v-model="paramsValues[param.key]"
            style="width: 100%"
            :min="0"
            :step="1"
            :controls="true"
            controls-position="right"
            :disabled="!canEdit('data.tool_parameters')"
            @change="emitToolParameters"
          />
          <template v-else-if="param.valueType === 'mixed'">
            <div class="textarea-with-insert">
              <VariableChipInput
                :ref="(el: any) => { if (el) paramChipRefs[param.key] = el }"
                :model-value="String(paramsValues[param.key] ?? '')"
                :variable-groups="variableGroups"
                :placeholder="param.placeholder ?? param.default ?? '输入文本或插入 {{#节点.变量#}}'"
                :disabled="!canEdit('data.tool_parameters')"
                :rows="2"
                @update:model-value="(v: string) => { paramsValues[param.key] = v; emitToolParameters() }"
              />
              <el-popover
                :visible="!!insertVarPopoverForParam[param.key]"
                placement="bottom-start"
                :width="300"
                trigger="manual"
                popper-class="prompt-variable-popover"
              >
                <template #reference>
                  <el-button link type="primary" size="small" class="btn-insert-var btn-insert-var--icon-only" :disabled="!canEdit('data.tool_parameters')" title="插入变量" @click="openInsertVarForParam(param.key)">
                    <el-icon><Operation /></el-icon>
                  </el-button>
                </template>
                <InsertVariablePopover
                  :variable-groups="variableGroups"
                  @select="(nodeId: string, varKey: string) => insertVarIntoParam(param.key, nodeId, varKey)"
                  @close="closeInsertVarForParam(param.key)"
                />
              </el-popover>
            </div>
          </template>
          <el-input
            v-else
            v-model="paramsValues[param.key]"
            :placeholder="param.placeholder ?? param.default"
            :disabled="!canEdit('data.tool_parameters')"
            @change="emitToolParameters"
          />
        </div>
      </div>
    </template>

    <!-- 未选择已适配工具时显示占位 -->
    <div v-else-if="selectedToolId === '' && hasLegacyToolData" class="section">
      <p class="form-tip">当前节点为未在本地注册的工具，仅可编辑原始数据或重新选择上方已适配工具。</p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed, reactive, nextTick } from 'vue'
import { QuestionFilled, Operation } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import VariableChipInput from '../shared/VariableChipInput.vue'
import InsertVariablePopover from '../shared/InsertVariablePopover.vue'
import {
  getWorkflowToolsList,
  getWorkflowToolById,
  resolveWorkflowToolId
} from '../../tools'
import type { DifyToolSettingValue, ToolSettingDef, WorkflowToolDefinition } from '../../tools'
import { usePromptVariableGroups } from '../../composables/usePromptVariableGroups'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

const formData = computed(() => props.formData ?? {})

const workflowToolsList = getWorkflowToolsList()

const selectedToolId = ref('')

/** 当前选中的本地工具定义 */
const currentTool = computed(() =>
  selectedToolId.value ? getWorkflowToolById(selectedToolId.value) : undefined
)

/** 导入 Dify 原生 MCP DSL 时，优先用节点自带 paramSchemas 回显配置。 */
const schemaBackedTool = computed(() => buildToolFromParamSchemas(formData.value))

const activeTool = computed(() => currentTool.value ?? schemaBackedTool.value)

/** 是否有旧数据（未在注册表中的工具） */
const hasLegacyToolData = computed(() => {
  const fd = formData.value
  return !!(fd.tool_name || fd.provider_name)
})

/** 设置项当前值（常量/mixed）key -> string */
const settingsValues = ref<Record<string, string>>({})
/** 设置项为 variable 时的值 key -> [nodeId, varKey] */
const settingsSelectors = ref<Record<string, [string, string]>>({})
/** 参数项（同上） */
const paramsValues = ref<Record<string, string | number>>({})
const paramsSelectors = ref<Record<string, [string, string]>>({})

// ── 混合参数变量插入支持 ──
const sourceNodesRef = computed(() => props.sourceNodes ?? [])
const { promptVariableGroups: variableGroups } = usePromptVariableGroups(sourceNodesRef)
const paramChipRefs = ref<Record<string, InstanceType<typeof VariableChipInput> | null>>({})
const insertVarPopoverForParam = reactive<Record<string, boolean>>({})

function openInsertVarForParam(key: string) {
  insertVarPopoverForParam[key] = true
}
function closeInsertVarForParam(key: string) {
  delete insertVarPopoverForParam[key]
}
function insertVarIntoParam(key: string, nodeId: string, varKey: string) {
  const chip = paramChipRefs.value[key]
  if (chip) {
    chip.insertAtCursor(`{{#${nodeId}.${varKey}#}}`)
  } else {
    const cur = String(paramsValues.value[key] ?? '')
    paramsValues.value[key] = cur + `{{#${nodeId}.${varKey}#}}`
    emitToolParameters()
  }
  nextTick(() => closeInsertVarForParam(key))
}

watch(
  formData,
  (fd) => {
    const id = resolveWorkflowToolId(fd.provider_name || '', fd.tool_name || '')
    selectedToolId.value = id ?? ''

    const cfg = fd.tool_configurations || {}
    const nextSettings: Record<string, string> = {}
    const nextSelectors: Record<string, [string, string]> = {}
    const tool = getWorkflowToolById(selectedToolId.value) ?? buildToolFromParamSchemas(fd)
    tool?.settings?.forEach((s) => {
      const item = cfg[s.key]
      if (item && typeof item === 'object' && Array.isArray(item.value)) {
        nextSelectors[s.key] = [String(item.value[0]), String(item.value[1])]
      } else {
        const val = item && typeof item === 'object' && 'value' in item ? item.value : undefined
        nextSettings[s.key] = val != null ? String(val) : (s.default ?? '')
      }
    })
    settingsValues.value = nextSettings
    settingsSelectors.value = nextSelectors

    const prm = fd.tool_parameters || {}
    const nextParams: Record<string, string | number> = {}
    const nextParamSel: Record<string, [string, string]> = {}
    tool?.parameters?.forEach((p) => {
      const v = prm[p.key]?.value
      if (v && Array.isArray(v)) {
        nextParamSel[p.key] = [String(v[0]), String(v[1])]
      } else {
        if (p.inputType === 'number') {
          const num = Number(v ?? p.default ?? 0)
          nextParams[p.key] = Number.isFinite(num) ? num : 0
        } else {
          nextParams[p.key] = v != null ? String(v) : (p.default ?? '')
        }
      }
    })
    paramsValues.value = nextParams
    paramsSelectors.value = nextParamSel
  },
  { immediate: true, deep: true }
)

function getSettingValueSelector(key: string): [string, string] {
  return settingsSelectors.value[key] ?? ['', '']
}

function getParamValueSelector(key: string): [string, string] {
  return paramsSelectors.value[key] ?? ['', '']
}

/** 与 Dify 一致：tool_configurations 为 { [key]: { type, value } } 扁平结构 */
function toDifyToolConfigurations(): Record<string, DifyToolSettingValue> {
  const out: Record<string, DifyToolSettingValue> = {}
  activeTool.value?.settings?.forEach((s) => {
    if (s.valueType === 'variable') {
      const sel = settingsSelectors.value[s.key]
      if (sel && sel[0] && sel[1]) {
        out[s.key] = { type: 'variable', value: sel }
      }
    } else {
      const v = settingsValues.value[s.key]
      out[s.key] = { type: s.valueType as 'constant' | 'mixed', value: v ?? s.default ?? '' }
    }
  })
  return out
}

function setSettingValue(key: string, type: 'variable', value: [string, string]): void
function setSettingValue(key: string, type: 'constant' | 'mixed', value: string): void
function setSettingValue(key: string, type: string, value: [string, string] | string): void {
  if (type === 'variable' && Array.isArray(value)) {
    settingsSelectors.value = { ...settingsSelectors.value, [key]: value }
  } else if (typeof value === 'string') {
    settingsValues.value = { ...settingsValues.value, [key]: value }
  }
  emitToolConfigurations()
}

function emitToolConfigurations() {
  props.updateField('data.tool_configurations', toDifyToolConfigurations())
}

function toDifyToolParameters(): Record<string, { type: string; value: any }> {
  const out: Record<string, { type: string; value: any }> = {}
  activeTool.value?.parameters?.forEach((p) => {
    if (p.valueType === 'variable') {
      const sel = paramsSelectors.value[p.key]
      if (sel && sel[0] && sel[1]) {
        out[p.key] = { type: 'variable', value: sel }
      }
    } else {
      const v = paramsValues.value[p.key]
      if (p.inputType === 'number') {
        const num = Number(v ?? p.default ?? 0)
        out[p.key] = { type: 'constant', value: Number.isFinite(num) ? num : 0 }
      } else {
        out[p.key] = { type: p.valueType, value: v ?? p.default ?? '' }
      }
    }
  })
  return out
}

function setParamValue(key: string, type: 'variable', value: [string, string]): void
function setParamValue(key: string, type: 'constant', value: string | number): void
function setParamValue(key: string, type: string, value: [string, string] | string | number): void {
  if (type === 'variable' && Array.isArray(value)) {
    paramsSelectors.value = { ...paramsSelectors.value, [key]: value }
  } else if (typeof value === 'string' || typeof value === 'number') {
    paramsValues.value = { ...paramsValues.value, [key]: value }
  }
  emitToolParameters()
}

function emitToolParameters() {
  props.updateField('data.tool_parameters', toDifyToolParameters())
  props.updateField('data.tool_node_version', '2')
}

function onToolSelect(toolId: string) {
  if (!toolId) return
  const t = getWorkflowToolById(toolId)
  if (!t) return
  props.updateField('data.provider_id', t.provider_id)
  props.updateField('data.provider_type', t.provider_type)
  props.updateField('data.provider_name', t.provider_name)
  if (t.provider_icon !== undefined) props.updateField('data.provider_icon', t.provider_icon)
  if (t.provider_icon_dark !== undefined) props.updateField('data.provider_icon_dark', t.provider_icon_dark)
  props.updateField('data.plugin_id', t.plugin_id ?? '')
  props.updateField('data.plugin_unique_identifier', t.plugin_unique_identifier ?? '')
  if (t.is_team_authorization !== undefined) props.updateField('data.is_team_authorization', t.is_team_authorization)
  props.updateField('data.tool_name', t.tool_name)
  props.updateField('data.tool_label', t.tool_label)
  if (t.tool_description !== undefined) props.updateField('data.tool_description', t.tool_description)
  if (t.paramSchemas !== undefined) props.updateField('data.paramSchemas', t.paramSchemas)
  if (t.params !== undefined) props.updateField('data.params', t.params)
  // 初始化默认配置（与 Dify 一致：扁平 { [key]: { type, value } }）
  const cfg: Record<string, DifyToolSettingValue> = {}
  t.settings?.forEach((s) => {
    cfg[s.key] = {
      type: s.valueType as 'constant' | 'variable' | 'mixed',
      value: s.default ?? (s.options?.[0]?.value ?? '')
    }
  })
  props.updateField('data.tool_configurations', cfg)
  const prm: Record<string, { type: string; value: any }> = {}
  t.parameters?.forEach((p) => {
    if (p.inputType === 'number') {
      const num = Number(p.default ?? 0)
      prm[p.key] = { type: 'constant', value: Number.isFinite(num) ? num : 0 }
    } else {
      prm[p.key] = { type: p.valueType, value: p.default ?? '' }
    }
  })
  props.updateField('data.tool_parameters', prm)
  props.updateField('data.tool_node_version', '2')
  // 同步本地 state
  t.settings?.forEach((s) => {
    const def = s.default ?? s.options?.[0]?.value ?? ''
    if (s.valueType === 'variable') {
      settingsSelectors.value = { ...settingsSelectors.value, [s.key]: ['', ''] }
    } else {
      settingsValues.value = { ...settingsValues.value, [s.key]: def }
    }
  })
  t.parameters?.forEach((p) => {
    const def = p.default ?? p.options?.[0]?.value ?? ''
    if (p.valueType === 'variable') {
      paramsSelectors.value = { ...paramsSelectors.value, [p.key]: ['', ''] }
    } else if (p.inputType === 'number') {
      const num = Number(def || 0)
      paramsValues.value = { ...paramsValues.value, [p.key]: Number.isFinite(num) ? num : 0 }
    } else {
      paramsValues.value = { ...paramsValues.value, [p.key]: def }
    }
  })
}

function pickLocalizedText(raw: any, fallback = ''): string {
  if (typeof raw === 'string') return raw
  if (raw && typeof raw === 'object') {
    return String(raw.zh_Hans ?? raw.en_US ?? raw.ja_JP ?? raw.pt_BR ?? fallback)
  }
  return fallback
}

function settingFromParamSchema(raw: Record<string, any>): ToolSettingDef | null {
  const key = String(raw?.name ?? raw?.variable ?? '').trim()
  if (!key) return null
  const label = pickLocalizedText(raw.label, key)
  const description = pickLocalizedText(raw.human_description, raw.llm_description ?? '')
  const type = String(raw.type ?? '').toLowerCase()
  const form = String(raw.form ?? 'llm').toLowerCase()
  const isNumber = type === 'number' || type === 'number-input'
  return {
    key,
    label,
    description,
    valueType: form === 'llm' && !isNumber ? 'mixed' : 'constant',
    inputType: isNumber ? 'number' : 'text',
    default: raw.default != null ? String(raw.default) : '',
    options: Array.isArray(raw.options)
      ? raw.options.map((opt: any) => ({
          value: String(opt.value ?? opt.label ?? opt),
          label: String(opt.label ?? opt.value ?? opt)
        }))
      : [],
    placeholder: typeof raw.placeholder === 'string' ? raw.placeholder : undefined
  }
}

function buildToolFromParamSchemas(fd: Record<string, any>): WorkflowToolDefinition | undefined {
  const schemas = Array.isArray(fd?.paramSchemas) ? fd.paramSchemas : []
  if (!schemas.length) return undefined
  const settings: ToolSettingDef[] = []
  const parameters: ToolSettingDef[] = []
  schemas.forEach((schema) => {
    const item = settingFromParamSchema(schema)
    if (!item) return
    if (String(schema?.form ?? 'llm').toLowerCase() === 'llm') parameters.push(item)
    else settings.push(item)
  })
  return {
    id: `schema:${fd.provider_id ?? ''}:${fd.tool_name ?? ''}`,
    label: String(fd.tool_label ?? fd.tool_name ?? 'MCP 工具'),
    provider_id: String(fd.provider_id ?? ''),
    provider_type: fd.provider_type ?? 'mcp',
    provider_name: String(fd.provider_name ?? ''),
    tool_name: String(fd.tool_name ?? ''),
    tool_label: String(fd.tool_label ?? fd.tool_name ?? ''),
    tool_description: fd.tool_description,
    settings,
    parameters,
    paramSchemas: schemas,
    params: fd.params
  }
}
</script>

<style scoped>
.tool-node-config {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-lg);
}
.section {
  margin-bottom: 0;
}
.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-sm);
}
.section h4 {
  margin: 0 0 var(--config-gap-sm) 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
.form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin-top: var(--config-gap-xs);
  margin-bottom: var(--config-gap-sm);
  line-height: 1.5;
}
.setting-row {
  margin-bottom: var(--config-gap-md);
}
.setting-label {
  display: flex;
  align-items: center;
  gap: var(--config-gap-xs);
  font-size: var(--config-title-size);
  margin-bottom: var(--config-gap-xs);
  color: var(--config-title-color);
}
.help-icon {
  font-size: 14px;
  color: var(--config-tip-color);
  cursor: help;
}
.setting-desc {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin: 0 0 var(--config-gap-sm) 0;
  line-height: 1.5;
}
.tool-node-config :deep(.el-form-item__label) {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}
.textarea-with-insert {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-xs);
  width: 100%;
  min-width: 0;
}
.textarea-with-insert .btn-insert-var {
  align-self: flex-start;
}
.btn-insert-var--icon-only {
  padding: var(--config-gap-xs);
  min-width: auto;
}
.btn-insert-var--icon-only .el-icon {
  margin-right: 0;
}
</style>
