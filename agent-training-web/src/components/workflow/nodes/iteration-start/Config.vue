<template>
  <ContainerMarkerConfig kind="iteration-start" :node-id="nodeId" />
</template>

<script setup lang="ts">
import ContainerMarkerConfig from '../shared/ContainerMarkerConfig.vue'
defineOptions({ inheritAttrs: false })
defineProps<{ nodeId?: string }>()
</script>
