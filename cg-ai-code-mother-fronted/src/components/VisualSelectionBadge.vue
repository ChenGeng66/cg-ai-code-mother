<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/AppIcon.vue'
import type { VisualSelection } from '@/types/app'
import { selectionDetail, selectionLabel } from '@/utils/visualSelection'

const props = defineProps<{
  selection: VisualSelection
}>()

const label = computed(() => selectionLabel(props.selection))
const detail = computed(() => selectionDetail(props.selection))
</script>

<template>
  <div class="ve-badge" :title="detail">
    <AppIcon name="magic" class="ve-badge-ic" />
    <span class="ve-badge-text">视觉修改 · {{ label }}</span>
  </div>
</template>
