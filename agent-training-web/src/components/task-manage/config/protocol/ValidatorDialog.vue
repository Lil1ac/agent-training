<template>
  <el-dialog :model-value="visible" :title="validatorDialogTitle" width="min(700px, 94vw)" destroy-on-close class="validator-dialog" @update:model-value="$emit('update:visible', $event)">
    <el-form label-position="top" class="dialog-form">
      <div class="vd-row">
        <el-form-item label="校验类型" class="vd-flex-1">
          <el-select
            :model-value="editingValidator.type"
            placeholder="选择校验类型"
            style="width: 100%"
            size="small"
            clearable
            @update:model-value="$emit('validatorTypeChange', $event)"
          >
            <el-option label="NODE_EXISTS — 节点存在" value="NODE_EXISTS" />
            <el-option label="EDGE_EXISTS — 连线存在" value="EDGE_EXISTS" />
            <el-option label="FIELD_EQUALS — 字段匹配" value="FIELD_EQUALS" />
          </el-select>
        </el-form-item>
        <el-form-item label="提示信息" class="vd-flex-1">
          <el-input
            :model-value="editingValidator.message"
            placeholder="校验不通过时提示给学生的文案"
            size="small"
            @update:model-value="$emit('update:editingValidator', { ...editingValidator, message: $event })"
          />
        </el-form-item>
      </div>

      <template v-if="editingValidator.type === 'NODE_EXISTS'">
        <div class="vd-row">
          <el-form-item label="节点 ID" class="vd-flex-1">
            <el-select
              :model-value="editingValidator.nodeId"
              filterable
              placeholder="选择节点 ID"
              style="width: 100%"
              size="small"
              clearable
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, nodeId: $event })"
            >
              <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="节点类型（可选）" class="vd-flex-1">
            <el-select
              :model-value="editingValidator.nodeType"
              filterable
              clearable
              placeholder="可选，校验类型一致"
              style="width: 100%"
              size="small"
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, nodeType: $event })"
            >
              <el-option v-for="opt in nodeTypeOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
            </el-select>
          </el-form-item>
        </div>
      </template>

      <template v-else-if="editingValidator.type === 'EDGE_EXISTS'">
        <div class="vd-row">
          <el-form-item label="源节点 ID" class="vd-flex-1">
            <el-select
              :model-value="editingValidator.sourceNodeId"
              filterable
              placeholder="源节点 ID"
              style="width: 100%"
              size="small"
              clearable
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, sourceNodeId: $event, sourceHandle: undefined })"
            >
              <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="exits.length" label="条件出口" class="vd-flex-1">
            <el-select :model-value="editingValidator.sourceHandle" size="small" placeholder="选择出口"
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, sourceHandle: $event })">
              <el-option v-for="exit in exits" :key="exit.id" :value="exit.id" :label="exit.label" />
            </el-select>
          </el-form-item>
          <el-form-item label="目标节点 ID" class="vd-flex-1">
            <el-select
              :model-value="editingValidator.targetNodeId"
              filterable
              placeholder="目标节点 ID"
              style="width: 100%"
              size="small"
              clearable
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, targetNodeId: $event })"
            >
              <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
            </el-select>
          </el-form-item>
        </div>
      </template>

      <template v-else-if="editingValidator.type === 'FIELD_EQUALS'">
        <el-form-item label="节点 ID">
          <el-select
            :model-value="editingValidator.nodeId"
            filterable
            placeholder="选择节点 ID"
            style="width: 100%"
            size="small"
            clearable
            @update:model-value="$emit('update:editingValidator', { ...editingValidator, nodeId: $event })"
          >
            <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="字段路径">
          <el-select
            :model-value="editingValidator.fieldPath"
            filterable
            allow-create
            default-first-option
            placeholder="先选节点后可从下拉选择字段"
            style="width: 100%"
            size="small"
            clearable
            @update:model-value="$emit('update:editingValidator', { ...editingValidator, fieldPath: $event })"
          >
            <el-option v-for="fp in editingValidatorFieldPathOptions" :key="fp" :label="fp" :value="fp" />
          </el-select>
        </el-form-item>
        <el-form-item label="期望值">
          <div class="equals-shell">
            <el-radio-group :model-value="editingEqualsMode" size="small" class="equals-mode-row" @update:model-value="$emit('update:editingEqualsMode', $event)">
              <el-radio-button value="none">不校验</el-radio-button>
              <el-radio-button value="number">数字</el-radio-button>
              <el-radio-button value="string">文本</el-radio-button>
              <el-radio-button value="boolean">布尔</el-radio-button>
              <el-radio-button value="json">JSON</el-radio-button>
            </el-radio-group>
            <template v-if="editingEqualsMode === 'number'">
              <el-input-number
                :model-value="editingEqualsNumber"
                :min="-1e6"
                :max="1e6"
                :step="0.1"
                size="small"
                style="width: 100%"
                @update:model-value="$emit('update:editingEqualsNumber', $event)"
              />
            </template>
            <template v-else-if="editingEqualsMode === 'string'">
              <el-input
                :model-value="editingEqualsString"
                type="textarea"
                :rows="3"
                placeholder="期望的文本内容"
                size="small"
                @update:model-value="$emit('update:editingEqualsString', $event)"
              />
            </template>
            <template v-else-if="editingEqualsMode === 'boolean'">
              <el-switch
                :model-value="editingEqualsBoolean"
                active-text="true"
                inactive-text="false"
                size="small"
                @update:model-value="$emit('update:editingEqualsBoolean', $event)"
              />
            </template>
            <template v-else-if="editingEqualsMode === 'json'">
              <el-button size="small" class="equals-format-btn" @click="$emit('formatEqualsJson')">格式化 JSON</el-button>
              <el-input
                :model-value="editingEqualsText"
                type="textarea"
                :rows="5"
                placeholder="复杂类型可填 JSON"
                size="small"
                @update:model-value="$emit('update:editingEqualsText', $event)"
              />
            </template>
          </div>
        </el-form-item>
      </template>
    </el-form>
    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button type="primary" @click="$emit('save')">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { workflowExits } from '@/utils/workflowGraphSpec'

