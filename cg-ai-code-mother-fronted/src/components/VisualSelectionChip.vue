<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/AppIcon.vue'
import type { VisualSelection } from '@/types/app'
import { selectionDetail, selectionLabel } from '@/utils/visualSelection'

const props = defineProps<{
  selection: VisualSelection
}>()

const emit = defineEmits<{
  (e: 'clear'): void
  (e: 'reselect'): void
}>()

const label = computed(() => selectionLabel(props.selection))
const detail = computed(() => selectionDetail(props.selection))
</script>

<template>
  <div class="ve-chip" :title="detail">
    <span class="ve-chip-dot"></span>
    <span class="ve-chip-text">已选中：{{ label }}</span>
    <button type="button" class="ve-chip-btn" title="重新选择页面元素" @click="emit('reselect')">
      重选
    </button>
    <button
      type="button"
      class="ve-chip-btn ve-chip-close"
      title="清除已选元素"
      aria-label="清除已选元素"
      @click="emit('clear')"
    >
      <AppIcon name="close" />
    </button>
  </div>
</template>
