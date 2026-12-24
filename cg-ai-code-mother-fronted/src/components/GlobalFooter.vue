<script setup lang="ts">
const year = new Date().getFullYear()
</script>

<template>
  <footer class="global-footer">
    <p class="global-footer-meta">Copyright © {{ year }} 我是帅噜 · AI 代码生成平台</p>
  </footer>
</template>

<style scoped>
.global-footer {
  padding: 20px 24px 24px;
  text-align: center;
}

.global-footer-meta {
  margin: 0;
  color: #a08560;
  font-size: 12.5px;
  font-weight: 600;
}
</style>
