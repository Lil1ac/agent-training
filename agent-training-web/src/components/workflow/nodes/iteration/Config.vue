<template>
  <div class="iteration-config">
    <p class="form-tip">迭代节点对数组元素逐项处理。选择「迭代器来源」的节点与变量作为遍历数组，迭代内节点的输出由「输出来源」指定并汇总。</p>

    <div class="section">
      <h4>迭代器来源</h4>
      <p class="section-tip">从上游节点选择输出变量，该变量应为数组（如参数提取器的 array[string]），迭代会对数组每一项执行一次内部子流。</p>
      <div class="selector-with-type">
        <VariableSelector
          :model-value="iteratorSelector"
          :source-nodes="sourceNodes"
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
          :source-nodes="iterationChildNodes"
          style="width: 100%"
          @update:model-value="onOutputSelectorChange"
        />
        <span v-if="displayOutputType" class="type-tag">{{ displayOutputType }}</span>
      </div>
      <p v-if="(iterationChildNodes || []).length === 0" class="empty-hint">请先在迭代容器内添加节点（如 LLM），再选择其输出。</p>
    </div>

    <div class="section">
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
            :model-value="formData.parallel_nums ?? 10"
            :min="1"
            :max="64"
            size="small"
            :disabled="!canEdit('data.parallel_nums')"
            @update:model-value="(v: number) => updateField('data.parallel_nums', v)"
          />
        </div>
      </template>
    </div>

    <div class="section">
      <h4>错误处理</h4>
      <el-select
        :model-value="formData.error_handle_mode ?? 'terminated'"
        size="small"
        style="width: 100%"
        :disabled="!canEdit('data.error_handle_mode')"
        @update:model-value="(v: string) => updateField('data.error_handle_mode', v)"
      >
        <el-option label="终止" value="terminated" />
        <el-option label="继续下一项" value="continue" />
      </el-select>
      <p class="form-tip">迭代内某次执行失败时的行为（与 Dify 一致）</p>
    </div>

    <div class="section">
      <h4>输出</h4>
      <el-checkbox
        :model-value="!!formData.flatten_output"
        :disabled="!canEdit('data.flatten_output')"
        @update:model-value="(v: boolean) => updateField('data.flatten_output', v)"
      >
        扁平化输出（flatten_output）
      </el-checkbox>
    </div>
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

/** 规范化为 Dify 小写类型：String -> string，Array[string] -> array[string] */
function toDifyType(t: string): string {
  const s = (t || '').trim()
  if (!s) return 'string'
  const lower = s.toLowerCase()
  if (lower.startsWith('array[')) return lower
  const elem = lower.replace(/^array/i, '').replace(/[\[\]]/g, '') || 'string'
  if (['string', 'number', 'object', 'boolean'].includes(elem)) return elem
  if (lower === 'string' || lower === 'number' || lower === 'object' || lower === 'boolean') return lower
  return 'string'
}

/** 迭代器来源变量的类型，自动识别并写入 data.iterator_input_type；无法识别时显示已保存值 */
const resolvedIteratorType = computed(() => {
  const [nodeId, varKey] = iteratorSelector.value
  const raw = getVariableType(props.sourceNodes || [], nodeId, varKey)
  if (!raw) return null
  const normalized = toDifyType(raw)
  return normalized.startsWith('array[') ? normalized : `array[${normalized}]`
})
const displayIteratorType = computed(() => resolvedIteratorType.value || (iteratorSelector.value[0] && props.formData?.iterator_input_type) || null)

/** 输出来源变量的类型，自动识别为 array[元素类型] 并写入 data.output_type；无法识别时显示已保存值 */
const resolvedOutputType = computed(() => {
  const [nodeId, varKey] = outputSelector.value
  const raw = getVariableType(props.iterationChildNodes || [], nodeId, varKey)
  if (!raw) return null
  const elem = toDifyType(raw)
  return elem.startsWith('array[') ? elem : `array[${elem}]`
})
const displayOutputType = computed(() => resolvedOutputType.value || (outputSelector.value[0] && props.formData?.output_type) || null)

function onIteratorSelectorChange(value: [string, string]) {
  const arr = value && value.length >= 2 ? [String(value[0]), String(value[1])] : ['', '']
  props.updateField('data.iterator_selector', arr)
  const [nodeId, varKey] = arr
  const raw = getVariableType(props.sourceNodes || [], nodeId, varKey)
  if (raw) {
    const normalized = toDifyType(raw)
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
    const elem = toDifyType(raw)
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
