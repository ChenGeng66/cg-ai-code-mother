<script setup lang="ts">
import { ref } from 'vue'
import { message } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import mascotImg from '@/assets/mascot.jpg'
import { burstAt } from '@/composables/useConfetti'

const confettiBtn = ref<HTMLButtonElement | null>(null)

const swatches = [
  { name: '奶油纸', hex: '#FFF8E4' },
  { name: '蜜糖黄', hex: '#FFE08A' },
  { name: '卡皮橙', hex: '#F7B34A' },
  { name: '花边金', hex: '#EFC36B' },
  { name: '可可棕', hex: '#5B3A18' },
  { name: '草莓粉', hex: '#FF9DB2' },
  { name: '天空蓝', hex: '#8DC4FF' },
  { name: '贴纸白', hex: '#FFFDF7' },
]

function fireConfetti() {
  burstAt(confettiBtn.value, 34)
  message.success('部署成功时就会这样撒花！')
}
</script>

<template>
  <div class="guide-wrap">
    <div class="page-head">
      <span class="head-badge honey"><AppIcon name="palette" /></span>
      <div class="page-head-text">
        <h1 class="page-title">蜜糖贴纸风 · 风格提取</h1>
        <p class="page-sub">从参考图中提取的色彩、形状、角色与动效规则，整套界面都按这套语言重做</p>
      </div>
    </div>

    <div class="guide-grid">
      <!-- 色彩 -->
      <div class="guide-card sticker span-2">
        <h2 class="card-title"><AppIcon name="palette" />色彩体系</h2>
        <p class="guide-desc">
          奶油纸底 + 蜜糖黄 + 卡通橙，用草莓粉与天空蓝做点缀，文字统一用可可棕代替纯黑。
        </p>
        <div class="swatches">
          <div v-for="swatch in swatches" :key="swatch.hex" class="swatch">
            <i :style="{ background: swatch.hex, border: swatch.hex === '#FFFDF7' ? '1px solid #EAD3A4' : undefined }"></i>
            <b>{{ swatch.name }}</b>
            <code>{{ swatch.hex }}</code>
          </div>
        </div>
      </div>

      <!-- 角色 -->
      <div class="guide-card sticker">
        <h2 class="card-title"><AppIcon name="heart" />卡通形象用法</h2>
        <p class="guide-desc">保留原图角色，通过缩放与裁切出现在这些位置：</p>
        <div class="mascot-uses">
          <div class="use-item">
            <span class="use-circle"><img :src="mascotAvatar" alt="" /></span>
            <b>圆形头像</b><small>导航 / 对话 / 加载</small>
          </div>
          <div class="use-item">
            <span class="use-frame"><img :src="mascotImg" alt="" /></span>
            <b>主视觉贴纸</b><small>带白边与胶带</small>
          </div>
          <div class="use-item">
            <span class="use-peek"><img :src="mascotAvatar" alt="" /></span>
            <b>探头陪伴</b><small>登录页 / 空状态</small>
          </div>
        </div>
      </div>

      <!-- 形状与元素 -->
      <div class="guide-card sticker">
        <h2 class="card-title"><AppIcon name="star" />形状与元素</h2>
        <div class="shape-list">
          <div class="shape-row">
            <span class="shape-demo"><span class="scallop scallop-down demo-scallop"></span></span>
            <span><b>波浪花边</b>区隔大区块，像参考图上下缘的波浪边</span>
          </div>
          <div class="shape-row">
            <span class="shape-demo"><span class="sticker-demo"></span></span>
            <span><b>白边贴纸卡</b>白描边 + 金色外环 + 硬投影，带轻微歪斜</span>
          </div>
          <div class="shape-row">
            <span class="shape-demo"><span class="tape-demo"></span></span>
            <span><b>手账胶带</b>压在卡片边角，增加手作拼贴感</span>
          </div>
          <div class="shape-row">
            <span class="shape-demo doodle-demo">
              <svg style="color: #ffd15c" viewBox="0 0 24 24"><use href="#i-star" /></svg>
              <svg style="color: #ff9db2" viewBox="0 0 24 24"><use href="#i-heart" /></svg>
              <svg style="color: #8dc4ff" viewBox="0 0 24 24"><use href="#i-note" /></svg>
              <svg style="color: #f7b34a" viewBox="0 0 24 24"><use href="#i-spark" /></svg>
            </span>
            <span><b>手绘涂鸦</b>星星、爱心、音符、闪光，漂浮在留白处</span>
          </div>
        </div>
      </div>

      <!-- 组件 -->
      <div class="guide-card sticker span-2">
        <h2 class="card-title"><AppIcon name="grid" />组件样式</h2>
        <div class="component-board">
          <div class="comp-group">
            <span class="comp-label">按钮 · 按下去会回弹</span>
            <div class="comp-row">
              <button type="button" class="btn btn-primary" @click="message.success('这是主按钮，按下去有回弹手感')">
                <AppIcon name="spark" />主要操作
              </button>
              <button type="button" class="btn btn-ghost" @click="message.info('这是次级按钮')">次要按钮</button>
              <button type="button" class="btn btn-pink" @click="message.info('粉色按钮用于强调与危险操作')">强调操作</button>
              <button type="button" class="btn btn-primary" disabled>不可用</button>
              <button type="button" class="send-round" @click="message.info('圆形发送按钮')">
                <AppIcon name="arrow-up" />
              </button>
            </div>
          </div>
          <div class="comp-group">
            <span class="comp-label">标签 · 贴纸式小徽章</span>
            <div class="comp-row">
              <span class="type-pill multi">多文件</span>
              <span class="type-pill single">单文件</span>
              <span class="type-pill gold">应用案例</span>
              <span class="status-tag deployed"><i></i>已部署</span>
              <span class="status-tag deploying"><i></i>部署中</span>
              <span class="status-tag notyet"><i></i>未部署</span>
              <span class="role-tag gold">管理员</span>
              <span class="count-bubble">6</span>
            </div>
          </div>
          <div class="comp-group">
            <span class="comp-label">输入框 · 奶油内陷 + 白边聚焦</span>
            <div class="comp-row comp-row-inputs">
              <span class="input-wrap">
                <AppIcon name="search" class="input-icon" />
                <input class="input" placeholder="搜索我的应用" />
              </span>
              <span class="input-wrap">
                <AppIcon name="edit" class="input-icon" />
                <input class="input" value="奶油烘焙小店" />
              </span>
            </div>
          </div>
          <div class="comp-group">
            <span class="comp-label">标题 · 彩色跳跳字 / 荧光笔划线</span>
            <div class="comp-row comp-row-type">
              <span class="title-demo">
                <span class="ch c-orange" style="--r: -4deg">呈</span>
                <span class="ch c-pink" style="--r: 3deg">所</span>
                <span class="ch c-blue" style="--r: -2deg">想</span>
              </span>
              <span class="marker-demo">把今天的甜装进奶油里</span>
              <span class="hand-cut">cut!</span>
            </div>
          </div>
        </div>
      </div>

      <!-- 动效 -->
      <div class="guide-card sticker span-3">
        <h2 class="card-title"><AppIcon name="magic" />动态效果清单</h2>
        <div class="motion-grid">
          <div class="motion-item">
            <span class="motion-demo m-float">
              <svg style="color: #ffd15c" viewBox="0 0 24 24"><use href="#i-star" /></svg>
              <svg style="color: #ff9db2" viewBox="0 0 24 24"><use href="#i-heart" /></svg>
              <svg style="color: #8dc4ff" viewBox="0 0 24 24"><use href="#i-note" /></svg>
            </span>
            <b>漂浮涂鸦</b><small>星星、爱心、音符缓慢上下浮动，错开节奏</small>
          </div>
          <div class="motion-item">
            <span class="motion-demo"><span class="m-spin"></span></span>
            <b>旋转徽章</b><small>首页插画旁的环形文字贴纸匀速旋转</small>
          </div>
          <div class="motion-item">
            <span class="motion-demo">
              <span class="m-avatar"><img :src="mascotAvatar" alt="" /></span>
            </span>
            <b>角色呼吸 / 跳动</b><small>头像与主视觉轻微摇摆，像在招手</small>
          </div>
          <div class="motion-item">
            <span class="motion-demo"><span class="m-typing"><i></i><i></i><i></i></span></span>
            <b>思考与逐字打印</b><small>生成时三点跳动，代码逐字出现并带光标</small>
          </div>
          <div class="motion-item">
            <span class="motion-demo">
              <button ref="confettiBtn" type="button" class="btn btn-primary btn-sm" @click="fireConfetti">
                <AppIcon name="rocket" />点我撒花
              </button>
            </span>
            <b>部署撒花</b><small>部署成功时星星爱心从按钮周围炸开</small>
          </div>
          <div class="motion-item">
            <span class="motion-demo"><span class="m-card-demo"></span></span>
            <b>卡片上浮回弹</b><small>悬停时卡片抬起、轻微旋转，箭头前移</small>
          </div>
        </div>
      </div>

      <!-- 字体 -->
      <div class="guide-card sticker span-3">
        <h2 class="card-title"><AppIcon name="msg" />字体与文案语气</h2>
        <div class="type-board">
          <div class="type-sample">
            <span class="type-big">一句话，呈所想</span>
            <small>标题 · 站酷快乐体 / 圆润手写感，搭配彩色字与描边</small>
          </div>
          <div class="type-sample">
            <span class="type-mid">与 LULU 聊聊天，轻松创建应用和网站</span>
            <small>正文 · Baloo 2 + 苹方 / 微软雅黑，16px 起，行高 1.75</small>
          </div>
          <div class="type-sample">
            <span class="type-small">Enter 发送 · Shift + Enter 换行 · 你是我的小呀小苹果</span>
            <small>辅助文字 · 可可棕浅色，配贴纸式小标签</small>
          </div>
          <div class="type-tone">
            <b>文案语气：</b>把「操作提示」换成朋友式的口语，例如「生成中 → 正在努力写代码」「暂无数据 → 还没有作品，从一句话开始吧」，重要提示配 LULU 头像。
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
