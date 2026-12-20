<script setup lang="ts">
const year = new Date().getFullYear()
</script>

<template>
  <a-layout-footer class="global-footer">
    Copyright © {{ year }} 我是帅噜
  </a-layout-footer>
</template>

<style scoped>
.global-footer {
  text-align: center;
  background: #f5f5f5;
  color: #999;
  padding: 16px 24px;
  border-top: 1px solid #e8e8e8;
}
</style>
