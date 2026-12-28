<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppIcon from '@/components/AppIcon.vue'

const props = withDefaults(
  defineProps<{
    name?: string | null
    cover?: string | null
    variant?: 'card' | 'edit' | 'table'
  }>(),
  { name: '', cover: '', variant: 'card' },
)

const failed = ref(false)
watch(
  () => props.cover,
  () => {
    failed.value = false
  },
)

const showImg = computed(() => Boolean(props.cover && !failed.value))

const rootClass = computed(() => {
  const base =
    props.variant === 'edit'
      ? 'edit-cover-preview'
      : props.variant === 'table'
        ? 'table-cover'
        : 'app-cover'
  return [base, { 'has-img': showImg.value }]
})
</script>

<template>
  <div :class="rootClass">
    <img v-if="showImg" :src="cover || undefined" :alt="name || '应用封面'" @error="failed = true" />
    <span v-else-if="variant === 'table'" class="twin" aria-hidden="true">
      <i class="twin-bar"></i>
      <span class="twin-body">
        <i class="twin-sun"></i>
        <i class="twin-hill"></i>
      </span>
    </span>
    <div v-else class="site-poster" aria-hidden="true">
      <i class="poster-sun"></i>
      <i class="poster-cloud c1"></i>
      <i class="poster-cloud c2"></i>
      <span class="poster-ground">
        <i class="hill h-back"></i>
        <i class="hill h-pink"></i>
        <i class="hill h-blue"></i>
      </span>
      <span class="poster-spark s1"><AppIcon name="spark" /></span>
      <span class="poster-spark s2"><AppIcon name="spark" /></span>

      <span class="art-shop">
        <span class="shop-sign"><AppIcon name="spark" /></span>
        <i class="shop-awning"></i>
        <span class="shop-wall">
          <i class="shop-door"></i>
          <i class="shop-window"></i>
          <i class="shop-pot"></i>
        </span>
        <i class="shop-step"></i>
      </span>
    </div>
    <slot />
  </div>
</template>
