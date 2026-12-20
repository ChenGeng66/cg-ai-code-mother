<script setup lang="ts">
import GlobalHeader from '@/components/GlobalHeader.vue'
import GlobalFooter from '@/components/GlobalFooter.vue'
</script>

<template>
  <a-layout class="basic-layout">
    <GlobalHeader />
    <a-layout-content class="basic-content">
      <div class="content-wrapper">
        <router-view />
      </div>
    </a-layout-content>
    <GlobalFooter />
  </a-layout>
</template>

<style scoped>
.basic-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

.basic-content {
  flex: 1;
  background: #f0f2f5;
  padding: 24px;
}

.content-wrapper {
  max-width: 1200px;
  margin: 0 auto;
  min-height: 100%;
  background: #fff;
  padding: 24px;
  border-radius: 8px;
}

@media (max-width: 768px) {
  .basic-content {
    padding: 12px;
  }

  .content-wrapper {
    padding: 16px;
  }
}
</style>
