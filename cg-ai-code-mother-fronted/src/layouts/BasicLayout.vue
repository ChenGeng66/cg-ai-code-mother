<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import GlobalHeader from '@/components/GlobalHeader.vue'
import GlobalFooter from '@/components/GlobalFooter.vue'

const route = useRoute()
const isWorkspace = computed(() => Boolean(route.meta.workspace))
const isAuthPage = computed(
  () => route.name === 'login' || route.name === 'register',
)
const showHeader = computed(() =>
  ['home', 'myWorks', 'adminApp', 'adminUser'].includes(String(route.name ?? '')),
)
const showFooter = computed(
  () => !isWorkspace.value && !isAuthPage.value && route.name !== 'home' && route.name !== 'myWorks',
)
</script>

<template>
  <div class="app-layout">
    <GlobalHeader v-if="showHeader" />
    <main class="app-main" :class="{ 'is-workspace': isWorkspace }">
      <router-view />
    </main>
    <GlobalFooter v-if="showFooter" />
  </div>
</template>

<style scoped>
.app-main.is-workspace {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
</style>
