<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/AppIcon.vue'

const props = defineProps<{
  current: number
  pageSize: number
  total: number
}>()

const emit = defineEmits<{
  (e: 'change', page: number): void
}>()

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / Math.max(1, props.pageSize))))

const pages = computed<(number | 'left' | 'right')[]>(() => {
  const n = totalPages.value
  const c = Math.min(Math.max(1, props.current), n)
  if (n <= 5) return Array.from({ length: n }, (_, i) => i + 1)
  if (c <= 3) return [1, 2, 3, 4, 'right', n]
  if (c >= n - 2) return [1, 'left', n - 3, n - 2, n - 1, n]
  return [1, 'left', c - 1, c, c + 1, 'right', n]
})

function go(page: number) {
  if (page < 1 || page > totalPages.value || page === props.current) return
  emit('change', page)
}
</script>

<template>
  <div v-if="total > 0" class="pager">
    <button
      type="button"
      class="pager-btn"
      :disabled="current <= 1"
      aria-label="上一页"
      @click="go(current - 1)"
    >
      <AppIcon name="arrow-l" />
    </button>
    <template v-for="p in pages" :key="p">
      <span v-if="typeof p !== 'number'" class="pager-dots">…</span>
      <button
        v-else
        type="button"
        class="pager-btn"
        :class="{ active: p === current }"
        @click="go(p)"
      >
        {{ p }}
      </button>
    </template>
    <button
      type="button"
      class="pager-btn"
      :disabled="current >= totalPages"
      aria-label="下一页"
      @click="go(current + 1)"
    >
      <AppIcon name="arrow-r" />
    </button>
  </div>
</template>