const props = defineProps<{
  visible: boolean
  validatorDialogTitle: string
  editingValidator: Record<string, any>
  editingEqualsMode: string
  editingEqualsNumber: number
  editingEqualsString: string
  editingEqualsBoolean: boolean
  editingEqualsText: string
  nodeTypeOptions: Array<{ value: string; label: string }>
  templateNodes: Array<{ id: string; type: string; title: string; data: any }>
  nodesForSelect: Array<{ id: string; type: string; title: string; data: any }>
  editingValidatorFieldPathOptions: string[]
}>()

const exits = computed(() => {
  const source = props.nodesForSelect.find(n => n.id === props.editingValidator.sourceNodeId)
  return workflowExits(source)
})

defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'update:editingValidator', v: any): void
  (e: 'update:editingEqualsMode', v: string): void
  (e: 'update:editingEqualsNumber', v: number): void
  (e: 'update:editingEqualsString', v: string): void
  (e: 'update:editingEqualsBoolean', v: boolean): void
  (e: 'update:editingEqualsText', v: string): void
  (e: 'validatorTypeChange', type: string): void
  (e: 'formatEqualsJson'): void
  (e: 'save'): void
}>()
</script>

<style scoped>
.validator-dialog :deep(.el-dialog__header) {
  padding: 18px 20px 14px;
  border-bottom: 1px solid var(--card-border);
}

.validator-dialog :deep(.el-dialog__body) {
  padding: 16px 20px;
}

.validator-dialog :deep(.el-dialog__footer) {
  padding: 14px 20px;
  border-top: 1px solid var(--card-border);
}

.dialog-form :deep(.el-form-item) {
  margin-bottom: 14px;
}

.dialog-form :deep(.el-form-item__label) {
  font-size: 12px;
  font-weight: 500;
  color: var(--text-color-secondary);
  margin-bottom: 4px;
}

.vd-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}

.vd-flex-1 {
  flex: 1;
}

.equals-shell {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.equals-mode-row {
  margin-bottom: 0;
}

.equals-mode-row :deep(.el-radio-button__inner) {
  padding: 4px 12px;
  font-size: 12px;
}

.equals-format-btn {
  align-self: flex-start;
}
</style>
