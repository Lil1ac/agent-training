<!--
  校验规则编辑弹窗：选择校验类型（NODE_EXISTS/EDGE_EXISTS/FIELD_EQUALS）、
  填写节点 ID/边/字段路径/期望值，保存或取消。
-->
<template>
  <el-dialog :model-value="visible" :title="validatorDialogTitle" width="780px" @update:model-value="$emit('update:visible', $event)">
    <el-form label-position="top" class="form-tight">
      <div class="form-grid-2">
        <el-form-item label="校验类型">
          <el-select
            :model-value="editingValidator.type"
            placeholder="选择校验类型"
            style="width: 100%"
            clearable
            @update:model-value="$emit('validatorTypeChange', $event)"
          >
            <el-option label="NODE_EXISTS（节点存在）" value="NODE_EXISTS" />
            <el-option label="EDGE_EXISTS（连线存在）" value="EDGE_EXISTS" />
            <el-option label="FIELD_EQUALS（字段匹配）" value="FIELD_EQUALS" />
          </el-select>
        </el-form-item>
        <el-form-item label="提示信息（message）">
          <el-input
            :model-value="editingValidator.message"
            placeholder="校验不通过时提示给学生的文案"
            @update:model-value="$emit('update:editingValidator', { ...editingValidator, message: $event })"
          />
        </el-form-item>
      </div>

      <template v-if="editingValidator.type === 'NODE_EXISTS'">
        <div class="form-grid-2">
          <el-form-item label="节点 ID（nodeId）">
            <el-select
              :model-value="editingValidator.nodeId"
              filterable
              placeholder="选择节点 ID"
              style="width: 100%"
              clearable
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, nodeId: $event })"
            >
              <el-option v-for="n in templateNodes" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="节点类型（nodeType，可选）">
            <el-select
              :model-value="editingValidator.nodeType"
              filterable
              clearable
              placeholder="可选，校验类型一致"
              style="width: 100%"
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, nodeType: $event })"
            >
              <el-option v-for="opt in nodeTypeOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
            </el-select>
          </el-form-item>
        </div>
      </template>

      <template v-else-if="editingValidator.type === 'EDGE_EXISTS'">
        <div class="form-grid-2">
          <el-form-item label="Source 节点 ID（sourceNodeId）">
            <el-select
              :model-value="editingValidator.sourceNodeId"
              filterable
              placeholder="源节点 ID"
              style="width: 100%"
              clearable
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, sourceNodeId: $event })"
            >
              <el-option v-for="n in templateNodes" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="Target 节点 ID（targetNodeId）">
            <el-select
              :model-value="editingValidator.targetNodeId"
              filterable
              placeholder="目标节点 ID"
              style="width: 100%"
              clearable
              @update:model-value="$emit('update:editingValidator', { ...editingValidator, targetNodeId: $event })"
            >
              <el-option v-for="n in templateNodes" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
            </el-select>
          </el-form-item>
        </div>
      </template>

      <template v-else-if="editingValidator.type === 'FIELD_EQUALS'">
        <el-form-item label="节点 ID（nodeId）">
          <el-select
            :model-value="editingValidator.nodeId"
            filterable
            placeholder="选择节点 ID"
            style="width: 100%"
            clearable
            @update:model-value="$emit('update:editingValidator', { ...editingValidator, nodeId: $event })"
          >
            <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.title || n.id} (${n.type})`" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="字段路径（fieldPath）">
          <el-select
            :model-value="editingValidator.fieldPath"
            filterable
            allow-create
            default-first-option
            placeholder="先选节点后可从下拉选择字段"
            style="width: 100%"
            clearable
            @update:model-value="$emit('update:editingValidator', { ...editingValidator, fieldPath: $event })"
          >
            <el-option v-for="fp in editingValidatorFieldPathOptions" :key="fp" :label="fp" :value="fp" />
          </el-select>
        </el-form-item>
        <el-form-item label="期望值（可选）">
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
              @update:model-value="$emit('update:editingEqualsString', $event)"
            />
          </template>
          <template v-else-if="editingEqualsMode === 'boolean'">
            <el-switch
              :model-value="editingEqualsBoolean"
              active-text="true"
              inactive-text="false"
              @update:model-value="$emit('update:editingEqualsBoolean', $event)"
            />
          </template>
          <template v-else-if="editingEqualsMode === 'json'">
            <div class="equals-toolbar">
              <el-button size="small" @click="$emit('formatEqualsJson')">格式化</el-button>
            </div>
            <el-input
              :model-value="editingEqualsText"
              type="textarea"
              :rows="6"
              placeholder="复杂类型可填 JSON"
              @update:model-value="$emit('update:editingEqualsText', $event)"
            />
          </template>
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
defineProps<{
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
.form-tight :deep(.el-form-item) {
  margin-bottom: 10px;
}
.form-grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.equals-mode-row {
  margin-bottom: 8px;
}
.equals-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
</style>
