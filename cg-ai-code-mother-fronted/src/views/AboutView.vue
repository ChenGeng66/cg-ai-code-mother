<script setup lang="ts">
import { useRouter } from 'vue-router'
import AppIcon from '@/components/AppIcon.vue'
import mascotImg from '@/assets/mascot.jpg'

const router = useRouter()
</script>

<template>
  <div class="about-wrap">
    <svg class="doodle float-a c-honey" style="left: 9%; top: 14%; width: 34px" viewBox="0 0 24 24">
      <use href="#i-star" />
    </svg>
    <svg class="doodle float-b c-pink" style="left: 16%; bottom: 18%; width: 28px" viewBox="0 0 24 24">
      <use href="#i-heart" />
    </svg>
    <svg class="doodle float-c c-blue" style="right: 8%; top: 18%; width: 32px" viewBox="0 0 24 24">
      <use href="#i-note" />
    </svg>
    <svg class="doodle float-a c-orange" style="right: 14%; bottom: 16%; width: 26px" viewBox="0 0 24 24">
      <use href="#i-spark" />
    </svg>

    <div class="about-card sticker">
      <span class="tape"></span>
      <div class="about-art">
        <img :src="mascotImg" alt="LULU 张开双手" />
        <span class="about-sticker">HELLO!</span>
      </div>
      <div class="about-copy">
        <h1 class="page-title">关于 AI 代码生成平台</h1>
        <p class="about-lead">
          这里是一个让想法落地的小小工作室：说一句话，LULU 就陪你把它变成能打开、能交互、能分享的网站。
        </p>
        <div class="about-facts">
          <div class="fact-pill">
            <AppIcon name="msg" />
            <span><b>对话生成</b>描述需求，实时看到页面</span>
          </div>
          <div class="fact-pill blue">
            <AppIcon name="code" />
            <span><b>单 / 多文件</b>自动落盘，逐字打印代码</span>
          </div>
          <div class="fact-pill pink">
            <AppIcon name="globe" />
            <span><b>一键部署</b>生成链接，随时分享</span>
          </div>
        </div>
        <div class="about-actions">
          <button type="button" class="btn btn-primary btn-lg" @click="router.push('/')">
            <AppIcon name="spark" />创建我的第一个应用
          </button>
          <button type="button" class="btn btn-ghost btn-lg" @click="router.push('/about/design')">
            <AppIcon name="palette" />看看设计语言
          </button>
        </div>
        <p class="about-sign">用心做可爱又好用的东西 · 2026</p>
      </div>
    </div>
  </div>
</template>
