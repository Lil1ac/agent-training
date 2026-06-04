<template>
  <el-dialog
    v-model="visible"
    title="模型参数"
    width="min(540px, 92vw)"
    destroy-on-close
    append-to-body
    :z-index="10000"
    class="model-params-dialog"
    @close="onClose"
  >
    <el-form :model="form" label-width="96px" label-position="left" class="params-form">
      <el-form-item label="温度" class="params-form-item params-form-item--slider">
        <div class="slider-block">
          <el-slider v-model="form.temperature" :min="0" :max="1" :step="0.1" :show-tooltip="true" />
          <span class="slider-num">{{ form.temperature }}</span>
        </div>
      </el-form-item>
      <el-form-item label="最大长度" class="params-form-item">
        <el-input-number
          v-model="form.max_tokens"
          :min="1"
          :max="128000"
          :step="256"
          controls-position="right"
          class="params-input"
        />
      </el-form-item>
      <el-form-item label="Top P" class="params-form-item params-form-item--slider">
        <div class="slider-block">
          <el-slider v-model="form.top_p" :min="0" :max="1" :step="0.05" :show-tooltip="true" />
          <span class="slider-num">{{ form.top_p }}</span>
        </div>
      </el-form-item>
      <el-form-item label="Top K" class="params-form-item">
        <el-input-number
          v-model="form.top_k"
          :min="1"
          :max="100"
          controls-position="right"
          class="params-input"
        />
      </el-form-item>
      <el-form-item label="种子" class="params-form-item">
        <el-input-number
          v-model="form.seed"
          :min="0"
          controls-position="right"
          class="params-input"
          placeholder="留空为随机"
        />
      </el-form-item>
      <el-form-item label="重复惩罚" class="params-form-item">
        <el-input-number
          v-model="form.repetition_penalty"
          :min="1"
          :max="2"
          :step="0.1"
          :precision="1"
          controls-position="right"
          class="params-input"
          placeholder="默认不启用"
        />
      </el-form-item>
      <el-form-item label="思维链" class="params-form-item params-form-item--switch">
        <el-switch v-model="form.enable_thinking" />
      </el-form-item>
      <el-form-item v-if="form.enable_thinking" label="思维预算" class="params-form-item">
        <el-input-number
          v-model="form.thinking_budget"
          :min="0"
          :max="8192"
          :step="128"
          controls-position="right"
          class="params-input"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <span class="params-footer">
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" @click="onConfirm">确定</el-button>
      </span>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import type { CompletionParamsDSL } from '@/config/defaultModel'
import { DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    completionParams?: CompletionParamsDSL | null
  }>(),
  { completionParams: () => ({}) }
)

const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
  (e: 'confirm', params: CompletionParamsDSL): void
}>()

const visible = ref(props.modelValue)

watch(
  () => props.modelValue,
  (v) => {
    visible.value = v
    if (v) syncFormFromProps()
  },
  { immediate: true }
)
watch(visible, (v) => emit('update:modelValue', v))

const form = ref<CompletionParamsDSL>({ ...DEFAULT_COMPLETION_PARAMS })

function syncFormFromProps() {
  const src = props.completionParams || {}
  form.value = {
    temperature: src.temperature ?? DEFAULT_COMPLETION_PARAMS.temperature ?? 0.7,
    max_tokens: src.max_tokens ?? DEFAULT_COMPLETION_PARAMS.max_tokens ?? 4096,
    top_p: src.top_p ?? DEFAULT_COMPLETION_PARAMS.top_p ?? 0.7,
    top_k: src.top_k ?? DEFAULT_COMPLETION_PARAMS.top_k ?? 50,
    seed: src.seed,
    repetition_penalty: src.repetition_penalty,
    enable_thinking: src.enable_thinking ?? false,
    thinking_budget: src.thinking_budget ?? 4096
  }
}

function onConfirm() {
  const normalizedTopK = Math.max(1, Number(form.value.top_k ?? 50))
  const result: CompletionParamsDSL = {
    temperature: form.value.temperature,
    max_tokens: form.value.max_tokens,
    top_p: form.value.top_p,
    top_k: normalizedTopK
  }
  if (form.value.seed != null && form.value.seed > 0) result.seed = form.value.seed
  if (form.value.repetition_penalty != null && form.value.repetition_penalty !== 1)
    result.repetition_penalty = form.value.repetition_penalty
  if (form.value.enable_thinking) {
    result.enable_thinking = true
    if (form.value.thinking_budget) result.thinking_budget = form.value.thinking_budget
  }
  emit('confirm', result)
  visible.value = false
}

function onClose() {
  emit('update:modelValue', false)
}
</script>

<style scoped>
.model-params-dialog :deep(.el-dialog__header) {
  padding: 14px 18px 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  margin-right: 0;
}
.model-params-dialog :deep(.el-dialog__title) {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.model-params-dialog :deep(.el-dialog__body) {
  padding: 16px 18px 12px;
}
.model-params-dialog :deep(.el-dialog__footer) {
  padding: 12px 18px 16px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.params-form {
  max-height: 60vh;
  overflow-y: auto;
  width: 100%;
}
.params-form-item {
  margin-bottom: 16px;
}
.params-form-item:last-child {
  margin-bottom: 0;
}
.params-form-item--slider .el-form-item__content {
  display: block;
  width: 100%;
}
.slider-block {
  display: flex;
  align-items: center;
  gap: 14px;
  width: 100%;
  min-width: 0;
}
.slider-block :deep(.el-slider) {
  flex: 1;
  min-width: 0;
}
.slider-block :deep(.el-slider__runway) {
  height: 5px;
}
.slider-block :deep(.el-slider__bar) {
  height: 5px;
}
.slider-num {
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  color: var(--el-text-color-regular);
  min-width: 40px;
  text-align: right;
}
.params-input {
  width: 100%;
  max-width: 200px;
}
.params-form-item--switch .el-form-item__content {
  line-height: 1;
}
.params-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

@media (max-width: 560px) {
  .model-params-dialog :deep(.el-dialog__body) {
    padding-left: var(--config-gap-md);
    padding-right: var(--config-gap-md);
  }

  .params-form :deep(.el-form-item) {
    display: block;
  }

  .params-form :deep(.el-form-item__label) {
    width: auto !important;
    padding-bottom: var(--config-gap-xs);
  }

  .params-input {
    max-width: none;
  }
}
</style>
