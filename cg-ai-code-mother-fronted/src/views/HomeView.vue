<script setup lang="ts">
import { message } from 'ant-design-vue'
</script>

<template>
  <div>
    <a-typography-title :level="2">欢迎使用 AI 代码生成平台</a-typography-title>
    <a-typography-paragraph type="secondary">
      全局基础布局已搭建完成：上方导航栏、中间内容区、底部版权信息。菜单项可直接在
      GlobalHeader.vue 的 menuItems 配置中增删。
    </a-typography-paragraph>
    <a-space>
      <a-button type="primary" @click="message.success('平台就绪')">开始使用</a-button>
      <a-tag color="blue">Vue 3 组合式 API</a-tag>
      <a-tag color="green">Ant Design Vue</a-tag>
    </a-space>
  </div>
</template>
