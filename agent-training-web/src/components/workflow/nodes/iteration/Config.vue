<template>
  <div class="iteration-config">
    <p class="form-tip">迭代节点对数组元素逐项处理。选择「迭代器来源」的节点与变量作为遍历数组，迭代内节点的输出由「输出来源」指定并汇总。</p>

    <div class="section">
      <h4>迭代器来源</h4>
      <p class="section-tip">选择数组变量，结果按原数组的顺序收集。</p>
      <div class="selector-with-type">
        <VariableSelector
          :model-value="iteratorSelector"
          :source-nodes="sourceNodes" :disabled="!canEdit('data.iterator_selector')"
          :accept-types="['array[string]', 'array[number]', 'array[boolean]', 'array[object]']"
          style="width: 100%"
          @update:model-value="onIteratorSelectorChange"
        />
        <span v-if="displayIteratorType" class="type-tag">{{ displayIteratorType }}</span>
      </div>
    </div>

    <div class="section">
      <h4>输出来源</h4>
      <p class="section-tip">选择迭代内部节点的输出变量，作为迭代结果收集（如 LLM 的 text）。</p>
      <div class="selector-with-type">
        <VariableSelector
          :model-value="outputSelector"
          :source-nodes="iterationChildNodes" :disabled="!canEdit('data.output_selector')"
          :accept-types="['string', 'number', 'boolean']"
          style="width: 100%"
          @update:model-value="onOutputSelectorChange"
        />
        <span v-if="displayOutputType" class="type-tag">{{ displayOutputType }}</span>
      </div>
      <p v-if="(iterationChildNodes || []).length === 0" class="empty-hint">请先在迭代容器内添加节点（如 LLM），再选择其输出。</p>
    </div>

    <div class="section">
      <div class="parallel-nums-row">
        <span class="field-label">最多处理项数</span>
        <el-input-number :model-value="formData.limit ?? 32" :min="1" :max="32" size="small" step-strictly
          :disabled="!canEdit('data.limit')" @change="updateField('data.limit', $event ?? 32)" />
      </div>
      <h4>并行执行</h4>
      <el-checkbox
        :model-value="!!formData.is_parallel"
        :disabled="!canEdit('data.is_parallel')"
        @update:model-value="(v: boolean) => updateField('data.is_parallel', v)"
      >
        启用并行
      </el-checkbox>
      <template v-if="formData.is_parallel">
        <div class="parallel-nums-row">
          <span class="field-label">并行数</span>
          <el-input-number
            :model-value="formData.parallel_nums ?? 4"
            :min="1"
            :max="4"
            size="small"
            :disabled="!canEdit('data.parallel_nums')"
            @update:model-value="(v: number) => updateField('data.parallel_nums', v)"
          />
        </div>
      </template>
    </div>

    <p class="form-tip">并行只改变同时处理的数量，结果仍按输入顺序排列。列表超过项数上限时会报错，单项失败则本次迭代失败。</p>
  </div>
</template>

<script setup lang="ts">
import { computed, inject } from 'vue'
import VariableSelector from '../../VariableSelector.vue'

const getOutputVariables = inject<(type: string, nodeData: Record<string, any>, options?: any) => { name: string; type: string }[]>('getOutputVariables')

const props = withDefaults(
  defineProps<{
    formData: Record<string, any>
    updateField: (path: string, value: any) => void
    canEdit: (path: string) => boolean
    sourceNodes?: any[]
    /** 迭代容器内的子节点，用于配置 output_selector */
    iterationChildNodes?: any[]
  }>(),
  { sourceNodes: () => [], iterationChildNodes: () => [] }
)

const iteratorSelector = computed(() => {
  const sel = props.formData?.iterator_selector
  if (Array.isArray(sel) && sel.length >= 2) return [String(sel[0]), String(sel[1])] as [string, string]
  return ['', ''] as [string, string]
})

const outputSelector = computed(() => {
  const sel = props.formData?.output_selector
  if (Array.isArray(sel) && sel.length >= 2) return [String(sel[0]), String(sel[1])] as [string, string]
  return ['', ''] as [string, string]
})

function getVariableType(nodes: any[], nodeId: string, varKey: string): string | null {
  if (!nodeId || !varKey || !nodes?.length || !getOutputVariables) return null
  const node = nodes.find((n: any) => n.id === nodeId)
  if (!node?.data) return null
  const typeNorm = (node.data?.type || node.data?.originalType || '').toLowerCase().replace(/_/g, '-')
  const vars = getOutputVariables(typeNorm, node.data)
  const found = vars.find((v: { name: string }) => v.name === varKey)
  return found?.type ?? null
}

function toValueType(type: string): string {
  return type.toLowerCase() || 'string'
}

/** 迭代器来源变量的类型，自动识别并写入 data.iterator_input_type；无法识别时显示已保存值 */
const resolvedIteratorType = computed(() => {
  const [nodeId, varKey] = iteratorSelector.value
  const raw = getVariableType(props.sourceNodes || [], nodeId, varKey)
  if (!raw) return null
  const normalized = toValueType(raw)
  return normalized.startsWith('array[') ? normalized : `array[${normalized}]`
})
const displayIteratorType = computed(() => resolvedIteratorType.value || (iteratorSelector.value[0] && props.formData?.iterator_input_type) || null)

/** 输出来源变量的类型，自动识别为 array[元素类型] 并写入 data.output_type；无法识别时显示已保存值 */
const resolvedOutputType = computed(() => {
  const [nodeId, varKey] = outputSelector.value
  const raw = getVariableType(props.iterationChildNodes || [], nodeId, varKey)
  if (!raw) return null
  const elem = toValueType(raw)
  return elem.startsWith('array[') ? elem : `array[${elem}]`
})
const displayOutputType = computed(() => resolvedOutputType.value || (outputSelector.value[0] && props.formData?.output_type) || null)

function onIteratorSelectorChange(value: [string, string]) {
  const arr = value && value.length >= 2 ? [String(value[0]), String(value[1])] : ['', '']
  props.updateField('data.iterator_selector', arr)
  const [nodeId, varKey] = arr
  const raw = getVariableType(props.sourceNodes || [], nodeId, varKey)
  if (raw) {
    const normalized = toValueType(raw)
    const iteratorInputType = normalized.startsWith('array[') ? normalized : `array[${normalized}]`
    props.updateField('data.iterator_input_type', iteratorInputType)
  }
}

function onOutputSelectorChange(value: [string, string]) {
  const arr = value && value.length >= 2 ? [String(value[0]), String(value[1])] : ['', '']
  props.updateField('data.output_selector', arr)
  const [nodeId, varKey] = arr
  const raw = getVariableType(props.iterationChildNodes || [], nodeId, varKey)
  if (raw) {
    const elem = toValueType(raw)
    const outputType = elem.startsWith('array[') ? elem : `array[${elem}]`
    props.updateField('data.output_type', outputType)
  }
}
</script>

<style scoped>
.iteration-config {
  margin-top: 8px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0 0 12px 0;
}
.section {
  margin-bottom: 16px;
}
.section h4 {
  margin: 0 0 6px 0;
  font-size: 13px;
  font-weight: 600;
}
.section-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0 0 8px 0;
}
.empty-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 6px;
}
.parallel-nums-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}
.field-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 6px 0 0 0;
}
.selector-with-type {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.selector-with-type .type-tag {
  flex-shrink: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  padding: 2px 8px;
  border-radius: 4px;
}
</style>
