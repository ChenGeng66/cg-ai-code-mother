<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <div>
    <a-typography-title :level="2">{{ route.meta.title ?? '页面' }}</a-typography-title>
    <a-typography-paragraph type="secondary">
      这是占位页面，路径：{{ route.path }}。等待后续填充具体内容。
    </a-typography-paragraph>
    <a-empty description="暂无内容" />
  </div>
</template>
