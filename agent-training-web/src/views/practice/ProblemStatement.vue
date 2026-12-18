<template>
  <section v-if="problem" class="oj-prose">
    <div v-if="task.description" class="markdown-body" v-html="renderMarkdown(task.description)" />
    <h3>输入说明</h3>
    <p class="oj-pre">{{ problem.settings.inputFormat }}</p>
    <h3>输出要求</h3>
    <p class="oj-pre">{{ problem.settings.outputFormat }}</p>
    <h3>评测方式</h3>
    <p>
      共 {{ problem.totalCases }} 个用例，含
      {{ problem.samples.length }} 个公开样例。得分按通过的权重比例向下取整，全部通过得 100 分。
    </p>
    <div v-if="limits(problem).length" class="oj-note">每个用例 {{ limits(problem).join('，') }}</div>
    <details class="oj-hint">
      <summary>工作流限制 · 最多 10 个节点</summary>
      <p>
        开始节点使用文本或段落输入。请按题面要求命名结束节点的输出变量。循环和迭代中的步骤（含内部起点）也计入节点数。
      </p>
      <p>
        可使用平台内置工具和表达式计算。评测时不访问外部 HTTP
        服务，不运行沙箱脚本或文档提取。知识检索须在循环、迭代之外使用题目指定的共享知识库。
      </p>
    </details>
    <h3>公开样例</h3>
    <div v-for="(s, i) in problem.samples" :key="s.index" class="oj-example">
      <div class="oj-between">
        <b>{{ i + 1 }}. {{ s.name }}</b>
        <button v-if="!readonly" type="button" class="oj-link" @click="$emit('try', s)">
          {{ compact ? '填入试运行' : '在画布上试试' }}
          <el-icon><Right /></el-icon>
        </button>
      </div>
      <template v-if="s.dialogue?.length">
        <small>按顺序提问，使用每轮实际回答继续对话。运行全部样例可检查完整对话。</small>
        <div v-for="(question,j) in s.dialogue" :key="j" class="oj-output">第 {{j+1}} 轮　{{question}}</div>
        <small>最后一轮</small>
      </template>
      <div v-for="(text, key) in s.inputs" :key="key">
        <small>输入 · {{ key }}</small>
        <div class="oj-output">{{ text }}</div>
      </div>
      <div>
        <small>预期输出</small>
        <div class="oj-output">{{ s.expected }}</div>
      </div>
      <small>
        权重 {{ s.weight }} / {{ problem.totalWeight }}
        <template v-if="sampleRule(s)">· {{ sampleRule(s) }}</template>
      </small>
    </div>
    <h3 v-if="problem.settings.hints?.length">解题提示</h3>
    <details v-for="(h, i) in problem.settings.hints" :key="i" class="oj-hint">
      <summary>提示 {{ i + 1 }}</summary>
      <p>{{ h }}</p>
    </details>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Right } from '@element-plus/icons-vue'
import type { Task } from '@/types/Task'
import type { PracticeSample } from '@/types/Practice'
import { renderMarkdown } from '@/utils/markdown'
import { limits, sampleRule } from './practice'

const props = defineProps<{ task: Task; compact?: boolean; readonly?: boolean }>()
defineEmits<{ try: [value: PracticeSample] }>()
const problem = computed(() => props.task.practice)
</script>
<style scoped>
.oj-example {
  display: grid;
  gap: 9px;
  border-top: 1px solid var(--student-border);
  padding: 15px 0 4px;
}
.oj-pre {
  white-space: pre-wrap;
}
.oj-hint {
  padding: 9px 14px;
  background: var(--practice-paper);
  border-radius: 8px;
}
.oj-hint summary {
  color: var(--practice-accent);
  font-weight: 600;
}
.oj-hint p {
  padding: 8px 0;
}
.oj-example .oj-output {
  margin-top: 4px;
  padding: 8px 12px;
}
</style>
