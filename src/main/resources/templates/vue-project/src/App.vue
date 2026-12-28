<script setup>
import { RouterLink, RouterView } from 'vue-router'
</script>

<template>
  <div class="app-shell">
    <header class="app-nav">
      <span class="app-brand">Vue 工程</span>
      <nav class="app-links">
        <RouterLink to="/">首页</RouterLink>
      </nav>
    </header>
    <main class="app-main">
      <RouterView />
    </main>
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}
.app-nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 24px;
  background: #fff;
  border-bottom: 1px solid #eee;
}
.app-brand {
  font-weight: 700;
  font-size: 18px;
}
.app-links a {
  color: #333;
  text-decoration: none;
  font-size: 14px;
}
.app-main {
  flex: 1;
  padding: 24px;
}
</style>
