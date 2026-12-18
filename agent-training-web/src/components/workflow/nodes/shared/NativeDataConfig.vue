<template>
  <div class="native-data">
    <template v-if="formData.type === 'list-operator'">
      <el-form-item label="输入列表">
        <el-select :model-value="pair(formData.selector)" filterable placeholder="选择上游列表"
          no-data-text="请先连接输出列表的节点" :disabled="!canEdit('data.selector')" @change="selectList">
          <el-option v-for="item in lists" :key="item.value" :value="item.value" :label="item.label" />
        </el-select>
      </el-form-item>
      <el-form-item label="移除重复项">
        <el-switch :model-value="formData.unique ?? false" :disabled="!canEdit('data.unique')"
          @change="updateField('data.unique', $event)" />
      </el-form-item>
      <el-form-item label="排序">
        <el-select :model-value="formData.order ?? 'keep'" :disabled="!canEdit('data.order')"
          @change="updateField('data.order', $event)">
          <el-option label="保留输入顺序" value="keep" />
          <el-option label="升序" value="asc" />
          <el-option label="降序" value="desc" />
        </el-select>
      </el-form-item>
      <div class="range">
        <el-form-item label="跳过条数">
          <el-input-number :min="0" :max="256" step-strictly controls-position="right"
            :model-value="formData.offset ?? 0" :disabled="!canEdit('data.offset')" @change="updateField('data.offset', $event ?? 0)" />
        </el-form-item>
        <el-form-item label="最多保留">
          <el-input-number :min="1" :max="256" step-strictly controls-position="right"
            :model-value="formData.limit ?? 32" :disabled="!canEdit('data.limit')" @change="updateField('data.limit', $event ?? 32)" />
        </el-form-item>
      </div>
      <p>先去重，再排序和截取。输出列表 result 和截取后的条数 length。</p>
    </template>
    <template v-else-if="formData.type === 'code'">
      <el-form-item label="语言">
        <el-select :model-value="formData.language" :disabled="!canEdit('data.language')" @change="switchLanguage">
          <el-option label="数值表达式" value="training.expr/1" />
          <el-option label="Python 3" value="python3" :disabled="!!practice || !languages?.includes('python3')" />
          <el-option label="JavaScript" value="javascript" :disabled="!!practice || !languages?.includes('javascript')" />
        </el-select>
        <p v-if="practice">自动评测只支持数值表达式。请将上游数字绑定到变量后计算。</p>
        <p v-else-if="languages && !languages.length">当前环境未开放脚本执行，可使用数值表达式。</p>
        <p v-else-if="script && languages && !languages.includes(formData.language)">当前环境不支持此语言。</p>
      </el-form-item>
      <div class="row">
        <strong>{{ script ? '输入变量' : '数值变量' }}</strong>
        <el-button type="primary" link :disabled="!canEdit('data.variables') || variables.length >= 16"
          @click="addVariable">添加变量</el-button>
      </div>
      <div v-for="(row, i) in variables" :key="i" class="row binding">
        <el-input :model-value="row.variable" maxlength="64" placeholder="名称" :disabled="!canEdit('data.variables')"
          @update:model-value="changeVariable(i, 'variable', $event)" />
        <el-select :model-value="pair(row.value_selector)" filterable :disabled="!canEdit('data.variables')"
          :no-data-text="script ? '请先连接上游节点' : '请先连接输出数字的节点'" :placeholder="script ? '上游变量' : '上游数字'"
          @change="changeVariable(i, 'value_selector', $event.split('.'))">
          <el-option v-for="item in inputOptions" :key="item.value" :value="item.value" :label="item.label" />
        </el-select>
        <el-button type="danger" link :disabled="!canEdit('data.variables')" @click="removeVariable(i)">删除</el-button>
      </div>
      <template v-if="script">
        <el-form-item label="代码">
          <div class="source" @keydown.stop>
            <Codemirror :key="formData.language" :model-value="formData.code ?? ''"
              :extensions="extensions" :tab-size="formData.language === 'python3' ? 4 : 2"
              :disabled="!canEdit('data.code')" :placeholder="example" :indent-with-tab="true"
              @update:model-value="updateField('data.code', $event)" />
          </div>
          <p v-if="tooLarge || (formData.code?.length ?? 0) > maxChars" class="source-limit" role="alert">
            代码最多 {{ maxChars }} 个字符，请缩短后重试。
          </p>
          <p>入口 main(inputs) 返回对象。仅可使用容器内置库，执行期间无法联网。</p>
        </el-form-item>
        <div class="row">
          <strong>输出字段</strong>
          <el-button type="primary" link :disabled="!canEdit('data.outputs') || outputs.length >= 16"
            @click="addOutput">添加字段</el-button>
        </div>
        <div v-for="(row, i) in outputs" :key="i" class="row binding">
          <el-input :model-value="row.name" maxlength="64" placeholder="名称" :disabled="!canEdit('data.outputs')"
            @update:model-value="changeOutput(i, 'name', $event)" />
          <el-select :model-value="row.type" :disabled="!canEdit('data.outputs')" placeholder="类型"
            @change="changeOutput(i, 'type', $event)">
            <el-option v-for="kind in kinds" :key="kind" :value="kind" :label="kind" />
          </el-select>
          <el-button type="danger" link :disabled="!canEdit('data.outputs') || outputs.length === 1"
            @click="removeOutput(i)">删除</el-button>
        </div>
        <p>返回对象的字段和类型必须与这里完全一致。</p>
      </template>
      <el-form-item v-else label="表达式">
        <el-input type="textarea" :rows="3" maxlength="512" show-word-limit :model-value="formData.code"
          :disabled="!canEdit('data.code')" placeholder="例如 (price + fee) * 2"
          @update:model-value="updateField('data.code', $event)" />
        <p>使用变量名、数字、括号和 + − * / % 计算，输出 result。</p>
      </el-form-item>
    </template>
    <el-form-item v-else label="回答内容">
      <el-input type="textarea" :rows="5" maxlength="8000" :model-value="formData.answer"
        :disabled="!canEdit('data.answer')" placeholder="输入文本，或从下方选择变量"
        @update:model-value="updateField('data.answer', $event)" />
      <el-select :model-value="undefined" placeholder="插入变量" :disabled="!canEdit('data.answer')" filterable
        no-data-text="请先连接上游节点" @change="insert">
        <el-option v-for="item in options" :key="item.value" :value="item.value" :label="item.label" />
      </el-select>
      <p>运行到此结束，返回一条文本 answer。需要多个字段时请改用结束节点。</p>
    </el-form-item>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { usePracticeContext } from '../../composables/usePracticeContext'
