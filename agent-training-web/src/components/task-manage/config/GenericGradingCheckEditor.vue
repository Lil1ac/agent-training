<template>
  <fieldset class="rule" :disabled="disabled">
    <legend>检查项 {{ position }}</legend>
    <el-form label-position="top" size="small" class="rule__grid">
      <el-form-item label="检查项名称">
        <el-input v-model="check.label" aria-label="检查项名称" maxlength="80" :disabled="disabled" />
      </el-form-item>
      <el-form-item label="判定方式">
        <el-select :model-value="check.type" aria-label="判定方式" :disabled="disabled" @change="setType">
          <el-option v-for="item in rules" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>

      <template v-if="check.type !== 'RETRIEVED'">
        <el-form-item label="输出变量">
          <el-select v-model="check.output" aria-label="输出变量" filterable :disabled="disabled" placeholder="选择结束节点的输出">
            <el-option v-if="check.output && !outputs.includes(check.output)" :label="check.output" :value="check.output" disabled />
            <el-option v-for="output in outputs" :key="output" :label="output" :value="output" />
          </el-select>
        </el-form-item>
        <el-form-item label="输出格式">
          <el-select :model-value="check.outputFormat ?? 'TEXT'" aria-label="输出格式" :disabled="disabled" @change="setFormat">
            <el-option label="文本或直接输出值" value="TEXT" />
            <el-option label="JSON" value="JSON" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="check.outputFormat === 'JSON'" label="JSON 字段路径（可选）">
          <el-input v-model="check.path" aria-label="JSON 字段路径" maxlength="220" placeholder="例如 ticket.priority，留空检查整个输出"
            :disabled="disabled" />
        </el-form-item>
      </template>

      <el-form-item v-if="check.type === 'FIELD_TYPE'" label="预期类型">
        <el-select v-model="check.valueType" aria-label="预期类型" :disabled="disabled">
          <el-option v-for="item in valueTypes" :key="item.value" :value="item.value" :label="item.label" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="check.type === 'EQUALS'" label="预期值">
        <GenericGradingValueInput v-model="check.expected" label="预期值" :disabled="disabled" />
      </el-form-item>
      <el-form-item v-if="check.type === 'CONTAINS'" :label="check.outputFormat === 'JSON' ? '应包含的值' : '应包含的文本'">
        <GenericGradingValueInput v-if="check.outputFormat === 'JSON'" v-model="check.expected" label="应包含的值" :disabled="disabled" />
        <el-input v-else :model-value="String(check.expected ?? '')" aria-label="应包含的文本" type="textarea" :rows="2" :disabled="disabled"
          @update:model-value="check.expected = $event" />
      </el-form-item>
      <el-form-item v-if="check.type === 'IN_SET'" class="rule__wide" label="允许值">
        <div class="rule__options">
          <div v-for="(_, index) in check.values" :key="index" class="rule__option">
            <GenericGradingValueInput :model-value="check.values?.[index]" :label="`允许值 ${index + 1}`" :disabled="disabled"
              @update:model-value="updateValue(index, $event)" />
            <el-button text type="danger" :disabled="disabled" @click="removeValue(index)">删除</el-button>
          </div>
          <el-button plain size="small" :disabled="disabled || (check.values?.length ?? 0) >= 16" @click="addValue">添加允许值</el-button>
        </div>
      </el-form-item>

      <el-form-item v-if="usesRetrieval" :label="check.type === 'SEMANTIC' ? '取证节点（可选）' : '取证节点'">
        <el-select v-model="check.retrievalNodeId" :aria-label="check.type === 'SEMANTIC' ? '可选取证节点' : '取证节点'"
          :disabled="disabled" :clearable="check.type === 'SEMANTIC'" filterable
          :no-data-text="'参考工作流中没有知识检索节点'">
          <el-option v-if="check.retrievalNodeId && !retrievalNodes.some(node => node.id === check.retrievalNodeId)"
            :label="check.retrievalNodeId" :value="check.retrievalNodeId" disabled />
          <el-option v-for="node in retrievalNodes" :key="node.id" :label="node.title || node.id" :value="node.id" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="check.type === 'CITATION'" label="预期引用编号">
        <el-input v-model="check.citation" aria-label="预期引用编号" :disabled="disabled" placeholder="留空要求不引用资料" />
      </el-form-item>
      <el-form-item v-if="check.type === 'SEMANTIC'" class="rule__wide" label="语义评审要求">
        <el-input v-model="check.criterion" aria-label="语义评审要求" type="textarea" :rows="3" maxlength="1000" :disabled="disabled" />
      </el-form-item>
      <el-form-item v-if="usesRetrieval" class="rule__wide" label="参考资料片段">
        <el-input v-model="check.referenceText" aria-label="参考资料片段" type="textarea" :rows="2" maxlength="2000" :disabled="disabled" />
      </el-form-item>
    </el-form>
    <el-button type="danger" text size="small" :disabled="disabled" @click="$emit('remove')">删除检查项</el-button>
  </fieldset>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { GenericGradingCheck, GenericGradingCheckType, GradingPrimitive } from '@/api/taskManageApi'
