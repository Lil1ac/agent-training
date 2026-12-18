<template>
  <ContainerMarkerConfig kind="loop-end" :node-id="nodeId" />
</template>

<script setup lang="ts">
import ContainerMarkerConfig from '../shared/ContainerMarkerConfig.vue'
defineOptions({ inheritAttrs: false })
defineProps<{ nodeId?: string }>()
</script>