import { Codemirror } from 'vue-codemirror'
import { EditorView } from 'codemirror'
import { EditorState } from '@codemirror/state'
import { javascript } from '@codemirror/lang-javascript'
import { python } from '@codemirror/lang-python'
import { oneDark } from '@codemirror/theme-one-dark'
import labApi from '@/api/labApi'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'

defineOptions({ inheritAttrs: false })
const practice = usePracticeContext()
const props = defineProps<{
  formData: Record<string, any>
  variableGroups: VariableGroup[]
  canEdit: (path: string) => boolean
  updateField: (path: string, value: any) => void
}>()
const options = computed(() => props.variableGroups.flatMap(group => group.options.map(opt => ({
  label: group.label + ' · ' + opt.label, value: group.id + '.' + opt.value, type: opt.type.toLowerCase()
}))))
const lists = computed(() => options.value.filter(o => ['array[string]', 'array[number]', 'array[boolean]'].includes(o.type)))
const script = computed(() => props.formData.language !== 'training.expr/1')
const kinds = ['string', 'number', 'boolean', 'array[string]', 'array[number]', 'array[boolean]']
const languages = ref<string[]>()
const maxChars = 16384
const tooLarge = ref(false)
watch(() => props.formData.language, () => { tooLarge.value = false })
// 仅限制会增加长度的输入，不截断已有草稿。允许学生删短从外部导入的过长代码。
const limit = EditorState.changeFilter.of(tr => {
  if (!tr.docChanged) return true
  tooLarge.value = tr.newDoc.length > maxChars && tr.newDoc.length >= tr.startState.doc.length
  return !tooLarge.value
})
const extensions = computed(() => [
  props.formData.language === 'javascript' ? javascript() : python(), oneDark, EditorView.lineWrapping, limit
])
onMounted(async () => {
  if (props.formData.type !== 'code') return
  try { languages.value = (await labApi.getWorkflowCapabilities()).scriptLanguages ?? [] }
  catch { languages.value = [] }
})
const inputOptions = computed(() => options.value.filter(o => script.value ? kinds.includes(o.type) : o.type === 'number'))
const outputs = computed<Record<string, string>[]>(() => Array.isArray(props.formData.outputs) ? props.formData.outputs : [])
const example = computed(() => props.formData.language === 'python3'
  ? 'def main(inputs):\n    return {"result": 42}' : 'function main(inputs) {\n  return {result: 42}\n}')