import GenericGradingValueInput from './GenericGradingValueInput.vue'

const check = defineModel<GenericGradingCheck>({ required: true })
defineProps<{
  disabled: boolean
  position: number
  outputs: string[]
  retrievalNodes: { id: string; title: string }[]
}>()
defineEmits<{ remove: [] }>()

const rules: { value: GenericGradingCheckType; label: string }[] = [
  { value: 'FIELD_TYPE', label: '字段存在且类型正确' },
  { value: 'EQUALS', label: '等于指定值' },
  { value: 'IN_SET', label: '属于允许值' },
  { value: 'CONTAINS', label: '包含指定文本' },
  { value: 'RETRIEVED', label: '检查检索结果' },
  { value: 'CITATION', label: '检查引用' },
  { value: 'SEMANTIC', label: '模型语义评审' }
]
const valueTypes = [
  { value: 'STRING', label: '文本' }, { value: 'NUMBER', label: '数字' },
  { value: 'BOOLEAN', label: '布尔值' }, { value: 'ARRAY', label: '数组' },
  { value: 'OBJECT', label: '对象' }, { value: 'STRING_ARRAY', label: '文本数组' }
]
const usesRetrieval = computed(() => ['RETRIEVED', 'CITATION', 'SEMANTIC'].includes(check.value.type))

function setType(type: GenericGradingCheckType) {
  // 切换判定方式后只保留共有字段，避免把旧条件提交到新规则。
  const { id, label, output, outputFormat, path } = check.value
  const source = type === 'RETRIEVED' ? {} : { output, outputFormat, path }
  const next: GenericGradingCheck = { id, label, type, ...source }
  if (type === 'FIELD_TYPE') next.valueType = 'STRING'
  if (type === 'CONTAINS' || type === 'EQUALS') next.expected = ''
  if (type === 'IN_SET') next.values = ['']
  check.value = next
}

function setFormat(format: 'TEXT' | 'JSON') {
  check.value.outputFormat = format
  if (format === 'TEXT') check.value.path = undefined
}

function addValue() {
  check.value.values = [...(check.value.values ?? []), '']
}

function updateValue(index: number, value: GradingPrimitive | undefined) {
  if (check.value.values) check.value.values[index] = value === undefined ? '' : value
}

function removeValue(index: number) {
  check.value.values = check.value.values?.filter((_, valueIndex) => valueIndex !== index)
}
</script>

<style scoped>
.rule {
  min-width: 0;
  margin: 0;
  padding: 10px;
  border: 1px solid var(--card-border);
  border-radius: 8px;
  background: var(--panel-bg);
}

.rule legend {
  padding-inline: 4px;
  font-size: 12px;
}

.rule__grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 230px), 1fr));
  gap: 10px 12px;
}

.rule__grid :deep(.el-form-item) {
  min-width: 0;
  margin: 0;
}

.rule__grid :deep(.el-select) {
  width: 100%;
}

.rule__wide {
  grid-column: 1 / -1;
}

.rule__options {
  display: grid;
  gap: 8px;
  justify-items: start;
  width: 100%;
}

.rule__option {
  display: flex;
  align-items: center;
  width: 100%;
  gap: 8px;
}
</style>
