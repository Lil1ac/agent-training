<template>
  <div class="answer-config">
    <p class="form-tip">直接回复为对话类型工作流终点节点，可配置回复内容。支持插入上游节点输出变量，如 <code v-pre>{{#节点ID.text#}}</code>。</p>
    <div class="section">
      <div class="section-header-row">
        <h4>回复</h4>
        <el-popover
          v-model:visible="insertVarPopoverVisible"
          placement="bottom-start"
          :width="300"
          trigger="manual"
          popper-class="prompt-variable-popover"
        >
          <template #reference>
            <el-button
              link
              type="primary"
              size="small"
              class="btn-insert-var"
              title="插入变量"
              :disabled="!canEdit('data.answer')"
              @click="insertVarPopoverVisible = !insertVarPopoverVisible"
            >
              <el-icon><Operation /></el-icon>
              插入变量
            </el-button>
          </template>
          <InsertVariablePopover
            :variable-groups="variableGroups"
            @select="onInsertVariable"
            @close="insertVarPopoverVisible = false"
          />
        </el-popover>
      </div>
      <VariableChipInput
        ref="chipInputRef"
        :model-value="formData.answer ?? ''"
        :variable-groups="variableGroups"
        placeholder="输入回复内容或插入变量，如 ①节点名 / text"
        :disabled="!canEdit('data.answer')"
        :rows="3"
        @update:model-value="(v: string) => updateField('data.answer', v)"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { Operation } from '@element-plus/icons-vue'
import VariableChipInput from '../shared/VariableChipInput.vue'
import InsertVariablePopover from '../shared/InsertVariablePopover.vue'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes?: any[]
  variableGroups?: VariableGroup[]
}>()

const formData = computed(() => props.formData ?? {})
const variableGroups = computed(() => props.variableGroups ?? [])
const insertVarPopoverVisible = ref(false)
const chipInputRef = ref<InstanceType<typeof VariableChipInput> | null>(null)

function onInsertVariable(nodeId: string, varKey: string) {
  const refStr = `{{#${nodeId}.${varKey}#}}`
  if (chipInputRef.value?.insertAtCursor) {
    chipInputRef.value.insertAtCursor(refStr)
  } else {
    const current = (formData.value.answer ?? '') as string
    props.updateField('data.answer', current + refStr)
  }
  insertVarPopoverVisible.value = false
}
</script>

<style scoped>
.answer-config {
  margin-top: var(--config-gap-md);
}
.form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin: 0 0 var(--config-gap-sm) 0;
  line-height: 1.5;
}
.section {
  margin-top: var(--config-gap-md);
}
.section-header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-sm);
}
.section-header-row h4 {
  margin: 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
.section h4 {
  margin: 0 0 var(--config-gap-sm) 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
.btn-insert-var {
  padding: 2px 6px;
}
</style>