function switchLanguage(value: string) {
  // 切换语言不覆盖学生正在编辑的代码。
  props.updateField('data.language', value)
  if (value !== 'training.expr/1' && !outputs.value.length && props.canEdit('data.outputs')) {
    props.updateField('data.outputs', [{ name: 'result', type: 'number' }])
  }
}
function addOutput() {
  props.updateField('data.outputs', [...outputs.value, { name: '', type: 'string' }])
}
function changeOutput(index: number, key: string, value: string) {
  props.updateField('data.outputs', outputs.value.map((row, i) => i === index ? { ...row, [key]: value } : row))
}
function removeOutput(index: number) {
  props.updateField('data.outputs', outputs.value.filter((_, i) => i !== index))
}
const variables = computed<Record<string, any>[]>(() => props.formData.variables ?? [])
function pair(selector?: string[]) {
  return selector?.length === 2 ? selector.join('.') : undefined
}
function selectList(value: string) {
  const picked = lists.value.find(o => o.value === value)
  if (!picked) return
  props.updateField('data.selector', value.split('.'))
  // 类型提示随选择更新，后端独立从上游 schema 推导实际类型。
  props.updateField('data.input_type', picked.type)
}
function addVariable() {
  props.updateField('data.variables', [...variables.value, { variable: '', value_selector: [] }])
}
function changeVariable(index: number, key: string, value: string | string[]) {
  props.updateField('data.variables', variables.value.map((row, i) => i === index ? { ...row, [key]: value } : row))
}
function removeVariable(index: number) {
  props.updateField('data.variables', variables.value.filter((_, i) => i !== index))
}
function insert(value: string) {
  props.updateField('data.answer', (props.formData.answer ?? '') + '{{#' + value + '#}}')
}
</script>

<style scoped>
.row { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 12px; }
.binding :deep(.el-input) { flex: 0 0 28%; }
.binding :deep(.el-select) { min-width: 0; }
.range { display: grid; gap: 12px; grid-template-columns: repeat(2, minmax(0, 1fr)); }
.range :deep(.el-input-number) { width: 100%; }
.source { width: 100%; min-width: 0; line-height: 1.65; }
.source :deep(.cm-editor) { border-radius: var(--el-border-radius-base); overflow: hidden; }
.source :deep(.cm-scroller) { min-height: 164px; max-height: 360px; font: 13px/1.65 ui-monospace, monospace; }
.source :deep(.cm-focused) { outline: 2px solid var(--el-color-primary); outline-offset: 1px; }
p.source-limit { color: var(--el-color-danger); }
.native-data :deep(.el-textarea + .el-select) { margin-top: 8px; }
p { margin: 6px 0 0; font-size: 12px; color: var(--el-text-color-secondary); line-height: 1.6; }
</style>
