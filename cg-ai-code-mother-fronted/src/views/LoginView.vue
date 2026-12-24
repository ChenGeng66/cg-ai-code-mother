<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import mascotImg from '@/assets/mascot.jpg'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const loading = ref(false)
const formState = reactive({
  userAccount: typeof route.query.account === 'string' ? route.query.account : '',
  userPassword: '',
})

const errors = reactive({ userAccount: '', userPassword: '' })
const shakeField = ref<'' | 'userAccount' | 'userPassword'>('')
let shakeTimer: ReturnType<typeof setTimeout> | undefined

function shake(field: 'userAccount' | 'userPassword') {
  shakeField.value = ''
  if (shakeTimer) clearTimeout(shakeTimer)
  requestAnimationFrame(() => {
    shakeField.value = field
    shakeTimer = setTimeout(() => {
      shakeField.value = ''
    }, 420)
  })
}

function validate() {
  errors.userAccount = formState.userAccount.trim() ? '' : '请输入账号'
  errors.userPassword = formState.userPassword ? '' : '请输入密码'
  if (errors.userAccount) {
    shake('userAccount')
    return false
  }
  if (errors.userPassword) {
    shake('userPassword')
    return false
  }
  return true
}

function fillDemo() {
  formState.userAccount = 'admin'
  formState.userPassword = 'admin123'
  errors.userAccount = ''
  errors.userPassword = ''
}

async function handleSubmit() {
  if (loading.value) return
  if (!validate()) return
  loading.value = true
  try {
    await userStore.login({ ...formState })
    message.success('登录成功')
    const redirect =
      typeof route.query.redirect === 'string' && route.query.redirect.startsWith('/')
        ? route.query.redirect
        : '/'
    await router.replace(redirect)
  } catch {
    // 错误已由请求拦截器统一提示
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-wrap">
    <svg class="doodle float-a c-honey" style="left: 8%; top: 16%; width: 36px" viewBox="0 0 24 24">
      <use href="#i-star" />
    </svg>
    <svg class="doodle float-b c-pink" style="left: 14%; bottom: 14%; width: 28px" viewBox="0 0 24 24">
      <use href="#i-heart" />
    </svg>
    <svg class="doodle float-c c-blue" style="right: 9%; top: 20%; width: 34px" viewBox="0 0 24 24">
      <use href="#i-note" />
    </svg>
    <svg class="doodle float-a c-orange" style="right: 15%; bottom: 15%; width: 26px" viewBox="0 0 24 24">
      <use href="#i-spark" />
    </svg>

    <div class="auth-card sticker">
      <div class="auth-art">
        <div class="auth-scallop"></div>
        <span class="auth-badge">开始创作吧</span>
        <div class="auth-art-photo">
          <span class="tape"></span>
          <img :src="mascotImg" alt="LULU 欢迎回来" />
        </div>
        <div class="auth-bubble">欢迎回来呀！<br />今天也要开心创作～</div>
        <svg
          class="doodle float-b c-pink"
          style="right: 12%; top: 9%; width: 26px; color: #ff9db2"
          viewBox="0 0 24 24"
        >
          <use href="#i-heart" />
        </svg>
        <svg
          class="doodle float-c c-blue"
          style="left: 10%; bottom: 9%; width: 28px; color: #8dc4ff"
          viewBox="0 0 24 24"
        >
          <use href="#i-note" />
        </svg>
      </div>

      <div class="auth-form">
        <h1 class="auth-title">登录</h1>
        <p class="auth-sub">登录后继续你的创作、部署与分享</p>

        <form novalidate @submit.prevent="handleSubmit">
          <label class="field" :class="{ shake: shakeField === 'userAccount' }">
            <span class="field-label">账号</span>
            <span class="input-wrap">
              <AppIcon name="user" class="input-icon" />
              <input
                v-model="formState.userAccount"
                class="input"
                type="text"
                placeholder="请输入账号"
                autocomplete="username"
                @input="errors.userAccount = ''"
              />
            </span>
            <span v-if="errors.userAccount" class="field-hint is-error">{{ errors.userAccount }}</span>
          </label>
          <label class="field" :class="{ shake: shakeField === 'userPassword' }">
            <span class="field-label">密码</span>
            <span class="input-wrap">
              <AppIcon name="lock" class="input-icon" />
              <input
                v-model="formState.userPassword"
                class="input"
                type="password"
                placeholder="请输入密码"
                autocomplete="current-password"
                @input="errors.userPassword = ''"
              />
            </span>
            <span v-if="errors.userPassword" class="field-hint is-error">{{ errors.userPassword }}</span>
          </label>
          <button class="btn btn-primary btn-lg btn-block" type="submit" :disabled="loading">
            <template v-if="loading">
              <span class="mini-spinner"></span>正在登录…
            </template>
            <template v-else>
              登录，开始创作<AppIcon name="arrow-r" />
            </template>
          </button>
        </form>

        <div class="demo-tip">
          <AppIcon name="info" />
          <span>演示账号 <b>admin</b> / <b>admin123</b></span>
          <button type="button" @click="fillDemo">一键填入</button>
        </div>

        <p class="auth-switch">
          还没有账号？<button class="link-btn" type="button" @click="router.push('/register')">
            立即注册
          </button>
        </p>
      </div>
    </div>
  </div>
</template>
