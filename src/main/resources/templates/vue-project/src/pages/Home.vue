<script setup>
const features = [
  { title: '现代工程化', desc: '基于 Vue 3 与 Vite，开箱即用。' },
  { title: '响应式布局', desc: '原生 CSS 适配桌面端、平板端与移动端。' },
  { title: '路由就绪', desc: '内置 Vue Router 4 hash 模式，部署任意子路径可用。' },
]
</script>

<template>
  <section class="home">
    <h1 class="home-title">欢迎使用 Vue 工程模板</h1>
    <p class="home-desc">这是一个可运行的最小基线页面，AI 会按你的需求生成更丰富的页面与组件。</p>
    <div class="home-grid">
      <article v-for="item in features" :key="item.title" class="home-card">
        <h2>{{ item.title }}</h2>
        <p>{{ item.desc }}</p>
      </article>
    </div>
  </section>
</template>

<style scoped>
.home {
  max-width: 960px;
  margin: 0 auto;
}
.home-title {
  margin: 0 0 8px;
  font-size: 26px;
  color: var(--color-text);
}
.home-desc {
  margin: 0 0 20px;
  color: var(--color-text-muted);
  line-height: 1.7;
}
.home-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 16px;
}
.home-card {
  padding: 16px;
  border-radius: 12px;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
}
.home-card h2 {
  margin: 0 0 6px;
  font-size: 16px;
  color: var(--color-text);
}
.home-card p {
  margin: 0;
  font-size: 13px;
  color: var(--color-text-muted);
  line-height: 1.6;
}
</style>
