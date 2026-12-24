<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppIcon from '@/components/AppIcon.vue'

const props = withDefaults(
  defineProps<{
    name?: string | null
    cover?: string | null
    seed?: number | null
    variant?: 'card' | 'edit' | 'table'
  }>(),
  { name: '', cover: '', seed: 0, variant: 'card' },
)

const THEMES = ['bakery', 'pop', 'journal', 'tea', 'book', 'radio'] as const
type CoverTheme = (typeof THEMES)[number]

const failed = ref(false)
watch(
  () => props.cover,
  () => {
    failed.value = false
  },
)

const showImg = computed(() => Boolean(props.cover && !failed.value))

function pickTheme(name: string, seed: number): CoverTheme {
  if (/烘焙|甜品|蛋糕|面包|奶油|甜点|曲奇/.test(name)) return 'bakery'
  if (/奶茶|饮品|咖啡|茶饮|茶/.test(name)) return 'tea'
  if (/电台|音乐|播客|深夜/.test(name)) return 'radio'
  if (/读书|阅读|书店|文章|博客/.test(name)) return 'book'
  if (/潮牌|波普|电商|商城|商店|购物/.test(name)) return 'pop'
  if (/旅行|手账|游记|周末/.test(name)) return 'journal'
  if (/暗黑|社区|论坛/.test(name)) return 'radio'
  let hash = Math.abs(Math.trunc(seed)) || 0
  for (let i = 0; i < name.length; i += 1) {
    hash = (hash * 31 + name.charCodeAt(i)) >>> 0
  }
  return THEMES[hash % THEMES.length] ?? 'bakery'
}

const theme = computed(() => pickTheme(props.name || '', props.seed ?? 0))

const rootClass = computed(() => {
  const base =
    props.variant === 'edit'
      ? 'edit-cover-preview'
      : props.variant === 'table'
        ? 'table-cover'
        : 'app-cover'
  return [base, `cover-${theme.value}`, { 'has-img': showImg.value }]
})
</script>

<template>
  <div :class="rootClass">
    <img v-if="showImg" :src="cover || undefined" :alt="name || '应用封面'" @error="failed = true" />
    <template v-else-if="variant === 'table'">
      <i class="ms-dot" />
      <span v-if="theme === 'pop'" class="tc-pop">POP</span>
      <span
        v-else
        class="tc-bar"
        :class="{ blue: theme === 'journal' || theme === 'tea' || theme === 'book', honey: theme === 'radio' || theme === 'bakery' }"
      />
    </template>
    <div v-else class="mini-site">
      <template v-if="theme === 'bakery'">
        <div class="ms-nav"><i class="ms-dot" /><span class="ms-links"><i /><i /><i /></span></div>
        <div class="ms-hero">
          <div class="ms-copy"><i class="l1" /><i class="l2" /><i class="l3" /><i class="ms-btn" /></div>
          <div class="ms-pic"><span class="ms-roll" /></div>
        </div>
        <div class="ms-row"><i /><i /><i /></div>
      </template>
      <template v-else-if="theme === 'pop'">
        <div class="ms-nav"><i class="ms-dot" /><span class="ms-links"><i /><i /><i /></span></div>
        <div class="ms-pop-hero"><span class="ms-pop-word">POP!</span><span class="ms-pop-badge">SALE</span></div>
        <div class="ms-row"><i /><i /><i /></div>
      </template>
      <template v-else-if="theme === 'journal'">
        <div class="ms-nav"><i class="ms-dot" /><span class="ms-links"><i /><i /><i /></span></div>
        <div class="ms-journal">
          <div class="ms-journal-left"><i class="j1" /><i class="j2" /><i class="j3" /></div>
          <div class="ms-journal-right"><span class="j-sun" /><span class="j-hill" /></div>
        </div>
        <div class="ms-row"><i /><i /><i /></div>
      </template>
      <template v-else-if="theme === 'radio'">
        <div class="ms-nav"><i class="ms-dot" /><span class="ms-links"><i /><i /><i /></span></div>
        <div class="ms-radio">
          <span class="ms-radio-title">深夜电台</span>
          <div class="ms-wave"><i v-for="n in 12" :key="n" /></div>
          <span class="ms-radio-play"><AppIcon name="note" /></span>
        </div>
      </template>
      <template v-else-if="theme === 'tea'">
        <div class="ms-nav"><i class="ms-dot" /><span class="ms-links"><i /><i /><i /></span></div>
        <div class="ms-tea">
          <div class="ms-tea-copy"><i class="t1" /><i class="t2" /><span class="ms-btn tea" /></div>
          <div class="ms-cup"><span class="ms-straw" /><span class="ms-pearls"><i /><i /><i /></span></div>
        </div>
        <div class="ms-row"><i /><i /><i /></div>
      </template>
      <template v-else>
        <div class="ms-nav"><i class="ms-dot" /><span class="ms-links"><i /><i /><i /></span></div>
        <div class="ms-book">
          <div class="ms-book-cover"><span>BOOK</span><i /></div>
          <div class="ms-book-lines"><i class="b1" /><i class="b2" /><i class="b3" /><i class="ms-btn blue" /></div>
        </div>
      </template>
    </div>
    <slot />
  </div>
</template>
