<template>
  <div class="workflow-workbench">
    <!-- 标准模式：有 taskId 时用标准视图 -->
    <StandardTraining v-if="taskId && isStandardMode" :task-id="taskId" />
    <!-- 自由模式：有 taskId 时用自由实验视图 -->
    <StudentWorkflow v-else-if="taskId && !isStandardMode" :task-id="taskId" />
    <!-- 无 taskId（如从侧栏进自由实验未选任务）：仅自由实验有“请选择任务”态 -->
    <StudentWorkflow v-else />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import StandardTraining from './StandardTraining.vue'
import StudentWorkflow from './StudentWorkflow.vue'

const route = useRoute()

const taskId = computed(() => (route.params.taskId as string) || '')

/** 根据路径区分标准演练 / 自由实验 */
const isStandardMode = computed(() => route.path.includes('/standard'))
</script>

<style scoped>
.workflow-workbench {
  height: 100%;
  width: 100%;
}
</style>
