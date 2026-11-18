<template>
  <div class="question-classifier-node-config">
    <p class="form-tip">对输入进行 LLM 分类，每个分类对应一个出口；边的 sourceHandle 为分类 id。</p>

    <div class="section">
      <h4>待分类变量</h4>
      <VariableSelector
        :model-value="queryVariableSelector"
        :source-nodes="sourceNodes"
        @update:model-value="onQueryVariableChange"
      />
    </div>

    <div class="section model-select-section">
      <ModelSelectAndConfig
        :selection="{ provider: formData.model?.provider, model: formData.model?.name }"
        :completion-params="formData.model?.completion_params"
        :disabled="!canEdit('data.model')"
        @select="onModelChange"
        @update:temperature="onTemperatureChange"
        @update:completion-params="onCompletionParamsChange"
      />
      <div v-if="modelPersonalityText" class="model-personality-card">
        <span class="model-personality-label">💡 模型特点</span>
        <p class="model-personality-text">{{ modelPersonalityText }}</p>
      </div>
    </div>

    <div class="section">
      <div class="section-header">
        <h4>分类项</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canEdit('data.classes')"
          @click="addClass"
        >
          <el-icon><Plus /></el-icon> 添加分类
        </el-button>
      </div>
      <p class="form-tip">每个分类对应画布上一个出口，分类 id 即边的 sourceHandle。</p>
      <div v-if="classesList.length === 0" class="empty-tip">暂无分类，点击「添加分类」</div>
      <div v-else class="classes-list">
        <div v-for="(c, idx) in classesList" :key="c.id" class="class-row">
          <el-input
            v-model="c.name"
            placeholder="分类名称"
            size="small"
            :disabled="!canEdit('data.classes')"
            class="class-name-input"
            @change="emitClasses"
          />
          <el-button
            type="danger"
            link
            size="small"
            :disabled="!canEdit('data.classes')"
            title="删除分类"
            @click="removeClass(idx)"
          >
            <el-icon><Delete /></el-icon>
            删除
          </el-button>
        </div>
      </div>
    </div>

    <div class="section">
      <h4>分类说明（可选）</h4>
      <el-input
        v-model="localInstruction"
        type="textarea"
        :rows="3"
        placeholder="补充说明，帮助模型更准确分类"
        :disabled="!canEdit('data.instruction')"
        @change="emitInstruction"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import { Delete, Plus } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import ModelSelectAndConfig from '../shared/ModelSelectAndConfig.vue'
import { getModelPersonality, DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'
import type { WorkflowModel } from '@/api/modelCatalogApi'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

function genId() {
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 9)}`
}

const formData = computed(() => props.formData ?? {})

/** 模型性格卡片文案（与 LLM 节点一致） */
const modelPersonalityText = computed(() => {
  const model = props.formData?.model
  return getModelPersonality(model?.provider, model?.name)
})

const queryVariableSelector = computed<[string, string]>(() => {
  const sel = formData.value.query_variable_selector
  if (!Array.isArray(sel) || sel.length < 2) return ['', '']
  const nodeId = String(sel[0])
  let varKey = String(sel[1])
  // 系统节点 variableKey 应为 query/files 等，兼容旧数据 "sys.query" -> "query"
  if (nodeId === 'sys' && varKey.startsWith('sys.')) varKey = varKey.slice(4)
  return [nodeId, varKey]
})

const localInstruction = ref('')

const classesList = ref<{ id: string; name: string }[]>([])

watch(
  formData,
  (fd) => {
    localInstruction.value = fd.instruction ?? ''
    const classes = fd.classes
    if (!Array.isArray(classes) || classes.length === 0) {
      classesList.value = [{ id: genId(), name: '分类 A' }]
      return
    }
    classesList.value = classes.map((c: any) => ({
      id: c.id || genId(),
      name: c.name ?? ''
    }))
  },
  { immediate: true, deep: true }
)

function onQueryVariableChange(val: [string, string]) {
  const arr = Array.isArray(val) && val.length >= 2 ? [val[0], val[1]] : []
  props.updateField('data.query_variable_selector', arr)
}

function onModelChange(selection: WorkflowModel) {
  const m = { ...formData.value.model, provider: selection.provider, name: selection.model, mode: selection.mode }
  if (!m.completion_params) m.completion_params = { ...DEFAULT_COMPLETION_PARAMS }
  props.updateField('data.model', m)
}

function onTemperatureChange(t: number) {
  const m = { ...(formData.value.model || {}) }
  if (!m.completion_params) m.completion_params = {}
  m.completion_params = { ...m.completion_params, temperature: t }
  props.updateField('data.model', m)
}

function onCompletionParamsChange(params: Record<string, number | boolean | undefined>) {
  const m = { ...(formData.value.model || {}) }
  if (!m.completion_params) m.completion_params = {}
  Object.assign(m.completion_params, params)
  props.updateField('data.model', m)
}

function emitClasses() {
  const payload = classesList.value.map((c) => ({ id: c.id, name: c.name }))
  props.updateField('data.classes', payload)
}

function addClass() {
  if (!props.canEdit('data.classes')) return
  classesList.value.push({ id: genId(), name: `分类 ${classesList.value.length + 1}` })
  emitClasses()
}

function removeClass(idx: number) {
  if (!props.canEdit('data.classes') || idx < 0 || idx >= classesList.value.length) return
  classesList.value.splice(idx, 1)
  emitClasses()
}

function emitInstruction() {
  props.updateField('data.instruction', localInstruction.value)
}
</script>

<style scoped>
.question-classifier-node-config {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-lg);
}
.section {
  margin-bottom: 0;
}
.model-select-section {
  margin-bottom: var(--config-gap-md, 12px);
}
.model-personality-card {
  margin-top: var(--config-gap-sm, 8px);
  padding: var(--config-gap-sm, 8px) var(--config-gap-md, 12px);
  background: color-mix(in srgb, var(--el-color-primary) 8%, transparent);
  border-radius: var(--config-section-radius, 8px);
  border-left: 3px solid var(--el-color-primary);
}
.model-personality-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--config-tip-color);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}
.model-personality-text {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--config-title-color);
  line-height: 1.45;
}
.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-sm);
}
.section-header h4 {
  margin: 0;
  font-size: var(--config-title-size);
}
.form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin-top: var(--config-gap-xs);
  margin-bottom: var(--config-gap-sm);
}
.empty-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  padding: var(--config-gap-sm) 0;
}
.classes-list {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}
.class-row {
  display: flex;
  align-items: center;
  gap: var(--config-gap-sm);
  min-width: 0;
  padding: var(--config-gap-sm) var(--config-gap-md);
  background: var(--config-section-bg);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
}
.class-name-input {
  flex: 1;
  min-width: 0;
}
</style>
